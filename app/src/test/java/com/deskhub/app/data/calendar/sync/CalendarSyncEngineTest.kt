package com.deskhub.app.data.calendar.sync

import com.deskhub.app.data.calendar.CalendarApi
import com.deskhub.app.data.calendar.auth.AuthorizationStep
import com.deskhub.app.data.calendar.auth.CalendarAuthClient
import com.deskhub.app.data.calendar.dto.EventDateTimeDto
import com.deskhub.app.data.calendar.dto.EventListResponseDto
import com.deskhub.app.data.calendar.dto.GoogleEventDto
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.PendingOperationEntity
import com.deskhub.app.data.repository.FakeEventDao
import com.deskhub.app.data.repository.FakePendingOperationDao
import com.deskhub.app.domain.calendar.CalendarConnection
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.PendingState
import com.deskhub.app.domain.model.SyncOperationType
import com.deskhub.app.domain.model.SyncState
import android.content.Intent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class CalendarSyncEngineTest {

    private val eventDao = FakeEventDao()
    private val pendingDao = FakePendingOperationDao()
    private val api = FakeCalendarApi()
    private val authClient = FakeAuthClient(token = "tok")
    private val tokenStore = FakeSyncTokenStore()

    private fun engine() = CalendarSyncEngine(api, eventDao, pendingDao, authClient, tokenStore)

    private fun localRow(id: Long, syncState: SyncState, externalId: String? = null, etag: String? = null) =
        EventEntity(
            id = id,
            title = "Evento",
            description = null,
            startAt = 0,
            endAt = 0,
            timeZone = "America/Sao_Paulo",
            isAllDay = false,
            location = null,
            source = CalendarEvent.SOURCE_LOCAL,
            externalId = externalId,
            etag = etag,
            syncState = syncState.name,
            updatedAt = 0,
            lastSyncedAt = null,
        )

    private fun op(eventId: Long, type: SyncOperationType, externalId: String? = null) =
        PendingOperationEntity(
            eventId = eventId,
            type = type.name,
            externalId = externalId,
            state = PendingState.PENDING.name,
            createdAt = eventId,
        )

    @Test
    fun `CREATE bem-sucedido vincula externalId e marca SYNCED`() = runBlocking {
        eventDao.rows[1] = localRow(1, SyncState.PENDING_CREATE)
        pendingDao.opsByEventId[1] = op(1, SyncOperationType.CREATE)
        api.insert = { it.copy(id = "g-new", etag = "\"e1\"") }

        val result = engine().sync()

        assertEquals(SyncResult.SUCCESS, result)
        val row = eventDao.rows.getValue(1)
        assertEquals("g-new", row.externalId)
        assertEquals("\"e1\"", row.etag)
        assertEquals(SyncState.SYNCED.name, row.syncState)
        assertNotNull(row.lastSyncedAt)
        assertNull(pendingDao.getByEventId(1))
    }

    @Test
    fun `UPDATE com 412 marca CONFLICT e descarta a operacao sem retry`() = runBlocking {
        eventDao.rows[2] = localRow(2, SyncState.PENDING_UPDATE, externalId = "g2", etag = "\"old\"")
        pendingDao.opsByEventId[2] = op(2, SyncOperationType.UPDATE, externalId = "g2")
        api.patch = { throw httpError(412) }

        val result = engine().sync()

        assertEquals(SyncResult.SUCCESS, result)
        assertEquals(SyncState.CONFLICT.name, eventDao.rows.getValue(2).syncState)
        assertNull(pendingDao.getByEventId(2))
    }

    @Test
    fun `DELETE bem-sucedido remove a linha e a operacao`() = runBlocking {
        eventDao.rows[3] = localRow(3, SyncState.PENDING_DELETE, externalId = "g3", etag = "\"e3\"")
        pendingDao.opsByEventId[3] = op(3, SyncOperationType.DELETE, externalId = "g3")
        api.delete = { Response.success(Unit) }

        val result = engine().sync()

        assertEquals(SyncResult.SUCCESS, result)
        assertNull(eventDao.getById(3))
        assertNull(pendingDao.getByEventId(3))
    }

    @Test
    fun `DELETE com 410 trata como ja excluido`() = runBlocking {
        eventDao.rows[4] = localRow(4, SyncState.PENDING_DELETE, externalId = "g4")
        pendingDao.opsByEventId[4] = op(4, SyncOperationType.DELETE, externalId = "g4")
        api.delete = { Response.error(410, "".toResponseBody("application/json".toMediaType())) }

        val result = engine().sync()

        assertEquals(SyncResult.SUCCESS, result)
        assertNull(eventDao.getById(4))
        assertNull(pendingDao.getByEventId(4))
    }

    @Test
    fun `falha de rede mantem a operacao em FAILED e pede retry`() = runBlocking {
        eventDao.rows[5] = localRow(5, SyncState.PENDING_CREATE)
        pendingDao.opsByEventId[5] = op(5, SyncOperationType.CREATE)
        api.insert = { throw IOException("sem rede") }

        val result = engine().sync()

        assertEquals(SyncResult.RETRY, result)
        val stillQueued = pendingDao.getByEventId(5)!!
        assertEquals(PendingState.FAILED.name, stillQueued.state)
        assertEquals(1, stillQueued.attempts)
        // Evento permanece pendente (nao foi marcado SYNCED).
        assertEquals(SyncState.PENDING_CREATE.name, eventDao.rows.getValue(5).syncState)
    }

    @Test
    fun `sem token nao drena a fila`() = runBlocking {
        eventDao.rows[6] = localRow(6, SyncState.PENDING_CREATE)
        pendingDao.opsByEventId[6] = op(6, SyncOperationType.CREATE)
        val offline = CalendarSyncEngine(api, eventDao, pendingDao, FakeAuthClient(token = null), tokenStore)

        val result = offline.sync()

        assertEquals(SyncResult.SUCCESS, result)
        assertNotNull(pendingDao.getByEventId(6))
        assertEquals(0, api.insertCalls)
    }

    // --- Pull ---

    private fun remoteDto(id: String, etag: String, summary: String = "Remoto", cancelled: Boolean = false) =
        GoogleEventDto(
            id = id,
            etag = etag,
            status = if (cancelled) "cancelled" else "confirmed",
            summary = summary,
            start = EventDateTimeDto(dateTime = "2026-12-10T09:00:00-03:00", timeZone = "America/Sao_Paulo"),
            end = EventDateTimeDto(dateTime = "2026-12-10T10:00:00-03:00", timeZone = "America/Sao_Paulo"),
        )

    @Test
    fun `pull insere evento novo do Google e guarda o nextSyncToken`() = runBlocking {
        api.list = { _, _ -> EventListResponseDto(items = listOf(remoteDto("g10", "\"e10\"")), nextSyncToken = "S1") }

        engine().sync()

        val row = eventDao.rows.values.single { it.externalId == "g10" }
        assertEquals(CalendarEvent.SOURCE_GOOGLE, row.source)
        assertEquals(SyncState.SYNCED.name, row.syncState)
        assertEquals("S1", tokenStore.token)
    }

    @Test
    fun `pull de evento cancelado remove a linha sincronizada`() = runBlocking {
        eventDao.rows[20] = localRow(20, SyncState.SYNCED, externalId = "g20", etag = "\"e\"")
        api.list = { _, _ -> EventListResponseDto(items = listOf(remoteDto("g20", "\"e\"", cancelled = true))) }

        engine().sync()

        assertNull(eventDao.getById(20))
    }

    @Test
    fun `pull aplica mudanca remota em evento sincronizado`() = runBlocking {
        eventDao.rows[21] = localRow(21, SyncState.SYNCED, externalId = "g21", etag = "\"old\"")
        api.list = { _, _ -> EventListResponseDto(items = listOf(remoteDto("g21", "\"new\"", summary = "Atualizado"))) }

        engine().sync()

        val row = eventDao.getById(21)!!
        assertEquals("Atualizado", row.title)
        assertEquals("\"new\"", row.etag)
        assertEquals(SyncState.SYNCED.name, row.syncState)
    }

    @Test
    fun `pull com mudanca local pendente e remota marca CONFLICT`() = runBlocking {
        eventDao.rows[22] = localRow(22, SyncState.PENDING_UPDATE, externalId = "g22", etag = "\"old\"")
        // Sem op pendente: isola o comportamento do pull.
        api.list = { _, _ -> EventListResponseDto(items = listOf(remoteDto("g22", "\"new\""))) }

        engine().sync()

        assertEquals(SyncState.CONFLICT.name, eventDao.getById(22)!!.syncState)
    }

    @Test
    fun `syncToken expirado (410) limpa o token e refaz full sync`() = runBlocking {
        tokenStore.token = "STALE"
        api.list = { syncToken, _ ->
            if (syncToken != null) throw httpError(410) else EventListResponseDto(nextSyncToken = "FRESH")
        }

        val result = engine().sync()

        assertEquals(SyncResult.SUCCESS, result)
        assertEquals("FRESH", tokenStore.token)
        assertEquals(listOf<String?>("STALE", null), api.listSyncTokens)
    }

    private fun httpError(code: Int): HttpException =
        HttpException(Response.error<Any>(code, "".toResponseBody("application/json".toMediaType())))
}

