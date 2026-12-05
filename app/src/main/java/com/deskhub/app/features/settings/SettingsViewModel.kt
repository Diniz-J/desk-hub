package com.deskhub.app.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.core.datastore.PreferencesRepository
import com.deskhub.app.core.datastore.ThemeMode
import com.deskhub.app.core.datastore.UserPreferences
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

class SettingsViewModel(
    private val repository: PreferencesRepository,
    private val weatherRepository: WeatherRepository,
) : ViewModel() {
    val preferences: StateFlow<UserPreferences> = repository.preferences.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        UserPreferences(),
    )

    private val _weatherLocation = MutableStateFlow(WeatherLocationUiState())
    val weatherLocation: StateFlow<WeatherLocationUiState> = _weatherLocation.asStateFlow()

    // Cancelado a cada tecla para aplicar debounce na busca da API de geocoding.
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            _weatherLocation.update { it.copy(selected = weatherRepository.getSelectedLocation()) }
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { repository.setThemeMode(mode) }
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
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SettingsViewModel(repository, weatherRepository) as T
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
