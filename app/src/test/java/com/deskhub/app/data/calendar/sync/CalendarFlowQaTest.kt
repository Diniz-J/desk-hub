package com.deskhub.app.data.calendar.sync

import com.deskhub.app.core.datastore.SyncTokenStore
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
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/**
 * Bateria de QA do fluxo do Google Calendar: cenarios de ponta do pull/push que
 * nao estavam cobertos e que protegem contra regressoes encontradas na revisao.
 *
 * - QA-CAL-01: paginacao do pull agrega todas as paginas e guarda o nextSyncToken.
 * - QA-CAL-02: o full sync repete o mesmo timeMin em todas as paginas.
 * - QA-CAL-03: evento local ja sincronizado nao e duplicado ao voltar no full sync.
 * - QA-CAL-04: cancelado no Google + delete local pendente efetiva a exclusao
 *   (nao vira falso conflito), mesmo quando o push do delete falha antes do pull.
 * - QA-CAL-05: cancelado no Google + edicao local pendente marca conflito real.
 */
class CalendarFlowQaTest {

    private val eventDao = FakeEventDao()
    private val pendingDao = FakePendingOperationDao()
    private val api = QaCalendarApi()
    private val authClient = QaAuthClient(token = "tok")
    private val tokenStore = QaSyncTokenStore()
    private val calendarRepository = QaCalendarRepository()

    private fun engine() =
        CalendarSyncEngine(api, eventDao, pendingDao, authClient, tokenStore, calendarRepository)

    private fun row(
        id: Long,
        syncState: SyncState,
        source: String = CalendarEvent.SOURCE_LOCAL,
        externalId: String? = null,
        etag: String? = null,
    ) = EventEntity(
        id = id,
        title = "Evento",
        description = null,
        // Dentro da janela de retencao, para o purge de retencao nao remover a linha.
        startAt = System.currentTimeMillis() + 86_400_000L,
        endAt = System.currentTimeMillis() + 86_400_000L + 3_600_000L,
        timeZone = "America/Sao_Paulo",
        isAllDay = false,
        location = null,
        source = source,
        externalId = externalId,
        etag = etag,
        syncState = syncState.name,
        updatedAt = 0,
        lastSyncedAt = null,
    )

    private fun remote(id: String, etag: String, summary: String = "Remoto", cancelled: Boolean = false) =
        GoogleEventDto(
            id = id,
            etag = etag,
            status = if (cancelled) "cancelled" else "confirmed",
            summary = summary,
            start = EventDateTimeDto(dateTime = "2026-12-10T09:00:00-03:00", timeZone = "America/Sao_Paulo"),
            end = EventDateTimeDto(dateTime = "2026-12-10T10:00:00-03:00", timeZone = "America/Sao_Paulo"),
        )

    @Test
    fun `QA-CAL-01 pull pagina todas as paginas e guarda o nextSyncToken da ultima`() = runBlocking {
        api.pages = listOf(
            EventListResponseDto(items = listOf(remote("g10", "\"e10\"")), nextPageToken = "P2"),
            EventListResponseDto(items = listOf(remote("g11", "\"e11\"")), nextSyncToken = "S-final"),
        )

        engine().sync()

        assertNotNull(eventDao.rows.values.firstOrNull { it.externalId == "g10" })
        assertNotNull(eventDao.rows.values.firstOrNull { it.externalId == "g11" })
        assertEquals("S-final", tokenStore.token)
        assertEquals(listOf<String?>(null, "P2"), api.pageTokens)
    }

    @Test
    fun `QA-CAL-02 full sync repete o mesmo timeMin em todas as paginas`() = runBlocking {
        api.pages = listOf(
            EventListResponseDto(items = listOf(remote("g1", "\"e1\"")), nextPageToken = "P2"),
            EventListResponseDto(items = listOf(remote("g2", "\"e2\"")), nextSyncToken = "S"),
        )

        engine().sync()

        // Duas chamadas, ambas com o mesmo timeMin nao nulo.
        assertEquals(2, api.timeMins.size)
        assertNotNull(api.timeMins[0])
        assertEquals(api.timeMins[0], api.timeMins[1])
    }

    @Test
    fun `QA-CAL-03 evento local ja sincronizado nao e duplicado no full sync`() = runBlocking {
        // Evento criado localmente, ja vinculado ao Google (source=local, externalId).
        eventDao.rows[1] = row(1, SyncState.SYNCED, source = CalendarEvent.SOURCE_LOCAL, externalId = "g1", etag = "\"e1\"")
        api.pages = listOf(EventListResponseDto(items = listOf(remote("g1", "\"e1\"")), nextSyncToken = "S"))

        engine().sync()

        val matches = eventDao.rows.values.filter { it.externalId == "g1" }
        assertEquals(1, matches.size)
        // Etag igual: nada muda, origem local preservada (o Google nao "rouba" a linha).
        assertEquals(CalendarEvent.SOURCE_LOCAL, matches.single().source)
    }

