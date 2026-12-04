package com.deskhub.app.features.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.core.util.DeskHubClock
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.Task
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.TaskRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZonedDateTime

data class HomeUiState(
    val now: ZonedDateTime,
    val nextEvent: CalendarEvent? = null,
    val pendingTaskCount: Int = 0,
    val weather: WeatherPlaceholder = WeatherPlaceholder.Unavailable,
    val music: MusicPlaceholder = MusicPlaceholder.Idle,
)

/** Clearly identified placeholder — no fabricated data. */
sealed interface WeatherPlaceholder {
    data object Unavailable : WeatherPlaceholder
}

sealed interface MusicPlaceholder {
    data object Idle : MusicPlaceholder
}

class HomeViewModel(
    eventRepository: EventRepository,
    taskRepository: TaskRepository,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        DeskHubClock.tick(),
        eventRepository.observeUpcoming(Instant.now()),
        taskRepository.observePending(),
    ) { now, events, pending ->
        HomeUiState(
            now = now,
            nextEvent = events.firstOrNull(),
            pendingTaskCount = pending.size,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(now = DeskHubClock.now()),
    )

    class Factory(
        private val eventRepository: EventRepository,
        private val taskRepository: TaskRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HomeViewModel(eventRepository, taskRepository) as T
    }
}
