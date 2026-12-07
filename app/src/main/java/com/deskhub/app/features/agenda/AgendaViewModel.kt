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
import java.time.LocalTime
import java.time.ZoneId

data class AgendaUiState(
    val tasks: List<Task> = emptyList(),
    val events: List<CalendarEvent> = emptyList(),
    val composing: Composing? = null,
)

sealed interface Composing {
    data class NewTask(val title: String = "", val description: String = "") : Composing
    data class NewEvent(val title: String = "", val location: String = "") : Composing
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
    fun startNewEvent() { composing.value = Composing.NewEvent() }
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
                val start = LocalDate.now()
                    .atTime(LocalTime.now().withSecond(0).withNano(0))
                    .plusHours(1)
                    .atZone(ZoneId.systemDefault()).toInstant()
                val event = CalendarEvent(
                    title = current.title.trim(),
                    startAt = start,
                    endAt = start.plusSeconds(60 * 60),
                    timeZone = ZoneId.systemDefault().id,
                    location = current.location.trim().ifBlank { null },
                    source = CalendarEvent.SOURCE_LOCAL,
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