    @Test
    fun `QA-CAL-04 cancelado no Google com delete local pendente efetiva a exclusao sem falso conflito`() = runBlocking {
        eventDao.rows[4] = row(4, SyncState.PENDING_DELETE, source = CalendarEvent.SOURCE_GOOGLE, externalId = "g4", etag = "\"e4\"")
        pendingDao.opsByEventId[4] = PendingOperationEntity(
            eventId = 4, type = SyncOperationType.DELETE.name, externalId = "g4",
            state = PendingState.PENDING.name, createdAt = 4,
        )
        // Push do delete falha de forma transitoria (5xx): a linha sobrevive ate o pull.
        api.delete = { Response.error(503, "".toResponseBody("application/json".toMediaType())) }
        api.pages = listOf(EventListResponseDto(items = listOf(remote("g4", "\"e4\"", cancelled = true))))

        engine().sync()

        // Ambos os lados excluiram: linha e operacao somem, sem virar CONFLICT.
        assertNull(eventDao.getById(4))
        assertNull(pendingDao.getByEventId(4))
    }

    @Test
    fun `QA-CAL-05 cancelado no Google com edicao local pendente marca conflito real`() = runBlocking {
        // Sem op pendente: isola o comportamento do pull.
        eventDao.rows[5] = row(5, SyncState.PENDING_UPDATE, source = CalendarEvent.SOURCE_GOOGLE, externalId = "g5", etag = "\"e5\"")
        api.pages = listOf(EventListResponseDto(items = listOf(remote("g5", "\"e5\"", cancelled = true))))

        engine().sync()

        assertEquals(SyncState.CONFLICT.name, eventDao.getById(5)!!.syncState)
        assertTrue(eventDao.rows.containsKey(5))
    }
}

/**
 * CalendarApi de teste que serve paginas em sequencia e registra os parametros
 * de cada events.list (pageToken e timeMin), para as asserts de paginacao.
 */
private class QaCalendarApi : CalendarApi {
    var pages: List<EventListResponseDto> = listOf(EventListResponseDto())
    var delete: () -> Response<Unit> = { Response.success(Unit) }

    val pageTokens = mutableListOf<String?>()
    val timeMins = mutableListOf<String?>()
    private var call = 0

    override suspend fun listEvents(
        calendarId: String,
        syncToken: String?,
        pageToken: String?,
        timeMin: String?,
        timeMax: String?,
        showDeleted: Boolean?,
        singleEvents: Boolean,
        maxResults: Int,
    ): EventListResponseDto {
        pageTokens += pageToken
        timeMins += timeMin
        return pages.getOrElse(call++) { EventListResponseDto() }
    }

    override suspend fun listCalendars(
        pageToken: String?,
        minAccessRole: String?,
        showHidden: Boolean?,
    ): com.deskhub.app.data.calendar.dto.CalendarListResponseDto =
        com.deskhub.app.data.calendar.dto.CalendarListResponseDto()

    override suspend fun getEvent(eventId: String, calendarId: String): GoogleEventDto = GoogleEventDto()

    override suspend fun insertEvent(event: GoogleEventDto, calendarId: String): GoogleEventDto =
        event.copy(id = "id", etag = "\"e\"")

    override suspend fun patchEvent(
        eventId: String,
        event: GoogleEventDto,
        etag: String?,
        calendarId: String,
    ): GoogleEventDto = event.copy(etag = "\"e\"")

    override suspend fun deleteEvent(eventId: String, etag: String?, calendarId: String): Response<Unit> =
        delete()
}

private class QaSyncTokenStore(initial: String? = null) : SyncTokenStore {
    var token: String? = initial
    var lastFullSyncAt: Long? = null
    override suspend fun getSyncToken(calendarId: String): String? = token
    override suspend fun setSyncToken(calendarId: String, token: String) { this.token = token }
    override suspend fun clearSyncToken(calendarId: String) { token = null }
    override suspend fun getLastFullSyncAt(calendarId: String): Long? = lastFullSyncAt
    override suspend fun setLastFullSyncAt(calendarId: String, epochMillis: Long) {
        lastFullSyncAt = epochMillis
    }
}

/** Nenhum calendario conhecido: o motor cai no primary (fluxo single-calendar). */
private class QaCalendarRepository : com.deskhub.app.domain.repository.CalendarRepository {
    override fun observeCalendars(): Flow<List<com.deskhub.app.domain.model.Calendar>> =
        flowOf(emptyList())
    override suspend fun all(): List<com.deskhub.app.domain.model.Calendar> = emptyList()
    override suspend fun setSelected(calendarId: String, selected: Boolean) {}
    override suspend fun refreshFromGoogle(): Boolean = false
}

private class QaAuthClient(private val token: String?) : CalendarAuthClient {
    override val connection: Flow<CalendarConnection> = flowOf(CalendarConnection.Disconnected)
    override suspend fun peekAccessToken(): String? = token
    override suspend fun beginAuthorization(): AuthorizationStep = AuthorizationStep.Authorized
    override suspend fun completeAuthorization(resultData: Intent?): Result<Unit> = Result.success(Unit)
    override suspend fun disconnect() {}
}
