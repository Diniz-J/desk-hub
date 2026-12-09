package com.deskhub.app.data.calendar.sync

import com.deskhub.app.core.datastore.SyncTokenStore
import com.deskhub.app.data.calendar.CalendarApi
import com.deskhub.app.data.calendar.auth.CalendarAuthClient
import com.deskhub.app.data.calendar.dto.GoogleEventDto
import com.deskhub.app.data.calendar.isCancelled
import com.deskhub.app.data.calendar.toDomain
import com.deskhub.app.data.calendar.toGoogleBody
import com.deskhub.app.data.local.dao.EventDao
import com.deskhub.app.data.local.dao.PendingOperationDao
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.PendingOperationEntity
import com.deskhub.app.domain.model.PendingState
import com.deskhub.app.domain.model.SyncOperationType
import com.deskhub.app.domain.model.SyncState
import com.deskhub.app.domain.repository.CalendarRepository
import retrofit2.HttpException
import java.io.IOException
import java.time.Duration
import java.time.Instant

/** Resultado de uma passada de sincronizacao, traduzido pelo worker para WorkManager. */
enum class SyncResult { SUCCESS, RETRY }

/**
 * Nucleo da sincronizacao, sem dependencia de Android — por isso testavel em
 * JVM. O CalendarSyncWorker e so a casca que chama [sync].
 *
 * Uma passada faz push e depois pull:
 * 1. Push: drena pending_operations (createdAt), enviando cada operacao ao
 *    Google e refletindo o resultado no evento local. Operacoes de eventos
 *    distintos sao independentes (ha no maximo uma por evento, por coalescing).
 * 2. Pull: busca as mudancas do Google via syncToken (incremental; full sync na
 *    1a vez ou quando o token expira), aplicando-as no banco local.
 *
 * Ao fim, pede [SyncResult.RETRY] se algo transitorio (rede/5xx) precisa ser
 * reprocessado.
 */
