package com.deskhub.app.data.calendar.sync

import com.deskhub.app.data.calendar.CalendarApi
import com.deskhub.app.data.calendar.auth.CalendarAuthClient
import com.deskhub.app.data.calendar.toGoogleBody
import com.deskhub.app.data.local.dao.EventDao
import com.deskhub.app.data.local.dao.PendingOperationDao
import com.deskhub.app.data.local.entity.PendingOperationEntity
import com.deskhub.app.domain.model.PendingState
import com.deskhub.app.domain.model.SyncOperationType
import com.deskhub.app.domain.model.SyncState
import retrofit2.HttpException
import java.io.IOException
import java.time.Instant

/** Resultado de uma passada de sincronizacao, traduzido pelo worker para WorkManager. */
enum class SyncResult { SUCCESS, RETRY }

/**
 * Nucleo do push da fila de sincronizacao, sem dependencia de Android — por isso
 * testavel em JVM. Drena pending_operations em ordem (createdAt), enviando cada
 * operacao ao Google e refletindo o resultado no evento local. O
 * CalendarSyncWorker e so a casca que chama [sync].
 *
 * Operacoes de eventos distintos sao independentes (ha no maximo uma por evento,
 * por coalescing): uma falha transitoria em uma nao impede as demais; ao fim,
 * pede [SyncResult.RETRY] se alguma precisa ser reprocessada.
 */
class CalendarSyncEngine(
    private val api: CalendarApi,
    private val eventDao: EventDao,
    private val pendingDao: PendingOperationDao,
    private val authClient: CalendarAuthClient,
) {
    private enum class Outcome { DONE, RETRY, FAILED }

    suspend fun sync(): SyncResult {
        // Sem token (desconectado ou consentimento pendente): nada a enviar.
        // Evita queimar tentativas com 401 quando o usuario nao esta conectado.
        if (authClient.peekAccessToken() == null) return SyncResult.SUCCESS

        var needsRetry = false
        for (op in pendingDao.getAll()) {
            if (process(op) == Outcome.RETRY) needsRetry = true
        }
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
        val created = api.insertEvent(row.toDomain().toGoogleBody())
        eventDao.upsert(
            row.copy(
                externalId = created.id,
                etag = created.etag,
                syncState = SyncState.SYNCED.name,
                lastSyncedAt = Instant.now().toEpochMilli(),
            ),
        )
        return discard(op)
    }

    private suspend fun pushUpdate(op: PendingOperationEntity): Outcome {
        val row = eventDao.getById(op.eventId) ?: return discard(op)
        val externalId = op.externalId ?: row.externalId ?: return discard(op)
        val patched = api.patchEvent(externalId, row.toDomain().toGoogleBody(), row.etag)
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
        val response = api.deleteEvent(externalId, row?.etag)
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
    }
}
