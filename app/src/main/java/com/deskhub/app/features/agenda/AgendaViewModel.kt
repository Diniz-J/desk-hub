package com.deskhub.app.features.agenda

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.Task
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

data class AgendaUiState(
    val tasks: List<Task> = emptyList(),
    val events: List<CalendarEvent> = emptyList(),
    val composing: Composing? = null,
)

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
        // Evento sendo editado (null = criacao). Guardado inteiro para preservar
        // id/source/externalId/etag ao salvar — o resto vira copia por cima dele.
        val editing: CalendarEvent? = null,
    ) : Composing
}

class AgendaViewModel(
    private val taskRepository: TaskRepository,
    private val eventRepository: EventRepository,
) : ViewModel() {

    private val composing = MutableStateFlow<Composing?>(null)

    // A agenda mostra apenas os proximos 7 dias: do inicio de hoje ate o fim do
    // 7o dia. A janela e fixada quando o ViewModel nasce (a tela recria o VM ao
    // reabrir), espelhando o padrao do observeUpcoming anterior.
    private val zone = ZoneId.systemDefault()
    private val windowFrom = LocalDate.now(zone).atStartOfDay(zone).toInstant()
    private val windowTo = LocalDate.now(zone).plusDays(AGENDA_WINDOW_DAYS).atStartOfDay(zone).toInstant()

    val uiState: StateFlow<AgendaUiState> = combine(
        taskRepository.observeAll(),
        eventRepository.observeInRange(windowFrom, windowTo),
        composing,
    ) { tasks, events, c -> AgendaUiState(tasks, events, c) }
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
                // Edicao: copia por cima do original para preservar os campos de
                // sync (id, source, externalId, etag). Criacao: evento local novo.
                val base = current.editing ?: CalendarEvent(title = "", startAt = startAt, endAt = endAt)
                val event = base.copy(
                    title = current.title.trim(),
                    startAt = startAt,
                    endAt = endAt,
                    timeZone = zone.id,
                    isAllDay = current.allDay,
                    location = current.location.trim().ifBlank { null },
                    updatedAt = now,
                )
                viewModelScope.launch {
                    eventRepository.upsert(event)
                    composing.value = null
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

    class Factory(
        private val taskRepository: TaskRepository,
        private val eventRepository: EventRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AgendaViewModel(taskRepository, eventRepository) as T
    }

    private companion object {
        const val AGENDA_WINDOW_DAYS = 7L
    }
}
