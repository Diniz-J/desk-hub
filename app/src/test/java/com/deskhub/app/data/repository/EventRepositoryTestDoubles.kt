package com.deskhub.app.data.repository

import com.deskhub.app.core.database.TransactionRunner
import com.deskhub.app.core.sync.SyncScheduler
import com.deskhub.app.data.local.dao.EventDao
import com.deskhub.app.data.local.dao.PendingOperationDao
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.PendingOperationEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Runner pass-through: executa o bloco sem transacao real (teste em JVM). */
class DirectTransactionRunner : TransactionRunner {
    override suspend fun <T> invoke(block: suspend () -> T): T = block()
}

/** Scheduler que so conta os pedidos de sync, sem WorkManager. */
class RecordingSyncScheduler : SyncScheduler {
    var requests = 0
        private set
    var periodicSchedules = 0
        private set

    override fun requestSync() {
        requests++
    }

    override fun schedulePeriodicSync() {
        periodicSchedules++
    }
}

/**
 * EventDao em memoria. [rows] fica acessivel para semear estado e inspecionar
 * o resultado. O autoincrement e simulado por [nextId].
 */
class FakeEventDao : EventDao {
    val rows = mutableMapOf<Long, EventEntity>()
    private var nextId = 1L

    override fun observeAll(): Flow<List<EventEntity>> =
        flowOf(rows.values.filter { it.syncState != "PENDING_DELETE" }.sortedBy { it.startAt })

    override fun observeUpcoming(from: Long): Flow<List<EventEntity>> =
        flowOf(rows.values.filter { it.syncState != "PENDING_DELETE" && it.endAt >= from })

    override fun observeInRange(from: Long, to: Long): Flow<List<EventEntity>> =
        flowOf(
            rows.values
                .filter { it.syncState != "PENDING_DELETE" && it.endAt >= from && it.startAt < to }
                .sortedBy { it.startAt },
        )

    override suspend fun getById(id: Long): EventEntity? = rows[id]

    override suspend fun getByExternalId(externalId: String): EventEntity? =
        rows.values.firstOrNull { it.externalId == externalId }

    override suspend fun getBySeriesId(seriesId: String): List<EventEntity> =
        rows.values.filter { it.seriesId == seriesId }

    override suspend fun upsert(event: EventEntity): Long {
        val id = if (event.id == 0L) nextId++ else event.id
        rows[id] = event.copy(id = id)
        return id
    }

    override suspend fun markSyncState(id: Long, syncState: String) {
        rows[id]?.let { rows[id] = it.copy(syncState = syncState) }
    }

    override suspend fun hardDelete(id: Long) {
        rows.remove(id)
    }

    override suspend fun purgeSyncedOutsideWindow(from: Long, to: Long) {
        rows.entries.removeIf { (_, e) ->
            e.syncState == "SYNCED" && e.seriesId == null && (e.startAt >= to || e.endAt < from)
        }
    }

    override fun observeConflictCount(): Flow<Int> =
        flowOf(rows.values.count { it.syncState == "CONFLICT" })

    override fun observeConflicts(): Flow<List<EventEntity>> =
        flowOf(rows.values.filter { it.syncState == "CONFLICT" }.sortedBy { it.startAt })
}

/**
 * PendingOperationDao em memoria com a mesma regra de coalescing do indice
 * unico de eventId: enfileirar sobre um eventId existente substitui a operacao.
 */
class FakePendingOperationDao : PendingOperationDao {
    val opsByEventId = mutableMapOf<Long, PendingOperationEntity>()
    private var nextId = 1L

    override suspend fun enqueue(operation: PendingOperationEntity): Long {
        val id = nextId++
        opsByEventId[operation.eventId] = operation.copy(id = id)
        return id
    }

    override suspend fun getAll(): List<PendingOperationEntity> =
        opsByEventId.values.sortedBy { it.createdAt }

    override suspend fun getByEventId(eventId: Long): PendingOperationEntity? =
        opsByEventId[eventId]

    override suspend fun update(operation: PendingOperationEntity) {
        opsByEventId[operation.eventId] = operation
    }

    override suspend fun delete(id: Long) {
        opsByEventId.entries.removeIf { it.value.id == id }
    }

    override suspend fun deleteByEventId(eventId: Long) {
        opsByEventId.remove(eventId)
    }

    override fun observeCount(): Flow<Int> = flowOf(opsByEventId.size)
}
