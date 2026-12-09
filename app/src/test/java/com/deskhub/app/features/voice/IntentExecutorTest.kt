package com.deskhub.app.features.voice

import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.Note
import com.deskhub.app.domain.model.Task
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.NoteRepository
import com.deskhub.app.domain.repository.TaskRepository
import com.deskhub.app.domain.weather.CurrentWeather
import com.deskhub.app.domain.weather.Weather
import com.deskhub.app.domain.weather.WeatherCondition
import com.deskhub.app.domain.weather.WeatherLocation
import com.deskhub.app.domain.weather.WeatherRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class IntentExecutorTest {

    private val zone: ZoneId = ZoneId.of("America/Sao_Paulo")
    // Ancora fixa: 2026-12-08 10:00 no fuso de teste.
    private val nowInstant = LocalDateTime.of(2026, 12, 8, 10, 0).atZone(zone).toInstant()

    private val events = FakeEventRepository()
    private val tasks = FakeTaskRepository()
    private val notes = FakeNoteRepository()
    private val weather = FakeWeatherRepository()

    private val executor = IntentExecutor(events, tasks, notes, weather, zone) { nowInstant }

    @Test
    fun `criar evento persiste e confirma com data falada`() = runTest {
        val start = LocalDateTime.of(2026, 12, 9, 15, 0)
        val msg = executor.execute(VoiceIntent.CreateEvent("Reunião", start, start.plusHours(1)))

        val saved = events.saved!!
        assertEquals("Reunião", saved.title)
        assertEquals(start.atZone(zone).toInstant(), saved.startAt)
        assertEquals(zone.id, saved.timeZone)
        assertTrue(msg.contains("Reunião"))
        assertTrue(msg.contains("amanhã"))
        assertTrue(msg.contains("15:00"))
    }

    @Test
    fun `criar tarefa com prazo persiste dueDate`() = runTest {
        val msg = executor.execute(VoiceIntent.CreateTask("Pagar aluguel", LocalDate.of(2026, 12, 11)))
        assertEquals("Pagar aluguel", tasks.saved!!.title)
        assertEquals(LocalDate.of(2026, 12, 11).atStartOfDay(zone).toInstant(), tasks.saved!!.dueDate)
        assertTrue(msg.contains("Pagar aluguel"))
    }

    @Test
    fun `criar tarefa sem prazo deixa dueDate nulo`() = runTest {
        executor.execute(VoiceIntent.CreateTask("Estudar", null))
        assertNull(tasks.saved!!.dueDate)
    }

    @Test
    fun `criar nota persiste o conteudo`() = runTest {
        val msg = executor.execute(VoiceIntent.CreateNote("Comprar café"))
        assertEquals("Comprar café", notes.saved!!.content)
        assertTrue(msg.contains("Comprar café"))
    }

    @Test
    fun `proximo evento fala o titulo`() = runTest {
        events.upcoming = listOf(
            CalendarEvent(title = "Dentista", startAt = nowInstant.plusSeconds(3600), endAt = nowInstant.plusSeconds(7200)),
        )
        val msg = executor.execute(VoiceIntent.QueryAgenda(TimeScope.NEXT))
        assertTrue(msg.contains("Dentista"))
    }

    @Test
    fun `sem eventos proximos avisa`() = runTest {
        val msg = executor.execute(VoiceIntent.QueryAgenda(TimeScope.NEXT))
        assertTrue(msg.contains("não tem eventos próximos"))
    }

    @Test
    fun `tarefas pendentes resumem contagem`() = runTest {
        val t = Task(title = "A", createdAt = nowInstant, updatedAt = nowInstant)
        tasks.pending = listOf(t, t.copy(title = "B"))
        val msg = executor.execute(VoiceIntent.QueryTasks)
        assertTrue(msg.contains("2"))
        assertTrue(msg.contains("A"))
    }

    @Test
    fun `clima agora fala temperatura e cidade`() = runTest {
        val msg = executor.execute(VoiceIntent.QueryWeather(TimeScope.NOW))
        assertTrue(msg.contains("Nilópolis"))
        assertTrue(msg.contains("24"))
    }

    @Test
    fun `clima sem cidade avisa`() = runTest {
        weather.location = null
        val msg = executor.execute(VoiceIntent.QueryWeather(TimeScope.NOW))
        assertTrue(msg.contains("Nenhuma cidade"))
    }

    @Test
    fun `help e unknown falam texto fixo`() = runTest {
        assertTrue(executor.execute(VoiceIntent.Help).contains("Posso criar"))
        assertTrue(executor.execute(VoiceIntent.Unknown("xyz")).contains("Não entendi"))
    }
}

class FakeEventRepository : EventRepository {
    var saved: CalendarEvent? = null
    var upcoming: List<CalendarEvent> = emptyList()
    override fun observeAll(): Flow<List<CalendarEvent>> = flowOf(emptyList())
    override fun observeUpcoming(from: Instant): Flow<List<CalendarEvent>> = flowOf(upcoming)
    override fun observeInRange(from: Instant, to: Instant): Flow<List<CalendarEvent>> = flowOf(upcoming)
    override suspend fun upsert(event: CalendarEvent): Long { saved = event; return 1 }
    override suspend fun delete(id: Long) {}
    override suspend fun createSeries(events: List<CalendarEvent>) {}
    override suspend fun deleteSeries(seriesId: String) {}
    override fun observePendingCount(): Flow<Int> = flowOf(0)
    override fun observeConflictCount(): Flow<Int> = flowOf(0)
    override fun observeConflicts(): Flow<List<CalendarEvent>> = flowOf(emptyList())
}

class FakeTaskRepository : TaskRepository {
    var saved: Task? = null
    var pending: List<Task> = emptyList()
    override fun observeAll(): Flow<List<Task>> = flowOf(emptyList())
    override fun observePending(): Flow<List<Task>> = flowOf(pending)
    override suspend fun upsert(task: Task): Long { saved = task; return 1 }
    override suspend fun setCompleted(id: Long, completed: Boolean) {}
    override suspend fun delete(id: Long) {}
}

class FakeNoteRepository : NoteRepository {
    var saved: Note? = null
    var upsertCount = 0
    override fun observeAll(): Flow<List<Note>> = flowOf(emptyList())
    override fun observeForDate(date: LocalDate): Flow<List<Note>> = flowOf(emptyList())
    override suspend fun upsert(note: Note): Long { saved = note; upsertCount++; return 1 }
    override suspend fun delete(id: Long) {}
}

class FakeWeatherRepository : WeatherRepository {
    var location: WeatherLocation? = WeatherLocation("Nilópolis", "RJ", "Brasil", -22.8, -43.4)
    override suspend fun getSelectedLocation(): WeatherLocation? = location
    override suspend fun setSelectedLocation(location: WeatherLocation) {}
    override suspend fun getWeather(location: WeatherLocation, forceRefresh: Boolean): Result<Weather> =
        Result.success(
            Weather(
                location = location,
                current = CurrentWeather(24.0, 29.0, 88, 0.0, 5.0, true, WeatherCondition.CLEAR),
                hourly = emptyList(),
                daily = emptyList(),
                observedAt = Instant.EPOCH,
            ),
        )
    override suspend fun searchLocations(query: String): Result<List<WeatherLocation>> = Result.success(emptyList())
}