/** CalendarApi configuravel por lambdas; so os metodos usados no push importam. */
private class FakeCalendarApi : CalendarApi {
    var insert: (GoogleEventDto) -> GoogleEventDto = { it.copy(id = "id", etag = "\"e\"") }
    var patch: (GoogleEventDto) -> GoogleEventDto = { it.copy(etag = "\"e\"") }
    var delete: () -> Response<Unit> = { Response.success(Unit) }
    var list: (String?, String?) -> EventListResponseDto = { _, _ -> EventListResponseDto() }
    var insertCalls = 0
    val listSyncTokens = mutableListOf<String?>()

    override suspend fun listEvents(
        calendarId: String,
        syncToken: String?,
        pageToken: String?,
        timeMin: String?,
        showDeleted: Boolean?,
        singleEvents: Boolean,
        maxResults: Int,
    ): EventListResponseDto {
        listSyncTokens += syncToken
        return list(syncToken, pageToken)
    }

    override suspend fun getEvent(eventId: String, calendarId: String): GoogleEventDto = GoogleEventDto()

    override suspend fun insertEvent(event: GoogleEventDto, calendarId: String): GoogleEventDto {
        insertCalls++
        return insert(event)
    }

    override suspend fun patchEvent(
        eventId: String,
        event: GoogleEventDto,
        etag: String?,
        calendarId: String,
    ): GoogleEventDto = patch(event)

    override suspend fun deleteEvent(eventId: String, etag: String?, calendarId: String): Response<Unit> =
        delete()
}

private class FakeSyncTokenStore(initial: String? = null) : com.deskhub.app.core.datastore.SyncTokenStore {
    var token: String? = initial
    override suspend fun getSyncToken(): String? = token
    override suspend fun setSyncToken(token: String) { this.token = token }
    override suspend fun clearSyncToken() { token = null }
}

private class FakeAuthClient(private val token: String?) : CalendarAuthClient {
    override val connection: Flow<CalendarConnection> = flowOf(CalendarConnection.Disconnected)
    override suspend fun peekAccessToken(): String? = token
    override suspend fun beginAuthorization(): AuthorizationStep = AuthorizationStep.Authorized
    override suspend fun completeAuthorization(resultData: Intent?): Result<Unit> = Result.success(Unit)
    override suspend fun disconnect() {}
}
