package com.deskhub.app.data.repository

import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.PendingOperationEntity
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.PendingState
import com.deskhub.app.domain.model.SyncOperationType
import com.deskhub.app.domain.model.SyncState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Comportamento local-first do repositorio: cada mutacao escreve no banco local
 * e enfileira a operacao certa, com coalescing. Nenhuma rede envolvida.
 */
class EventRepositoryImplTest {

    private val eventDao = FakeEventDao()
    private val pendingDao = FakePendingOperationDao()
    private val scheduler = RecordingSyncScheduler()
    private val repo = EventRepositoryImpl(eventDao, pendingDao, DirectTransactionRunner(), scheduler)

    private fun newEvent() = CalendarEvent(
        title = "Reuniao",
        startAt = Instant.parse("2026-12-10T12:00:00Z"),
        endAt = Instant.parse("2026-12-10T13:00:00Z"),
        source = CalendarEvent.SOURCE_LOCAL,
    )

    private fun syncedEntity(id: Long, externalId: String) = EventEntity(
        id = id,
        title = "Antigo",
        description = null,
        startAt = 0,
        endAt = 0,
        timeZone = "America/Sao_Paulo",
        isAllDay = false,
        location = null,
        source = CalendarEvent.SOURCE_GOOGLE,
        externalId = externalId,
        etag = "\"e\"",
        syncState = SyncState.SYNCED.name,
        updatedAt = 0,
        lastSyncedAt = 0,
    )

    @Test
    fun `evento novo vira PENDING_CREATE e enfileira CREATE`() = runBlocking {
        val id = repo.upsert(newEvent())

        assertTrue(id > 0)
        assertEquals(SyncState.PENDING_CREATE.name, eventDao.rows.getValue(id).syncState)
        val op = pendingDao.getByEventId(id)!!
        assertEquals(SyncOperationType.CREATE.name, op.type)
        assertNull(op.externalId)
        assertEquals(PendingState.PENDING.name, op.state)
        // A mutacao local pede uma passada de sincronizacao.
        assertEquals(1, scheduler.requests)
    }

    @Test
    fun `editar evento sincronizado enfileira UPDATE e marca PENDING_UPDATE`() = runBlocking {
        eventDao.rows[5] = syncedEntity(5, "g1")

        repo.upsert(
            newEvent().copy(id = 5, externalId = "g1", title = "Novo titulo", syncState = SyncState.SYNCED),
        )

        assertEquals(SyncState.PENDING_UPDATE.name, eventDao.rows.getValue(5).syncState)
        assertEquals("Novo titulo", eventDao.rows.getValue(5).title)
        val op = pendingDao.getByEventId(5)!!
        assertEquals(SyncOperationType.UPDATE.name, op.type)
        assertEquals("g1", op.externalId)
    }

    @Test
    fun `editar evento com CREATE pendente continua CREATE e preserva createdAt`() = runBlocking {
        val id = repo.upsert(newEvent())
        val createdAt = pendingDao.getByEventId(id)!!.createdAt

        repo.upsert(newEvent().copy(id = id, title = "Editado"))

        assertEquals(SyncState.PENDING_CREATE.name, eventDao.rows.getValue(id).syncState)
        val op = pendingDao.getByEventId(id)!!
        assertEquals(SyncOperationType.CREATE.name, op.type)
        assertEquals(createdAt, op.createdAt)
    }

    @Test
    fun `criar e depois deletar remove a linha e a operacao`() = runBlocking {
        val id = repo.upsert(newEvent())

        repo.delete(id)

        assertNull(eventDao.getById(id))
        assertNull(pendingDao.getByEventId(id))
    }

    @Test
    fun `deletar evento sincronizado faz soft-delete e enfileira DELETE`() = runBlocking {
        eventDao.rows[9] = syncedEntity(9, "g9")

        repo.delete(9)

        val row = eventDao.getById(9)!!
        assertEquals(SyncState.PENDING_DELETE.name, row.syncState)
        val op = pendingDao.getByEventId(9)!!
        assertEquals(SyncOperationType.DELETE.name, op.type)
        assertEquals("g9", op.externalId)
    }
}
