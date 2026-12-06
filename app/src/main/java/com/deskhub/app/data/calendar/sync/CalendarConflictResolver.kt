package com.deskhub.app.data.calendar.sync

import com.deskhub.app.core.sync.SyncScheduler
import com.deskhub.app.data.calendar.CalendarApi
import com.deskhub.app.data.calendar.toDomain
import com.deskhub.app.data.local.dao.EventDao
import com.deskhub.app.data.local.dao.PendingOperationDao
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.PendingOperationEntity
import com.deskhub.app.domain.model.PendingState
import com.deskhub.app.domain.model.SyncOperationType
import com.deskhub.app.domain.model.SyncState
import retrofit2.HttpException
import java.time.Instant

/**
 * Resolve eventos marcados [SyncState.CONFLICT] pela escolha do usuario. Nunca
 * sobrescreve nada em silencio: so age quando a UI pede "manter a minha" ou
 * "manter a do Google". Android-free, por isso testavel em JVM.
 */
class CalendarConflictResolver(
    private val api: CalendarApi,
    private val eventDao: EventDao,
    private val pendingDao: PendingOperationDao,
    private val scheduler: SyncScheduler,
) {
    /**
     * Mantem a versao local: o proximo sync sobrescreve o Google. Limpa o etag
     * para o push ir sem If-Match (overwrite incondicional) e re-enfileira a
     * operacao. Nao faz rede aqui; o envio fica para o worker de sync.
     */
    suspend fun keepLocal(eventId: Long) {
        val row = eventDao.getById(eventId) ?: return
        val hasExternal = row.externalId != null
        val syncState = if (hasExternal) SyncState.PENDING_UPDATE else SyncState.PENDING_CREATE
        val type = if (hasExternal) SyncOperationType.UPDATE else SyncOperationType.CREATE

        eventDao.upsert(row.copy(etag = null, syncState = syncState.name, updatedAt = Instant.now().toEpochMilli()))
        pendingDao.enqueue(
            PendingOperationEntity(
                eventId = eventId,
                type = type.name,
                externalId = row.externalId,
                state = PendingState.PENDING.name,
                createdAt = Instant.now().toEpochMilli(),
            ),
        )
        scheduler.requestSync()
    }

    /**
     * Mantem a versao do Google: busca o evento remoto e sobrescreve o local
     * como [SyncState.SYNCED], descartando a alteracao local e a op pendente. Se
     * o Google ja removeu o evento (404/410), a resolucao e excluir o local.
     * Pode lancar (ex.: sem rede) — o chamador trata.
     */
    suspend fun keepRemote(eventId: Long) {
        val row = eventDao.getById(eventId) ?: return
        val externalId = row.externalId ?: return

        val remote = try {
            api.getEvent(externalId)
        } catch (e: HttpException) {
            if (e.code() == HTTP_NOT_FOUND || e.code() == HTTP_GONE) {
                pendingDao.deleteByEventId(eventId)
                eventDao.hardDelete(eventId)
                return
            }
            throw e
        }

        // Preserva id e origem locais; o resto vem do remoto.
        val merged = remote.toDomain(localId = eventId).copy(source = row.source)
        eventDao.upsert(EventEntity.fromDomain(merged))
        pendingDao.deleteByEventId(eventId)
    }

    private companion object {
        const val HTTP_NOT_FOUND = 404
        const val HTTP_GONE = 410
    }
}
