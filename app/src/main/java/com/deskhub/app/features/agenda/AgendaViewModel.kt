package com.deskhub.app.features.agenda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.core.util.RecurrenceExpander
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.RecurrenceFrequency
import com.deskhub.app.domain.model.RecurrenceRule
import com.deskhub.app.domain.model.Task
import com.deskhub.app.domain.repository.CalendarRepository
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

data class AgendaUiState(
    val tasks: List<Task> = emptyList(),
    val events: List<CalendarEvent> = emptyList(),
    val composing: Composing? = null,
    // Calendarios somente leitura (feriados, assinados): seus eventos aparecem,
    // mas nao podem ser editados nem excluidos.
    val readOnlyCalendarIds: Set<String> = emptySet(),
    // Cor de cada calendario (id -> hex "#RRGGBB"), vinda do Google. Usada para
    // colorir o marcador do evento por calendario de origem.
    val calendarColors: Map<String, String> = emptyMap(),
) {
    /** Um evento e editavel a menos que venha de um calendario somente leitura. */
    fun isEditable(event: CalendarEvent): Boolean =
        event.calendarId == null || event.calendarId !in readOnlyCalendarIds

    /** Hex da cor do calendario de origem do evento, ou null se nao houver. */
    fun colorHexFor(event: CalendarEvent): String? =
        event.calendarId?.let { calendarColors[it] }
}

sealed interface Composing {
    data class NewTask(
        val title: String = "",
        val description: String = "",
        val hasDueDate: Boolean = false,
        val dueDate: LocalDate = LocalDate.now(),
    ) : Composing
    data class NewEvent(
        val title: String = "",
        val location: String = "",
        val allDay: Boolean = false,
        val startDate: LocalDate = LocalDate.now(),
        val startTime: LocalTime = LocalTime.now(),
        val endDate: LocalDate = LocalDate.now(),
        val endTime: LocalTime = LocalTime.now(),
        // Recorrencia (so na criacao): null = nao repete. WEEKLY usa
        // [recurrenceWeekdays]; [recurrenceUntil] e o fim inclusivo.
        val frequency: RecurrenceFrequency? = null,
        val recurrenceWeekdays: Set<DayOfWeek> = emptySet(),
        val recurrenceUntil: LocalDate = LocalDate.now().plusMonths(1),
        // Evento sendo editado (null = criacao). Guardado inteiro para preservar
        // id/source/externalId/etag ao salvar — o resto vira copia por cima dele.
        val editing: CalendarEvent? = null,
    ) : Composing
}

