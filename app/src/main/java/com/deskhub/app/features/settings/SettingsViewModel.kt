package com.deskhub.app.features.settings

import android.app.PendingIntent
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.core.datastore.PreferencesRepository
import com.deskhub.app.core.datastore.ThemeMode
import com.deskhub.app.core.datastore.UserPreferences
import com.deskhub.app.core.design.ColorPalette
import com.deskhub.app.core.design.ThemePhase
import com.deskhub.app.core.sync.SyncScheduler
import com.deskhub.app.data.calendar.auth.AuthorizationStep
import com.deskhub.app.data.calendar.auth.CalendarAuthClient
import com.deskhub.app.data.calendar.sync.CalendarConflictResolver
import com.deskhub.app.domain.calendar.CalendarConnection
import com.deskhub.app.domain.model.Calendar
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.repository.CalendarRepository
import com.deskhub.app.domain.repository.EventRepository
import com.deskhub.app.domain.weather.WeatherLocation
import com.deskhub.app.domain.weather.WeatherRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Estado da secao de localizacao do clima em Settings.
 *
 * [failed] separa "a busca nao conseguiu rodar" de "a busca nao achou nada":
 * antes os dois caiam em `results` vazio, e quem estivesse sem rede via a lista
 * simplesmente nao aparecer, sem nenhuma explicacao.
 */
