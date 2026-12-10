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
import com.deskhub.app.data.llm.AssistantConfigStore
import com.deskhub.app.data.llm.WebSearchConfigStore
import com.deskhub.app.features.voice.llm.AssistantConfig
import com.deskhub.app.features.voice.llm.LlmClient
import com.deskhub.app.features.voice.llm.LlmMessage
import com.deskhub.app.features.voice.llm.LlmPreset
import com.deskhub.app.features.voice.llm.LlmRequest
import com.deskhub.app.features.voice.llm.LlmRole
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

/**
 * Estado da secao BYOK do assistente avancado (LLM). [saved] indica que ha config
 * gravada; [testResult] traz a mensagem do ultimo "Test connection". A chave fica
 * em [apiKey] so em memoria da tela — a persistencia e cifrada no store.
 */
data class AssistantUiState(
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val saved: Boolean = false,
    val testing: Boolean = false,
    val testResult: String? = null,
    // Chave BYOK da busca na web (Tavily), store proprio. [webSearchSaved] indica
    // que ha chave gravada. A chave fica so em memoria da tela; a persistencia e cifrada.
    val webSearchKey: String = "",
    val webSearchSaved: Boolean = false,
)

class SettingsViewModel(
    private val repository: PreferencesRepository,
    private val weatherRepository: WeatherRepository,
    private val calendarAuthClient: CalendarAuthClient,
    private val eventRepository: EventRepository,
    private val syncScheduler: SyncScheduler,
    private val conflictResolver: CalendarConflictResolver,
    private val calendarRepository: CalendarRepository,
    private val assistantConfigStore: AssistantConfigStore,
    private val webSearchConfigStore: WebSearchConfigStore,
    private val llmClient: LlmClient,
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

    private val _assistant = MutableStateFlow(AssistantUiState())
    val assistant: StateFlow<AssistantUiState> = _assistant.asStateFlow()

    init {
        // Carrega a config BYOK salva (se houver) para pre-preencher a tela.
        assistantConfigStore.load()?.let { config ->
            _assistant.update {
                it.copy(
                    baseUrl = config.baseUrl,
                    apiKey = config.apiKey,
                    model = config.model,
                    saved = true,
                )
            }
        }
        webSearchConfigStore.load()?.let { key ->
            _assistant.update { it.copy(webSearchKey = key, webSearchSaved = true) }
        }
    }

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

    // --- Assistente avancado (BYOK) ---

    fun onAssistantBaseUrlChange(value: String) =
        _assistant.update { it.copy(baseUrl = value, testResult = null) }

    fun onAssistantApiKeyChange(value: String) =
        _assistant.update { it.copy(apiKey = value, testResult = null) }

    fun onAssistantModelChange(value: String) =
        _assistant.update { it.copy(model = value, testResult = null) }

    /** Preenche base URL e a dica de modelo do preset; nao mexe na chave. */
    fun applyAssistantPreset(preset: LlmPreset) = _assistant.update {
        it.copy(
            baseUrl = preset.baseUrl,
            model = preset.modelHint,
            testResult = null,
        )
    }

    fun saveAssistant() {
        val config = currentAssistantConfig()
        if (!config.isUsable) {
            _assistant.update { it.copy(testResult = "Fill in base URL, API key and model.") }
            return
        }
        assistantConfigStore.save(config)
        _assistant.update { it.copy(saved = true, testResult = "Configuration saved.") }
    }

    fun clearAssistant() {
        assistantConfigStore.clear()
        _assistant.value = AssistantUiState()
    }

    /** Envia um "ping" com a config atual (ainda que nao salva) e reporta o resultado. */
    fun testAssistant() {
        val config = currentAssistantConfig()
        if (!config.isUsable) {
            _assistant.update { it.copy(testResult = "Fill in base URL, API key and model.") }
            return
        }
        _assistant.update { it.copy(testing = true, testResult = null) }
        viewModelScope.launch {
            val result = llmClient.chat(
                LlmRequest(config, listOf(LlmMessage(LlmRole.USER, "ping"))),
            )
            _assistant.update {
                it.copy(
                    testing = false,
                    testResult = result.fold(
                        onSuccess = { response ->
                            val reply = response.content?.trim()?.take(80)
                            if (reply.isNullOrEmpty()) "Connected (no text in reply)." else "Connected: $reply"
                        },
                        onFailure = { e -> "Failed: ${e.message?.take(160) ?: "unknown error"}" },
                    ),
                )
            }
        }
    }

    private fun currentAssistantConfig(): AssistantConfig {
        val s = _assistant.value
        return AssistantConfig(s.baseUrl.trim(), s.apiKey.trim(), s.model.trim())
    }

    // --- Busca na web (BYOK, store proprio) ---

    fun onWebSearchKeyChange(value: String) =
        _assistant.update { it.copy(webSearchKey = value) }

    fun saveWebSearch() {
        val key = _assistant.value.webSearchKey.trim()
        if (key.isEmpty()) {
            _assistant.update { it.copy(testResult = "Fill in the web search key.") }
            return
        }
        webSearchConfigStore.save(key)
        _assistant.update { it.copy(webSearchSaved = true, testResult = "Web search key saved.") }
    }

    fun clearWebSearch() {
        webSearchConfigStore.clear()
        _assistant.update { it.copy(webSearchKey = "", webSearchSaved = false) }
    }

    class Factory(
        private val repository: PreferencesRepository,
        private val weatherRepository: WeatherRepository,
        private val calendarAuthClient: CalendarAuthClient,
        private val eventRepository: EventRepository,
        private val syncScheduler: SyncScheduler,
        private val conflictResolver: CalendarConflictResolver,
        private val calendarRepository: CalendarRepository,
        private val assistantConfigStore: AssistantConfigStore,
        private val webSearchConfigStore: WebSearchConfigStore,
        private val llmClient: LlmClient,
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
                assistantConfigStore,
                webSearchConfigStore,
                llmClient,
            ) as T
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
