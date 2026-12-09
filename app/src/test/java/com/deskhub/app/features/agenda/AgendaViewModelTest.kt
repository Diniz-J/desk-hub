package com.deskhub.app.features.agenda

import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.RecurrenceFrequency
import com.deskhub.app.domain.model.Calendar
import com.deskhub.app.domain.model.Task
import com.deskhub.app.domain.repository.CalendarRepository
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.TaskRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Cobre a montagem de startAt/endAt a partir dos campos do seletor de evento:
 * evento com horario, dia inteiro (fim exclusivo) e coercao de fim invalido.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AgendaViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val zone: ZoneId = ZoneId.systemDefault()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `task com prazo grava dueDate no inicio do dia e sem prazo grava null`() = runTest(dispatcher) {
        val tasks = FakeTaskRepository()
        val vm = AgendaViewModel(tasks, FakeEventRepository(), FakeCalendarRepository())

        // Com prazo.
        vm.startNewTask()
        val due = LocalDate.of(2026, 12, 25)
        vm.updateComposing { (it as Composing.NewTask).copy(title = "Pagar", hasDueDate = true, dueDate = due) }
        vm.saveComposing()
        runCurrent()
        assertEquals(due.atStartOfDay(zone).toInstant(), tasks.saved!!.dueDate)

        // Sem prazo: o toggle desligado ignora a data escolhida.
        vm.startNewTask()
        vm.updateComposing { (it as Composing.NewTask).copy(title = "Ligar", hasDueDate = false, dueDate = due) }
        vm.saveComposing()
        runCurrent()
        assertNull(tasks.saved!!.dueDate)
    }

    @Test
    fun `evento com horario monta startAt e endAt a partir dos campos`() = runTest(dispatcher) {
        val repo = FakeEventRepository()
        val vm = AgendaViewModel(FakeTaskRepository(), repo, FakeCalendarRepository())
        vm.startNewEvent()
        val date = LocalDate.of(2026, 12, 20)
        vm.updateComposing {
            (it as Composing.NewEvent).copy(
                title = "Call",
                allDay = false,
                startDate = date,
                startTime = LocalTime.of(14, 30),
                endDate = date,
                endTime = LocalTime.of(16, 0),
            )
        }

        vm.saveComposing()
        runCurrent()

        val saved = repo.saved!!
        assertEquals(date.atTime(LocalTime.of(14, 30)).atZone(zone).toInstant(), saved.startAt)
        assertEquals(date.atTime(LocalTime.of(16, 0)).atZone(zone).toInstant(), saved.endAt)
        assertFalse(saved.isAllDay)
    }

    @Test
    fun `evento dia inteiro usa inicio do dia e fim exclusivo`() = runTest(dispatcher) {
        val repo = FakeEventRepository()
        val vm = AgendaViewModel(FakeTaskRepository(), repo, FakeCalendarRepository())
        vm.startNewEvent()
        val date = LocalDate.of(2026, 12, 20)
        vm.updateComposing {
            (it as Composing.NewEvent).copy(title = "Trip", allDay = true, startDate = date, endDate = date)
        }

        vm.saveComposing()
        runCurrent()

        val saved = repo.saved!!
        assertEquals(date.atStartOfDay(zone).toInstant(), saved.startAt)
        assertEquals(date.plusDays(1).atStartOfDay(zone).toInstant(), saved.endAt)
        assertTrue(saved.isAllDay)
    }

    @Test
    fun `editar evento preserva id externalId e source e aplica as mudancas`() = runTest(dispatcher) {
        val repo = FakeEventRepository()
        val vm = AgendaViewModel(FakeTaskRepository(), repo, FakeCalendarRepository())
        val date = LocalDate.of(2026, 12, 20)
        val original = CalendarEvent(
            id = 7,
            title = "Reuniao",
            startAt = date.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant(),
            endAt = date.atTime(LocalTime.of(10, 0)).atZone(zone).toInstant(),
            source = CalendarEvent.SOURCE_GOOGLE,
            externalId = "g7",
            etag = "\"e7\"",
        )
        vm.startEditEvent(original)
        vm.updateComposing {
            (it as Composing.NewEvent).copy(
                title = "Reuniao movida",
                startTime = LocalTime.of(11, 0),
                endTime = LocalTime.of(12, 0),
            )
        }

        vm.saveComposing()
        runCurrent()

        val saved = repo.saved!!
        assertEquals(7L, saved.id)
        assertEquals("g7", saved.externalId)
        assertEquals(CalendarEvent.SOURCE_GOOGLE, saved.source)
        assertEquals("\"e7\"", saved.etag)
        assertEquals("Reuniao movida", saved.title)
        assertEquals(date.atTime(LocalTime.of(11, 0)).atZone(zone).toInstant(), saved.startAt)
        assertEquals(date.atTime(LocalTime.of(12, 0)).atZone(zone).toInstant(), saved.endAt)
    }

    @Test
    fun `fim anterior ao inicio vira bloco de uma hora`() = runTest(dispatcher) {
        val repo = FakeEventRepository()
        val vm = AgendaViewModel(FakeTaskRepository(), repo, FakeCalendarRepository())
        vm.startNewEvent()
        val date = LocalDate.of(2026, 12, 20)
        vm.updateComposing {
            (it as Composing.NewEvent).copy(
                title = "X",
                startDate = date,
                startTime = LocalTime.of(10, 0),
                endDate = date,
                endTime = LocalTime.of(9, 0),
            )
        }

        vm.saveComposing()
        runCurrent()

        val saved = repo.saved!!
        val expectedStart = date.atTime(LocalTime.of(10, 0)).atZone(zone).toInstant()
        assertEquals(expectedStart, saved.startAt)
        assertEquals(expectedStart.plusSeconds(60 * 60), saved.endAt)
    }

    @Test
    fun `evento semanal materializa uma ocorrencia por dia selecionado com mesmo seriesId`() = runTest(dispatcher) {
        val repo = FakeEventRepository()
        val vm = AgendaViewModel(FakeTaskRepository(), repo, FakeCalendarRepository())
        vm.startNewEvent()
        val monday = LocalDate.of(2026, 12, 7)
        vm.updateComposing {
            (it as Composing.NewEvent).copy(
                title = "Gym",
                allDay = false,
                startDate = monday,
                startTime = LocalTime.of(7, 0),
                endDate = monday,
                endTime = LocalTime.of(8, 0),
                frequency = RecurrenceFrequency.WEEKLY,
                recurrenceWeekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
                recurrenceUntil = LocalDate.of(2026, 12, 18),
            )
        }
        vm.saveComposing()
        runCurrent()

        val series = repo.savedSeries!!
        // seg 7, qua 9, sex 11, seg 14, qua 16, sex 18 = 6 ocorrencias.
        assertEquals(6, series.size)
        // Todas na mesma serie (um unico seriesId, nao nulo).
        assertEquals(1, series.mapNotNull { it.seriesId }.toSet().size)
        assertEquals(6, series.count { it.seriesId != null })
        // Preserva a hora e a duracao (1h) da ancora.
        val firstStart = monday.atTime(LocalTime.of(7, 0)).atZone(zone).toInstant()
        assertEquals(firstStart, series.first().startAt)
        assertTrue(series.all { it.endAt.epochSecond - it.startAt.epochSecond == 3600L })
        // Nada passou pelo caminho de evento avulso.
        assertNull(repo.saved)
    }

    @Test
    fun `calendarColors mapeia cor por calendario e colorHexFor resolve pela origem`() = runTest(dispatcher) {
        val repo = FakeCalendarRepository(
            listOf(
                Calendar(id = "primary", summary = "Primary", colorHex = "#4986e7", accessRole = Calendar.ACCESS_OWNER, selected = true),
                Calendar(id = "holidays", summary = "Feriados", colorHex = null, accessRole = Calendar.ACCESS_READER, selected = true),
            ),
        )
        val vm = AgendaViewModel(FakeTaskRepository(), FakeEventRepository(), repo)
        // Precisa de um coletor ativo: o uiState usa WhileSubscribed.
        backgroundScope.launch { vm.uiState.collect {} }
        runCurrent()

        val state = vm.uiState.value
        // So calendarios com cor entram no mapa.
        assertEquals(mapOf("primary" to "#4986e7"), state.calendarColors)
        val now = Instant.now()
        assertEquals("#4986e7", state.colorHexFor(CalendarEvent(title = "A", startAt = now, endAt = now, calendarId = "primary")))
        assertNull(state.colorHexFor(CalendarEvent(title = "B", startAt = now, endAt = now, calendarId = "holidays")))
        assertNull(state.colorHexFor(CalendarEvent(title = "C", startAt = now, endAt = now, calendarId = null)))
    }

    @Test
    fun `a agenda consulta a janela dos proximos 30 dias`() = runTest(dispatcher) {
        val repo = FakeEventRepository()
        val vm = AgendaViewModel(FakeTaskRepository(), repo, FakeCalendarRepository())
        // A janela so e pedida quando alguem observa o uiState (combine preguicoso).
        val job = launch { vm.uiState.collect {} }
        runCurrent()

        val today = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        assertEquals(today, repo.rangeFrom)
        assertEquals(LocalDate.now(zone).plusDays(30).atStartOfDay(zone).toInstant(), repo.rangeTo)
        job.cancel()
    }
}

