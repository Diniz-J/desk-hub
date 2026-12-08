package com.deskhub.app.data.calendar.sync

import com.deskhub.app.data.calendar.CalendarApi
import com.deskhub.app.data.calendar.dto.EventDateTimeDto
import com.deskhub.app.data.calendar.dto.EventListResponseDto
import com.deskhub.app.data.calendar.dto.GoogleEventDto
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.PendingOperationEntity
import com.deskhub.app.data.repository.FakeEventDao
import com.deskhub.app.data.repository.FakePendingOperationDao
import com.deskhub.app.data.repository.RecordingSyncScheduler
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.PendingState
import com.deskhub.app.domain.model.SyncOperationType
import com.deskhub.app.domain.model.SyncState
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class CalendarConflictResolverTest {

    private val eventDao = FakeEventDao()
    private val pendingDao = FakePendingOperationDao()
    private val scheduler = RecordingSyncScheduler()
    private val api = FakeGetApi()
    private val resolver = CalendarConflictResolver(api, eventDao, pendingDao, scheduler)

    private fun conflictRow(id: Long, externalId: String?) = EventEntity(
        id = id,
        title = "Local",
        description = null,
        startAt = 0,
        endAt = 0,
        timeZone = "America/Sao_Paulo",
        isAllDay = false,
        location = null,
        source = CalendarEvent.SOURCE_LOCAL,
        externalId = externalId,
        etag = "\"old\"",
        syncState = SyncState.CONFLICT.name,
        updatedAt = 0,
        lastSyncedAt = null,
    )

    @Test
    fun `keepLocal re-enfileira UPDATE sem etag e pede sync`() = runBlocking {
        eventDao.rows[1] = conflictRow(1, externalId = "g1")

        resolver.keepLocal(1)

        val row = eventDao.rows.getValue(1)
        assertEquals(SyncState.PENDING_UPDATE.name, row.syncState)
        assertNull(row.etag)
        val op = pendingDao.getByEventId(1)!!
        assertEquals(SyncOperationType.UPDATE.name, op.type)
        assertEquals("g1", op.externalId)
        assertEquals(1, scheduler.requests)
    }

    @Test
    fun `keepLocal sem externalId recria (CREATE)`() = runBlocking {
        eventDao.rows[2] = conflictRow(2, externalId = null)

        resolver.keepLocal(2)

        assertEquals(SyncState.PENDING_CREATE.name, eventDao.rows.getValue(2).syncState)
        assertEquals(SyncOperationType.CREATE.name, pendingDao.getByEventId(2)!!.type)
    }

    @Test
    fun `keepRemote sobrescreve o local com a versao do Google e marca SYNCED`() = runBlocking {
        eventDao.rows[5] = conflictRow(5, externalId = "g5")
        pendingDao.opsByEventId[5] = PendingOperationEntity(
            eventId = 5, type = SyncOperationType.UPDATE.name, externalId = "g5",
            state = PendingState.PENDING.name, createdAt = 5,
        )
        api.getResult = {
            GoogleEventDto(
                id = "g5",
                etag = "\"new\"",
                summary = "Remote title",
                start = EventDateTimeDto(dateTime = "2026-12-10T09:00:00-03:00", timeZone = "America/Sao_Paulo"),
                end = EventDateTimeDto(dateTime = "2026-12-10T10:00:00-03:00", timeZone = "America/Sao_Paulo"),
            )
        }

        resolver.keepRemote(5)

        val row = eventDao.rows.getValue(5)
        assertEquals("Remote title", row.title)
        assertEquals("\"new\"", row.etag)
        assertEquals(SyncState.SYNCED.name, row.syncState)
        // Origem local preservada.
        assertEquals(CalendarEvent.SOURCE_LOCAL, row.source)
        assertNull(pendingDao.getByEventId(5))
    }

    @Test
    fun `keepRemote com evento removido no Google (404) exclui o local`() = runBlocking {
        eventDao.rows[6] = conflictRow(6, externalId = "g6")
        pendingDao.opsByEventId[6] = PendingOperationEntity(
            eventId = 6, type = SyncOperationType.UPDATE.name, externalId = "g6",
            state = PendingState.PENDING.name, createdAt = 6,
        )
        api.getResult = { throw httpError(404) }

        resolver.keepRemote(6)

        assertNull(eventDao.getById(6))
        assertNull(pendingDao.getByEventId(6))
    }

    private fun httpError(code: Int): HttpException =
        HttpException(Response.error<Any>(code, "".toResponseBody("application/json".toMediaType())))
}

/** CalendarApi minimo com getEvent configuravel; os demais metodos nao sao usados aqui. */
private class FakeGetApi : CalendarApi {
    var getResult: () -> GoogleEventDto = { GoogleEventDto() }

    override suspend fun listCalendars(
        pageToken: String?,
        minAccessRole: String?,
        showHidden: Boolean?,
    ): com.deskhub.app.data.calendar.dto.CalendarListResponseDto =
        com.deskhub.app.data.calendar.dto.CalendarListResponseDto()

    override suspend fun listEvents(
        calendarId: String,
        syncToken: String?,
        pageToken: String?,
        timeMin: String?,
        timeMax: String?,
        showDeleted: Boolean?,
        singleEvents: Boolean,
        maxResults: Int,
    ): EventListResponseDto = EventListResponseDto()

    override suspend fun getEvent(eventId: String, calendarId: String): GoogleEventDto = getResult()

    override suspend fun insertEvent(event: GoogleEventDto, calendarId: String): GoogleEventDto = event

    override suspend fun patchEvent(
        eventId: String,
        event: GoogleEventDto,
        etag: String?,
        calendarId: String,
    ): GoogleEventDto = event

    override suspend fun deleteEvent(eventId: String, etag: String?, calendarId: String): Response<Unit> =
        Response.success(Unit)
}