data class WeatherLocationUiState(
    val query: String = "",
    val results: List<WeatherLocation> = emptyList(),
    val selected: WeatherLocation? = null,
    val searching: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Estado da secao de conta Google (Calendar) em Settings.
 *
 * [consentRequest] e um evento one-shot: quando a autorizacao precisa do
 * consentimento do usuario, a UI lanca este PendingIntent e depois chama
 * [SettingsViewModel.onConsentResult]. [error] traz uma mensagem curta quando a
 * conexao falha.
 */
data class CalendarUiState(
    val connection: CalendarConnection = CalendarConnection.Disconnected,
    val pendingCount: Int = 0,
    val conflicts: List<CalendarEvent> = emptyList(),
    val connecting: Boolean = false,
    val consentRequest: PendingIntent? = null,
    val error: String? = null,
) {
    val conflictCount: Int get() = conflicts.size
}

class SettingsViewModel(
    private val repository: PreferencesRepository,
    private val weatherRepository: WeatherRepository,
    private val calendarAuthClient: CalendarAuthClient,
    private val eventRepository: EventRepository,
    private val syncScheduler: SyncScheduler,
    private val conflictResolver: CalendarConflictResolver,
    private val calendarRepository: CalendarRepository,
) : ViewModel() {
    /** Calendarios da conta e quais estao selecionados para sincronizar. */
    val calendars: StateFlow<List<Calendar>> = calendarRepository.observeCalendars().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        emptyList(),
    )
    val preferences: StateFlow<UserPreferences> = repository.preferences.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        UserPreferences(),
    )

    private val _weatherLocation = MutableStateFlow(WeatherLocationUiState())
    val weatherLocation: StateFlow<WeatherLocationUiState> = _weatherLocation.asStateFlow()

    private val _calendar = MutableStateFlow(CalendarUiState())
    val calendar: StateFlow<CalendarUiState> = _calendar.asStateFlow()

    init {
        viewModelScope.launch {
            calendarAuthClient.connection.collect { conn ->
                _calendar.update { it.copy(connection = conn) }
                // Conta conectada: atualiza a lista de calendarios da conta.
                if (conn is CalendarConnection.Connected) {
                    launch { calendarRepository.refreshFromGoogle() }
                }
            }
        }
        viewModelScope.launch {
            eventRepository.observePendingCount().collect { count ->
                _calendar.update { it.copy(pendingCount = count) }
            }
        }
        viewModelScope.launch {
            eventRepository.observeConflicts().collect { conflicts ->
                _calendar.update { it.copy(conflicts = conflicts) }
            }
        }
    }

    /** Resolve o conflito mantendo a versao local (sobrescreve o Google no sync). */
    fun keepLocalVersion(eventId: Long) {
        viewModelScope.launch {
            _calendar.update { it.copy(error = null) }
            runCatching { conflictResolver.keepLocal(eventId) }
                .onFailure { _calendar.update { it.copy(error = "Could not resolve. Try again.") } }
        }
    }

    /** Resolve o conflito mantendo a versao do Google (descarta a alteracao local). */
    fun keepGoogleVersion(eventId: Long) {
        viewModelScope.launch {
            _calendar.update { it.copy(error = null) }
            runCatching { conflictResolver.keepRemote(eventId) }
                .onFailure { _calendar.update { it.copy(error = "Could not resolve. Check your connection.") } }
        }
    }

    fun connectCalendar() {
        _calendar.update { it.copy(connecting = true, error = null) }
        viewModelScope.launch {
            when (val step = calendarAuthClient.beginAuthorization()) {
                is AuthorizationStep.Authorized ->
                    _calendar.update { it.copy(connecting = false) }
                is AuthorizationStep.ConsentRequired ->
                    _calendar.update { it.copy(connecting = false, consentRequest = step.pendingIntent) }
                is AuthorizationStep.Failed ->
                    _calendar.update { it.copy(connecting = false, error = "Could not connect. Try again.") }
            }
        }
    }

    /** Consumido pela UI apos lancar o PendingIntent, para nao relancar na recomposicao. */
    fun consentRequestHandled() {
        _calendar.update { it.copy(consentRequest = null) }
    }

    fun onConsentResult(data: Intent?) {
        viewModelScope.launch {
            calendarAuthClient.completeAuthorization(data)
                .onFailure {
                    _calendar.update { it.copy(error = "Could not finish connecting. Try again.") }
                }
        }
    }

    fun disconnectCalendar() {
        viewModelScope.launch {
            calendarAuthClient.disconnect()
            _calendar.update { it.copy(error = null) }
        }
    }

    fun syncNow() = syncScheduler.requestSync()

    /** Marca/desmarca um calendario para sincronizar e dispara uma passada de sync. */
    fun toggleCalendar(calendarId: String, selected: Boolean) {
        viewModelScope.launch {
            calendarRepository.setSelected(calendarId, selected)
            syncScheduler.requestSync()
        }
    }

    // Cancelado a cada tecla para aplicar debounce na busca da API de geocoding.
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            _weatherLocation.update { it.copy(selected = weatherRepository.getSelectedLocation()) }
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { repository.setThemeMode(mode) }
    fun setPalette(palette: ColorPalette) = viewModelScope.launch { repository.setPalette(palette) }
    fun setPhaseStartHour(phase: ThemePhase, hour: Int) =
        viewModelScope.launch { repository.setPhaseStartHour(phase, hour) }
    fun setKeepScreenOn(enabled: Boolean) = viewModelScope.launch { repository.setKeepScreenOn(enabled) }

    fun onLocationQueryChange(query: String) {
        _weatherLocation.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _weatherLocation.update {
                it.copy(results = emptyList(), searching = false, failed = false)
            }
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            _weatherLocation.update { it.copy(searching = true, failed = false) }
            weatherRepository.searchLocations(query.trim()).fold(
                onSuccess = { found ->
                    _weatherLocation.update {
                        it.copy(searching = false, results = found, failed = false)
                    }
                },
                onFailure = { _ ->
                    _weatherLocation.update {
                        it.copy(searching = false, results = emptyList(), failed = true)
                    }
                },
            )
        }
    }

    fun selectLocation(location: WeatherLocation) {
        viewModelScope.launch {
            weatherRepository.setSelectedLocation(location)
            _weatherLocation.update {
                it.copy(selected = location, query = "", results = emptyList(), failed = false)
            }
        }
    }

    class Factory(
        private val repository: PreferencesRepository,
        private val weatherRepository: WeatherRepository,
        private val calendarAuthClient: CalendarAuthClient,
        private val eventRepository: EventRepository,
        private val syncScheduler: SyncScheduler,
        private val conflictResolver: CalendarConflictResolver,
        private val calendarRepository: CalendarRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SettingsViewModel(
                repository,
                weatherRepository,
                calendarAuthClient,
                eventRepository,
                syncScheduler,
                conflictResolver,
                calendarRepository,
            ) as T
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