/** EventRepository de teste: guarda o ultimo evento salvo; o resto e no-op. */
private class FakeCalendarRepository(
    private val calendars: List<Calendar> = emptyList(),
) : CalendarRepository {
    override fun observeCalendars(): Flow<List<Calendar>> = flowOf(calendars)
    override suspend fun all(): List<Calendar> = calendars
    override suspend fun setSelected(calendarId: String, selected: Boolean) {}
    override suspend fun refreshFromGoogle(): Boolean = false
}

private class FakeEventRepository : EventRepository {
    var saved: CalendarEvent? = null
    var savedSeries: List<CalendarEvent>? = null
    // Guarda a janela pedida pela agenda, para o teste checar o intervalo.
    var rangeFrom: java.time.Instant? = null
    var rangeTo: java.time.Instant? = null
    override fun observeAll(): Flow<List<CalendarEvent>> = flowOf(emptyList())
    override fun observeUpcoming(from: java.time.Instant): Flow<List<CalendarEvent>> = flowOf(emptyList())
    override fun observeInRange(from: java.time.Instant, to: java.time.Instant): Flow<List<CalendarEvent>> {
        rangeFrom = from
        rangeTo = to
        return flowOf(emptyList())
    }
    override suspend fun upsert(event: CalendarEvent): Long { saved = event; return 1 }
    override suspend fun delete(id: Long) {}
    override suspend fun createSeries(events: List<CalendarEvent>) { savedSeries = events }
    override suspend fun deleteSeries(seriesId: String) {}
    override fun observePendingCount(): Flow<Int> = flowOf(0)
    override fun observeConflictCount(): Flow<Int> = flowOf(0)
    override fun observeConflicts(): Flow<List<CalendarEvent>> = flowOf(emptyList())
}

private class FakeTaskRepository : TaskRepository {
    var saved: Task? = null
    override fun observeAll(): Flow<List<Task>> = flowOf(emptyList())
    override fun observePending(): Flow<List<Task>> = flowOf(emptyList())
    override suspend fun upsert(task: Task): Long { saved = task; return 1 }
    override suspend fun setCompleted(id: Long, completed: Boolean) {}
    override suspend fun delete(id: Long) {}
}
