package com.deskhub.app.data.calendar

import android.content.Intent
import com.deskhub.app.data.calendar.auth.AuthorizationStep
import com.deskhub.app.data.calendar.auth.CalendarAuthClient
import com.deskhub.app.data.calendar.dto.CalendarListEntryDto
import com.deskhub.app.data.calendar.dto.CalendarListResponseDto
import com.deskhub.app.data.calendar.dto.EventListResponseDto
import com.deskhub.app.data.calendar.dto.GoogleEventDto
import com.deskhub.app.data.local.dao.CalendarDao
import com.deskhub.app.data.local.entity.CalendarEntity
import com.deskhub.app.domain.calendar.CalendarConnection
import com.deskhub.app.domain.model.Calendar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class CalendarRepositoryImplTest {

    private val dao = FakeCalendarDao()

    private fun repo(entries: List<CalendarListEntryDto>, token: String? = "tok") =
        CalendarRepositoryImpl(FakeListApi(entries), dao, FakeAuthClient(token))

    @Test
    fun `primeira descoberta seleciona so o primary`() = runBlocking {
        val changed = repo(
            listOf(
                CalendarListEntryDto(id = "primary", summary = "Rodrigo", accessRole = "owner", primary = true),
                CalendarListEntryDto(id = "holidays", summary = "Feriados", accessRole = "reader"),
            ),
        ).refreshFromGoogle()

        assertFalse(changed)
        val all = dao.getAll().associateBy { it.id }
        assertTrue(all.getValue("primary").selected)
        assertFalse(all.getValue("holidays").selected)
    }

    @Test
    fun `refresh preserva a escolha do usuario`() = runBlocking {
        // Usuario ja marcou "holidays" para sincronizar.
        dao.map["holidays"] = CalendarEntity("holidays", "Feriados", null, "reader", selected = true)

        repo(listOf(CalendarListEntryDto(id = "holidays", summary = "Feriados", accessRole = "reader")))
            .refreshFromGoogle()

        assertTrue(dao.getAll().single { it.id == "holidays" }.selected)
    }

    @Test
    fun `refresh remove calendarios que sumiram da conta`() = runBlocking {
        dao.map["gone"] = CalendarEntity("gone", "Antigo", null, "owner", selected = true)

        repo(listOf(CalendarListEntryDto(id = "primary", summary = "Rodrigo", accessRole = "owner", primary = true)))
            .refreshFromGoogle()

        assertNull(dao.map["gone"])
    }

    @Test
    fun `summaryOverride tem precedencia e accessRole define writable`() = runBlocking {
        repo(
            listOf(
                CalendarListEntryDto(
                    id = "c1",
                    summary = "Nome original",
                    summaryOverride = "Meu nome",
                    accessRole = "reader",
                ),
            ),
        ).refreshFromGoogle()

        val cal = dao.getAll().single().toDomain()
        assertEquals("Meu nome", cal.summary)
        assertFalse(cal.writable)
    }

    @Test
    fun `desconectado nao busca nem altera nada`() = runBlocking {
        dao.map["primary"] = CalendarEntity("primary", "Rodrigo", null, "owner", selected = true)

        val changed = repo(entries = emptyList(), token = null).refreshFromGoogle()

        assertFalse(changed)
        assertEquals(1, dao.getAll().size)
    }
}

private class FakeCalendarDao : CalendarDao {
    val map = linkedMapOf<String, CalendarEntity>()
    override fun observeAll(): Flow<List<CalendarEntity>> = flowOf(map.values.toList())
    override suspend fun getAll(): List<CalendarEntity> = map.values.toList()
    override suspend fun getSelected(): List<CalendarEntity> = map.values.filter { it.selected }
    override suspend fun getById(id: String): CalendarEntity? = map[id]
    override suspend fun upsert(calendar: CalendarEntity) { map[calendar.id] = calendar }
    override suspend fun upsertAll(calendars: List<CalendarEntity>) {
        calendars.forEach { map[it.id] = it }
    }
    override suspend fun setSelected(id: String, selected: Boolean) {
        map[id]?.let { map[id] = it.copy(selected = selected) }
    }
    override suspend fun deleteNotIn(ids: List<String>) {
        map.keys.toList().forEach { if (it !in ids) map.remove(it) }
    }
}

private class FakeListApi(private val entries: List<CalendarListEntryDto>) : CalendarApi {
    override suspend fun listCalendars(
        pageToken: String?,
        minAccessRole: String?,
        showHidden: Boolean?,
    ): CalendarListResponseDto = CalendarListResponseDto(items = entries)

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

    override suspend fun getEvent(eventId: String, calendarId: String): GoogleEventDto = GoogleEventDto()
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

private class FakeAuthClient(private val token: String?) : CalendarAuthClient {
    override val connection: Flow<CalendarConnection> = flowOf(CalendarConnection.Disconnected)
    override suspend fun peekAccessToken(): String? = token
    override suspend fun beginAuthorization(): AuthorizationStep = AuthorizationStep.Authorized
    override suspend fun completeAuthorization(resultData: Intent?): Result<Unit> = Result.success(Unit)
    override suspend fun disconnect() {}
}
