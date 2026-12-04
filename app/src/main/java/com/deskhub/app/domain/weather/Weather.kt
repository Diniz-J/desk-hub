package com.deskhub.app.domain.weather

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Snapshot de clima para uma localizacao: condicao atual e previsoes.
 * [observedAt] guarda quando os dados foram obtidos, para exibir "atualizado
 * ha X" e decidir quando renovar (fase de persistencia/offline).
 */
data class Weather(
    val location: WeatherLocation,
    val current: CurrentWeather,
    val hourly: List<HourlyForecast>,
    val daily: List<DailyForecast>,
    val observedAt: Instant,
)

data class CurrentWeather(
    val temperature: Double,
    val apparentTemperature: Double,
    val humidity: Int,
    val precipitation: Double,
    val windSpeed: Double,
    val isDay: Boolean,
    val condition: WeatherCondition,
)

data class HourlyForecast(
    val time: LocalDateTime,
    val temperature: Double,
    val precipitationProbability: Int,
    val condition: WeatherCondition,
)

data class DailyForecast(
    val date: LocalDate,
    val temperatureMax: Double,
    val temperatureMin: Double,
    val precipitationProbabilityMax: Int,
    val uvIndexMax: Double,
    val condition: WeatherCondition,
)
