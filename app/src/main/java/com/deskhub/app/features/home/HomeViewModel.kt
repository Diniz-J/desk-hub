package com.deskhub.app.features.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.core.util.DeskHubClock
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.Task
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.repository.TaskRepository
import com.deskhub.app.domain.spotify.SpotifyRepository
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
    val nextTask: Task? = null,
    val pendingTaskCount: Int = 0,
    val weather: WeatherTileState = WeatherTileState.NoLocation,
    val music: MusicTileState = MusicTileState.Disconnected,
)

/** Estado do bloco de clima na Home. */
sealed interface WeatherTileState {
    data object Loading : WeatherTileState
    data object NoLocation : WeatherTileState
    data object Unavailable : WeatherTileState
    data class Available(val weather: Weather) : WeatherTileState
}

/**
 * Estado discreto da musica na Home. Reflete o Spotify sem capa, controles ou
 * progresso - apenas faixa, artista e estado, como pede o padrao da tela.
 */
sealed interface MusicTileState {
    data object Disconnected : MusicTileState
    data object Idle : MusicTileState
    data class Playing(val title: String, val artists: String, val isPlaying: Boolean) : MusicTileState
}

class HomeViewModel(
    eventRepository: EventRepository,
    taskRepository: TaskRepository,
    private val weatherRepository: WeatherRepository,
    private val spotifyRepository: SpotifyRepository,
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

    // Musica na Home: consulta leve (5s) para refletir troca de faixa rapido. Para quando
    // ninguem observa (WhileSubscribed). Enquanto desconectado nao vai a rede.
    private val musicFlow: Flow<MusicTileState> = flow {
        while (true) {
            emit(loadMusic())
            delay(MUSIC_REFRESH_MS)
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        DeskHubClock.tick(),
        eventRepository.observeUpcoming(Instant.now()),
        taskRepository.observePending(),
        weatherFlow,
        musicFlow,
    ) { now, events, pending, weather, music ->
        HomeUiState(
            now = now,
            nextEvent = events.firstOrNull(),
            // observePending ja ordena por dueDate ASC, entao o primeiro e a
            // tarefa mais urgente - a que a Home destaca.
            nextTask = pending.firstOrNull(),
            pendingTaskCount = pending.size,
            weather = weather,
            music = music,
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

    private suspend fun loadMusic(): MusicTileState {
        if (!spotifyRepository.connected.value) return MusicTileState.Disconnected
        return spotifyRepository.getPlaybackState().fold(
            onSuccess = { playback ->
                if (playback == null) {
                    MusicTileState.Idle
                } else {
                    MusicTileState.Playing(
                        title = playback.track.title,
                        artists = playback.track.artists,
                        isPlaying = playback.isPlaying,
                    )
                }
            },
            // Falha do Spotify nunca derruba a Home: cai para o estado silencioso.
            onFailure = { MusicTileState.Idle },
        )
    }

    class Factory(
        private val eventRepository: EventRepository,
        private val taskRepository: TaskRepository,
        private val weatherRepository: WeatherRepository,
        private val spotifyRepository: SpotifyRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HomeViewModel(eventRepository, taskRepository, weatherRepository, spotifyRepository) as T
    }

    private companion object {
        // Intervalo de atualizacao do clima enquanto a Home esta ativa.
        const val WEATHER_REFRESH_MS = WeatherRefresh.INTERVAL_MS
        // Musica atualiza mais vezes por mudar com frequencia.
        const val MUSIC_REFRESH_MS = 5 * 1000L
    }
}
