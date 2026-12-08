package com.deskhub.app.data.repository

import com.deskhub.app.core.database.TransactionRunner
import com.deskhub.app.core.sync.SyncScheduler
import com.deskhub.app.data.local.dao.EventDao
import com.deskhub.app.data.local.dao.PendingOperationDao
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.PendingOperationEntity
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.PendingState
import com.deskhub.app.domain.model.SyncOperationType
import com.deskhub.app.domain.model.SyncState
import com.deskhub.app.domain.repository.EventRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

/**
 * Repositorio local-first de eventos. Toda a UI le e escreve aqui, sempre no
 * banco local; cada mutacao enfileira uma operacao em pending_operations para o
 * worker de sincronizacao (etapa seguinte) enviar ao Google. Nenhuma chamada de
 * rede acontece neste ponto.
 *
 * Escrever o evento e enfileirar a operacao correm na mesma transacao
 * ([transaction]): ou os dois efeitos acontecem, ou nenhum.
 */
class EventRepositoryImpl(
    private val eventDao: EventDao,
    private val pendingOperationDao: PendingOperationDao,
    private val transaction: TransactionRunner,
    private val syncScheduler: SyncScheduler,
) : EventRepository {

    override fun observeAll(): Flow<List<CalendarEvent>> =
        eventDao.observeAll().map { rows -> rows.map(EventEntity::toDomain) }

    override fun observeUpcoming(from: Instant): Flow<List<CalendarEvent>> =
        eventDao.observeUpcoming(from.toEpochMilli()).map { rows -> rows.map(EventEntity::toDomain) }

    override fun observeInRange(from: Instant, to: Instant): Flow<List<CalendarEvent>> =
        eventDao.observeInRange(from.toEpochMilli(), to.toEpochMilli())
            .map { rows -> rows.map(EventEntity::toDomain) }

    override fun observePendingCount(): Flow<Int> = pendingOperationDao.observeCount()

    override fun observeConflictCount(): Flow<Int> = eventDao.observeConflictCount()

    override fun observeConflicts(): Flow<List<CalendarEvent>> =
        eventDao.observeConflicts().map { rows -> rows.map(EventEntity::toDomain) }

    override suspend fun upsert(event: CalendarEvent): Long {
        val eventId = transaction {
            val isNew = event.id == 0L
            val existingOp = if (isNew) null else pendingOperationDao.getByEventId(event.id)
            // Se ja ha um CREATE pendente, o Google ainda nao conhece o evento: a
            // edicao continua sendo um CREATE (coalescido), nunca um UPDATE.
            val pendingCreate = existingOp?.type == SyncOperationType.CREATE.name

            val syncState = if (isNew || pendingCreate) SyncState.PENDING_CREATE else SyncState.PENDING_UPDATE
            val stored = event.copy(syncState = syncState, updatedAt = Instant.now())
            val id = eventDao.upsert(EventEntity.fromDomain(stored)).takeIf { isNew } ?: event.id

            val type = if (isNew || pendingCreate) SyncOperationType.CREATE else SyncOperationType.UPDATE
            enqueue(id, type, event.externalId, existingOp)
            id
        }
        syncScheduler.requestSync()
        return eventId
    }

    override suspend fun createSeries(events: List<CalendarEvent>) {
        if (events.isEmpty()) return
        transaction {
            val now = Instant.now()
            for (event in events) {
                // Toda ocorrencia nasce local e PENDING_CREATE: sobe ao Google como
                // evento avulso pelo mesmo caminho dos eventos simples.
                val stored = event.copy(syncState = SyncState.PENDING_CREATE, updatedAt = now)
                val id = eventDao.upsert(EventEntity.fromDomain(stored))
                enqueue(id, SyncOperationType.CREATE, null, null)
            }
        }
        syncScheduler.requestSync()
    }

    override suspend fun deleteSeries(seriesId: String) {
        transaction {
            for (row in eventDao.getBySeriesId(seriesId)) {
                val existingOp = pendingOperationDao.getByEventId(row.id)
                val neverSynced = row.externalId == null || existingOp?.type == SyncOperationType.CREATE.name
                if (neverSynced) {
                    pendingOperationDao.deleteByEventId(row.id)
                    eventDao.hardDelete(row.id)
                } else {
                    eventDao.markSyncState(row.id, SyncState.PENDING_DELETE.name)
                    enqueue(row.id, SyncOperationType.DELETE, row.externalId, existingOp)
                }
            }
        }
        syncScheduler.requestSync()
    }

    override suspend fun delete(id: Long) {
        transaction {
            val event = eventDao.getById(id) ?: return@transaction
            val existingOp = pendingOperationDao.getByEventId(id)
            val neverSynced = event.externalId == null || existingOp?.type == SyncOperationType.CREATE.name

            if (neverSynced) {
                // Nunca chegou ao Google: descarta a operacao pendente e apaga a linha.
                pendingOperationDao.deleteByEventId(id)
                eventDao.hardDelete(id)
            } else {
                // Vinculado ao Google: soft-delete. A linha fica fora da UI, mas e
                // preservada ate o Google confirmar a exclusao.
                eventDao.markSyncState(id, SyncState.PENDING_DELETE.name)
                enqueue(id, SyncOperationType.DELETE, event.externalId, existingOp)
            }
        }
        syncScheduler.requestSync()
    }

    // Enfileira (ou substitui, via indice unico de eventId no DAO) a operacao
    // pendente do evento. Preserva o createdAt quando coalesce sobre uma
    // operacao ja existente, para nao reordenar a fila.
    private suspend fun enqueue(
        eventId: Long,
        type: SyncOperationType,
        externalId: String?,
        existingOp: PendingOperationEntity?,
    ) {
        pendingOperationDao.enqueue(
            PendingOperationEntity(
                eventId = eventId,
                type = type.name,
                externalId = externalId,
                state = PendingState.PENDING.name,
                createdAt = existingOp?.createdAt ?: Instant.now().toEpochMilli(),
            ),
        )
    }
}
