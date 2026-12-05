package com.deskhub.app.features.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.core.util.DeskHubClock
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.TaskRepository
import com.deskhub.app.domain.weather.Weather
import com.deskhub.app.domain.weather.WeatherRefresh
import com.deskhub.app.domain.weather.WeatherRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZonedDateTime

data class HomeUiState(
    val now: ZonedDateTime,
    val nextEvent: CalendarEvent? = null,
    val pendingTaskCount: Int = 0,
    val weather: WeatherTileState = WeatherTileState.NoLocation,
    val music: MusicPlaceholder = MusicPlaceholder.Idle,
)

/** Estado do bloco de clima na Home. */
sealed interface WeatherTileState {
    data object Loading : WeatherTileState
    data object NoLocation : WeatherTileState
    data object Unavailable : WeatherTileState
    data class Available(val weather: Weather) : WeatherTileState
}

sealed interface MusicPlaceholder {
    data object Idle : MusicPlaceholder
}

class HomeViewModel(
    eventRepository: EventRepository,
    taskRepository: TaskRepository,
    private val weatherRepository: WeatherRepository,
) : ViewModel() {

    // Renova o clima enquanto a Home esta sendo observada. Por ser um flow
    // frio colhido com WhileSubscribed, para quando ninguem observa (ex.: o
    // dashboard esta em outra pagina), evitando polling agressivo. O cache
    // offline-first do repositorio cobre a ausencia de rede.
    // Sem Loading inicial: o flow e frio e reinicia a cada nova inscricao, e um
    // Loading no inicio fazia o tile voltar a "Loading weather" a cada retorno a
    // Home, mesmo com cache fresco. O Loading da primeira abertura vem do
    // initialValue do stateIn.
    private val weatherFlow: Flow<WeatherTileState> = flow {
        while (true) {
            emit(loadWeather())
            delay(WEATHER_REFRESH_MS)
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        DeskHubClock.tick(),
        eventRepository.observeUpcoming(Instant.now()),
        taskRepository.observePending(),
        weatherFlow,
    ) { now, events, pending, weather ->
        HomeUiState(
            now = now,
            nextEvent = events.firstOrNull(),
            pendingTaskCount = pending.size,
            weather = weather,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(now = DeskHubClock.now(), weather = WeatherTileState.Loading),
    )

    private suspend fun loadWeather(): WeatherTileState {
        val location = weatherRepository.getSelectedLocation() ?: return WeatherTileState.NoLocation
        return weatherRepository.getWeather(location).fold(
            onSuccess = { WeatherTileState.Available(it) },
            onFailure = { WeatherTileState.Unavailable },
        )
    }

    class Factory(
        private val eventRepository: EventRepository,
        private val taskRepository: TaskRepository,
        private val weatherRepository: WeatherRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HomeViewModel(eventRepository, taskRepository, weatherRepository) as T
    }

    private companion object {
        // Intervalo de atualizacao do clima enquanto a Home esta ativa.
        const val WEATHER_REFRESH_MS = WeatherRefresh.INTERVAL_MS
    }
}