class AgendaViewModel(
    private val taskRepository: TaskRepository,
    private val eventRepository: EventRepository,
    private val calendarRepository: CalendarRepository,
) : ViewModel() {

    private val composing = MutableStateFlow<Composing?>(null)

    // A agenda mostra os proximos 30 dias: do inicio de hoje ate o fim do 30o
    // dia. O limite espelha o horizonte que o sync baixa do Google
    // (PULL_FUTURE_DAYS); alem disso o dado nem existe no banco. A janela e
    // fixada quando o ViewModel nasce (a tela recria o VM ao reabrir).
    private val zone = ZoneId.systemDefault()
    private val windowFrom = LocalDate.now(zone).atStartOfDay(zone).toInstant()
    private val windowTo = LocalDate.now(zone).plusDays(AGENDA_WINDOW_DAYS).atStartOfDay(zone).toInstant()

    val uiState: StateFlow<AgendaUiState> = combine(
        taskRepository.observeAll(),
        eventRepository.observeInRange(windowFrom, windowTo),
        composing,
        calendarRepository.observeCalendars(),
    ) { tasks, events, c, calendars ->
        val readOnlyIds = calendars.filterNot { it.writable }.map { it.id }.toSet()
        val colors = calendars.mapNotNull { cal -> cal.colorHex?.let { cal.id to it } }.toMap()
        AgendaUiState(tasks, events, c, readOnlyIds, colors)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), AgendaUiState())

    fun startNewTask() { composing.value = Composing.NewTask() }

    fun startNewEvent() {
        // Comeca na proxima hora cheia, bloco de 1h — so um ponto de partida; o
        // usuario ajusta data/hora/fim nos seletores antes de salvar.
        val start = LocalDateTime.now(zone).withMinute(0).withSecond(0).withNano(0).plusHours(1)
        val end = start.plusHours(1)
        composing.value = Composing.NewEvent(
            startDate = start.toLocalDate(),
            startTime = start.toLocalTime(),
            endDate = end.toLocalDate(),
            endTime = end.toLocalTime(),
        )
    }

    fun startEditEvent(event: CalendarEvent) {
        val start = event.startAt.atZone(zone)
        // O fim de um evento de dia inteiro e exclusivo (meia-noite do dia
        // seguinte); recuar 1s devolve o ultimo dia real para o seletor.
        val end = (if (event.isAllDay) event.endAt.minusSeconds(1) else event.endAt).atZone(zone)
        composing.value = Composing.NewEvent(
            title = event.title,
            location = event.location.orEmpty(),
            allDay = event.isAllDay,
            startDate = start.toLocalDate(),
            startTime = start.toLocalTime(),
            endDate = end.toLocalDate(),
            endTime = end.toLocalTime(),
            editing = event,
        )
    }

    fun cancelComposing() { composing.value = null }

    fun updateComposing(update: (Composing) -> Composing) {
        composing.value = composing.value?.let(update)
    }

    fun saveComposing() {
        val current = composing.value ?: return
        val now = Instant.now()
        when (current) {
            is Composing.NewTask -> {
                if (current.title.isBlank()) { composing.value = null; return }
                val task = Task(
                    title = current.title.trim(),
                    description = current.description.trim().ifBlank { null },
                    dueDate = if (current.hasDueDate) current.dueDate.atStartOfDay(zone).toInstant() else null,
                    createdAt = now,
                    updatedAt = now,
                )
                viewModelScope.launch {
                    taskRepository.upsert(task)
                    composing.value = null
                }
            }
            is Composing.NewEvent -> {
                if (current.title.isBlank()) { composing.value = null; return }
                val startAt: Instant
                val endAt: Instant
                if (current.allDay) {
                    // Dia inteiro: do inicio do dia inicial ate o inicio do dia
                    // seguinte ao dia final (fim exclusivo, como o Google espera).
                    val endDay = if (current.endDate.isBefore(current.startDate)) current.startDate else current.endDate
                    startAt = current.startDate.atStartOfDay(zone).toInstant()
                    endAt = endDay.plusDays(1).atStartOfDay(zone).toInstant()
                } else {
                    startAt = current.startDate.atTime(current.startTime).atZone(zone).toInstant()
                    val chosenEnd = current.endDate.atTime(current.endTime).atZone(zone).toInstant()
                    // Fim invalido (anterior ou igual ao inicio) vira bloco de 1h.
                    endAt = if (chosenEnd.isAfter(startAt)) chosenEnd else startAt.plusSeconds(60 * 60)
                }
                val title = current.title.trim()
                val location = current.location.trim().ifBlank { null }
                val frequency = current.frequency
                if (current.editing == null && frequency != null) {
                    // Serie recorrente: materializa uma ocorrencia por data, todas
                    // com o mesmo seriesId, preservando a hora e a duracao da ancora.
                    val rule = RecurrenceRule(frequency, current.recurrenceWeekdays, current.recurrenceUntil)
                    val dates = RecurrenceExpander.expand(current.startDate, rule)
                    val seriesId = UUID.randomUUID().toString()
                    val durationSeconds = endAt.epochSecond - startAt.epochSecond
                    val events = dates.map { date ->
                        val occStart: Instant
                        val occEnd: Instant
                        if (current.allDay) {
                            occStart = date.atStartOfDay(zone).toInstant()
                            occEnd = date.plusDays(1).atStartOfDay(zone).toInstant()
                        } else {
                            occStart = date.atTime(current.startTime).atZone(zone).toInstant()
                            occEnd = occStart.plusSeconds(durationSeconds)
                        }
                        CalendarEvent(
                            title = title,
                            startAt = occStart,
                            endAt = occEnd,
                            timeZone = zone.id,
                            isAllDay = current.allDay,
                            location = location,
                            seriesId = seriesId,
                        )
                    }
                    viewModelScope.launch {
                        eventRepository.createSeries(events)
                        composing.value = null
                    }
                } else {
                    // Edicao: copia por cima do original para preservar os campos de
                    // sync (id, source, externalId, etag). Criacao avulsa: evento novo.
                    val base = current.editing ?: CalendarEvent(title = "", startAt = startAt, endAt = endAt)
                    val event = base.copy(
                        title = title,
                        startAt = startAt,
                        endAt = endAt,
                        timeZone = zone.id,
                        isAllDay = current.allDay,
                        location = location,
                        updatedAt = now,
                    )
                    viewModelScope.launch {
                        eventRepository.upsert(event)
                        composing.value = null
                    }
                }
            }
        }
    }

    fun toggleTask(task: Task) {
        viewModelScope.launch { taskRepository.setCompleted(task.id, !task.isCompleted) }
    }

    fun deleteTask(task: Task) {
        viewModelScope.launch { taskRepository.delete(task.id) }
    }

    fun deleteEvent(event: CalendarEvent) {
        viewModelScope.launch { eventRepository.delete(event.id) }
    }

    fun deleteEventSeries(seriesId: String) {
        viewModelScope.launch { eventRepository.deleteSeries(seriesId) }
    }

    class Factory(
        private val taskRepository: TaskRepository,
        private val eventRepository: EventRepository,
        private val calendarRepository: CalendarRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AgendaViewModel(taskRepository, eventRepository, calendarRepository) as T
    }

    private companion object {
        const val AGENDA_WINDOW_DAYS = 30L
    }
}