class CalendarSyncEngine(
    private val api: CalendarApi,
    private val eventDao: EventDao,
    private val pendingDao: PendingOperationDao,
    private val authClient: CalendarAuthClient,
    private val tokenStore: SyncTokenStore,
    private val calendarRepository: CalendarRepository,
) {
    private enum class Outcome { DONE, RETRY, FAILED }

    suspend fun sync(): SyncResult {
        // Sem token (desconectado ou consentimento pendente): nada a sincronizar.
        // Evita queimar tentativas com 401 quando o usuario nao esta conectado.
        if (authClient.peekAccessToken() == null) return SyncResult.SUCCESS

        var needsRetry = false

        // Atualiza a lista de calendarios (metadados, novos, removidos) antes de
        // puxar eventos, para o conjunto selecionado refletir a conta atual.
        if (calendarRepository.refreshFromGoogle()) needsRetry = true

        for (op in pendingDao.getAll()) {
            if (process(op) == Outcome.RETRY) needsRetry = true
        }

        // Pull depois do push, de cada calendario selecionado. Sem nenhum
        // calendario conhecido ainda (1a passada ou refresh falho), cai no primary
        // para manter o comportamento anterior; se ha calendarios conhecidos mas
        // nenhum selecionado, nao puxa nada.
        val all = calendarRepository.all()
        val selectedIds = all.filter { it.selected }.map { it.id }
        val calendarsToPull = when {
            selectedIds.isNotEmpty() -> selectedIds
            all.isEmpty() -> listOf(CalendarApi.PRIMARY)
            else -> emptyList()
        }

        val now = Instant.now()
        val windowFrom = now.minus(Duration.ofDays(PULL_PAST_DAYS))
        val windowTo = now.plus(Duration.ofDays(PULL_FUTURE_DAYS))
        for (calendarId in calendarsToPull) {
            if (pull(calendarId, now, windowFrom, windowTo)) needsRetry = true
        }
        // Retencao uma unica vez, sobre a janela comum, apos todos os calendarios.
        eventDao.purgeSyncedOutsideWindow(windowFrom.toEpochMilli(), windowTo.toEpochMilli())

        return if (needsRetry) SyncResult.RETRY else SyncResult.SUCCESS
    }

    private suspend fun process(op: PendingOperationEntity): Outcome = try {
        when (SyncOperationType.valueOf(op.type)) {
            SyncOperationType.CREATE -> pushCreate(op)
            SyncOperationType.UPDATE -> pushUpdate(op)
            SyncOperationType.DELETE -> pushDelete(op)
        }
    } catch (e: HttpException) {
        onHttpError(op, e.code())
    } catch (e: IOException) {
        // Falha de rede/transitoria: mantem a op e reprocessa depois.
        recordFailure(op, "IO: ${e.message}")
        Outcome.RETRY
    }

    private suspend fun pushCreate(op: PendingOperationEntity): Outcome {
        val row = eventDao.getById(op.eventId) ?: return discard(op) // evento sumiu: nada a criar
        // Eventos criados localmente vao para o primary (calendarId null); os de
        // outro calendario miram a origem. Calendarios somente leitura nunca
        // chegam aqui: a UI bloqueia editar/excluir os eventos deles.
        val calendarId = row.calendarId ?: CalendarApi.PRIMARY
        val created = api.insertEvent(row.toDomain().toGoogleBody(), calendarId = calendarId)
        eventDao.upsert(
            row.copy(
                externalId = created.id,
                etag = created.etag,
                calendarId = calendarId,
                syncState = SyncState.SYNCED.name,
                lastSyncedAt = Instant.now().toEpochMilli(),
            ),
        )
        return discard(op)
    }

    private suspend fun pushUpdate(op: PendingOperationEntity): Outcome {
        val row = eventDao.getById(op.eventId) ?: return discard(op)
        val externalId = op.externalId ?: row.externalId ?: return discard(op)
        val calendarId = row.calendarId ?: CalendarApi.PRIMARY
        val patched = api.patchEvent(
            externalId,
            row.toDomain().toGoogleBody(),
            row.etag,
            calendarId = calendarId,
        )
        eventDao.upsert(
            row.copy(
                etag = patched.etag,
                syncState = SyncState.SYNCED.name,
                lastSyncedAt = Instant.now().toEpochMilli(),
            ),
        )
        return discard(op)
    }

    private suspend fun pushDelete(op: PendingOperationEntity): Outcome {
        val externalId = op.externalId
        if (externalId == null) {
            // Nunca vinculado: so remove o que restou localmente.
            eventDao.hardDelete(op.eventId)
            return discard(op)
        }
        val row = eventDao.getById(op.eventId)
        val calendarId = row?.calendarId ?: CalendarApi.PRIMARY
        val response = api.deleteEvent(externalId, row?.etag, calendarId = calendarId)
        // 410 Gone: ja nao existe no Google — a exclusao ja esta efetivada.
        if (response.isSuccessful || response.code() == HTTP_GONE) {
            eventDao.hardDelete(op.eventId)
            return discard(op)
        }
        return onHttpError(op, response.code())
    }

    private suspend fun onHttpError(op: PendingOperationEntity, code: Int): Outcome = when {
        // Conflito de versao (If-Match): preserva e sinaliza, nunca sobrescreve.
        // A resolucao fica para o pull bidirecional (etapa seguinte).
        code == HTTP_PRECONDITION_FAILED -> {
            eventDao.markSyncState(op.eventId, SyncState.CONFLICT.name)
            discard(op)
        }
        // Evento sumiu no Google (update sobre algo removido la): sinaliza conflito.
        code == HTTP_GONE || code == HTTP_NOT_FOUND -> {
            eventDao.markSyncState(op.eventId, SyncState.CONFLICT.name)
            discard(op)
        }
        // 5xx: transitorio no servidor — reprocessa.
        code in 500..599 -> {
            recordFailure(op, "HTTP $code")
            Outcome.RETRY
        }
        // Demais 4xx (ex.: 401/403): nao adianta reprocessar em loop; marca falha
        // e aguarda o proximo disparo (reconexao, abertura do app).
        else -> {
            recordFailure(op, "HTTP $code")
            Outcome.FAILED
        }
    }

    // --- Pull incremental ---

    /**
     * Busca as mudancas de um calendario no Google e aplica no local. Incremental
     * via syncToken (por calendario), mas re-ancora a janela com um full sync
     * 1x/dia: so assim um evento que entra na janela ([PULL_PAST_DAYS] atras ate
     * [PULL_FUTURE_DAYS] a frente) conforme os dias passam chega a ser baixado. O
     * full sync e limitado por timeMin/timeMax para nao guardar anos de eventos no
     * disco. A retencao (poda fora da janela) roda em [sync], uma vez apos todos
     * os calendarios. Pagina por nextPageToken; retorna true se houve falha
     * transitoria (rede/5xx).
     */
    private suspend fun pull(
        calendarId: String,
        now: Instant,
        windowFrom: Instant,
        windowTo: Instant,
    ): Boolean {
        // Filtros do full sync, fixos em todas as paginas (o Google exige filtros
        // consistentes entre as chamadas da mesma listagem).
        val timeMin = windowFrom.toString()
        val timeMax = windowTo.toString()

        var token = tokenStore.getSyncToken(calendarId)
        // Full sync diario: re-baixa a janela atual para ela "deslizar" com o tempo.
        val lastFull = tokenStore.getLastFullSyncAt(calendarId)
        if (lastFull == null || now.toEpochMilli() - lastFull >= FULL_SYNC_INTERVAL_MILLIS) {
            token = null
        }

        var pageToken: String? = null
        var resetOnce = false
        var ranFullSync = token == null
        while (true) {
            val response = try {
                if (token != null) {
                    api.listEvents(calendarId = calendarId, syncToken = token, pageToken = pageToken)
                } else {
                    api.listEvents(
                        calendarId = calendarId,
                        timeMin = timeMin,
                        timeMax = timeMax,
                        pageToken = pageToken,
                        showDeleted = false,
                    )
                }
            } catch (e: HttpException) {
                // syncToken expirado (410): limpa e recomeca em full sync, uma vez.
                if (e.code() == HTTP_GONE && token != null && !resetOnce) {
                    tokenStore.clearSyncToken(calendarId)
                    token = null
                    ranFullSync = true
                    pageToken = null
                    resetOnce = true
                    continue
                }
                return e.code() in 500..599
            } catch (e: IOException) {
                return true
            }

            response.items.forEach { applyRemote(it, calendarId) }

            val next = response.nextPageToken
            if (next != null) {
                pageToken = next
                continue
            }
            response.nextSyncToken?.let { tokenStore.setSyncToken(calendarId, it) }
            if (ranFullSync) tokenStore.setLastFullSyncAt(calendarId, now.toEpochMilli())
            return false
        }
    }

    /**
     * Aplica um evento vindo do Google no banco local, carimbando o [calendarId]
     * de origem. Nunca sobrescreve alteracoes locais pendentes nem um conflito ja
     * sinalizado: nesses casos marca/mantem [SyncState.CONFLICT] para resolucao
     * posterior.
     */
    private suspend fun applyRemote(dto: GoogleEventDto, calendarId: String) {
        val externalId = dto.id ?: return
        val local = eventDao.getByExternalId(externalId)

        // Conflito ja sinalizado: aguarda resolucao, nao mexe.
        if (local != null && local.syncState == SyncState.CONFLICT.name) return

        if (dto.isCancelled) {
            if (local == null) return
            when (local.syncState) {
                // Excluido nos dois lados (delete local pendente + cancelado no
                // Google): ha acordo, nao conflito. Efetiva a exclusao e descarta
                // a op pendente — senao o evento ressuscitaria como falso conflito
                // (e voltaria a aparecer na agenda) quando o push do delete falha
                // de forma transitoria antes do pull.
                SyncState.SYNCED.name, SyncState.PENDING_DELETE.name -> {
                    pendingDao.deleteByEventId(local.id)
                    eventDao.hardDelete(local.id)
                }
                // Editado localmente e excluido no Google: conflito real.
                else -> eventDao.markSyncState(local.id, SyncState.CONFLICT.name)
            }
            return
        }

        if (local == null) {
            // Evento novo do Google.
            eventDao.upsert(EventEntity.fromDomain(dto.toDomain().copy(calendarId = calendarId)))
            return
        }
        // Sem mudanca remota (mesmo etag): nada a fazer.
        if (dto.etag != null && dto.etag == local.etag) return
        if (local.syncState != SyncState.SYNCED.name) {
            // Mudanca local pendente + mudanca remota: conflito.
            eventDao.markSyncState(local.id, SyncState.CONFLICT.name)
            return
        }
        // Linha sincronizada sem mudanca local: o Google vence. Preserva id e
        // origem locais; o resto vem do remoto. Reafirma o calendario de origem.
        val merged = dto.toDomain(localId = local.id)
            .copy(source = local.source, calendarId = calendarId)
        eventDao.upsert(EventEntity.fromDomain(merged))
    }

    private suspend fun discard(op: PendingOperationEntity): Outcome {
        pendingDao.deleteByEventId(op.eventId)
        return Outcome.DONE
    }

    private suspend fun recordFailure(op: PendingOperationEntity, error: String) {
        pendingDao.update(
            op.copy(
                attempts = op.attempts + 1,
                lastAttemptAt = Instant.now().toEpochMilli(),
                lastError = error,
                state = PendingState.FAILED.name,
            ),
        )
    }

    private companion object {
        const val HTTP_PRECONDITION_FAILED = 412
        const val HTTP_NOT_FOUND = 404
        const val HTTP_GONE = 410

        // Janela mantida no disco: de N dias atras ate M dias a frente. A agenda
        // mostra so os proximos 7 dias; a folga ate 30 evita re-baixar a cada dia
        // e cobre eventos que ainda vao entrar na visao.
        const val PULL_PAST_DAYS = 7L
        const val PULL_FUTURE_DAYS = 30L

        // Com que frequencia a janela e re-ancorada por um full sync.
        val FULL_SYNC_INTERVAL_MILLIS: Long = Duration.ofDays(1).toMillis()
    }
}
