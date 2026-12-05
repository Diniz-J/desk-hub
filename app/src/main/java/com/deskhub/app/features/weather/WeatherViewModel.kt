package com.deskhub.app.features.weather

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.domain.weather.Weather
import com.deskhub.app.domain.weather.WeatherRefresh
import com.deskhub.app.domain.weather.WeatherRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

/** Estado da pagina de clima dedicada. */
sealed interface WeatherScreenState {
    data object Loading : WeatherScreenState
    data object NoLocation : WeatherScreenState
    data object Unavailable : WeatherScreenState
    data class Available(val weather: Weather) : WeatherScreenState
}

class WeatherViewModel(
    private val weatherRepository: WeatherRepository,
) : ViewModel() {

    // Mesmo padrao da Home: flow frio com WhileSubscribed, so renova enquanto
    // a pagina esta visivel; o cache offline-first cobre a ausencia de rede.
    //
    // Nao emite Loading aqui: o flow e frio e reinicia a cada nova inscricao,
    // entao um Loading no inicio sobrescrevia o Available que o stateIn tinha
    // retido e a pagina piscava "Loading weather..." a cada volta de aba, mesmo
    // com cache fresco. O Loading inicial, da primeira abertura, vem do
    // initialValue do stateIn.
    private val stream: Flow<WeatherScreenState> = flow {
        while (true) {
            emit(load())
            delay(REFRESH_MS)
        }
    }

    val state: StateFlow<WeatherScreenState> = stream.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        WeatherScreenState.Loading,
    )

    private suspend fun load(): WeatherScreenState {
        val location = weatherRepository.getSelectedLocation() ?: return WeatherScreenState.NoLocation
        return weatherRepository.getWeather(location).fold(
            onSuccess = { WeatherScreenState.Available(it) },
            onFailure = { WeatherScreenState.Unavailable },
        )
    }

    class Factory(private val weatherRepository: WeatherRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            WeatherViewModel(weatherRepository) as T
    }

    private companion object {
        const val REFRESH_MS = WeatherRefresh.INTERVAL_MS
    }
}
