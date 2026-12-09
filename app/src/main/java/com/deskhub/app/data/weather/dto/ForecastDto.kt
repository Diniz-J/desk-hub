package com.deskhub.app.data.weather.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Resposta do endpoint /v1/forecast do Open-Meteo. Os blocos sao opcionais
 * porque dependem dos parametros pedidos; listas de previsao vem em arrays
 * paralelos (time[i] casa com temperature[i] etc.).
 *
 * Todos os arrays de valores aceitam `null` em posicoes individuais e podem vir
 * ausentes. O provedor devolve `null` quando a variavel nao existe para aquele
 * passo de tempo, e um unico nulo em um array nao anulavel derrubava a
 * desserializacao inteira - 167 horas boas perdidas por causa de uma. O
 * alinhamento e a ausencia de dado sao resolvidos no mapeamento para o dominio,
 * que descarta as posicoes sem informacao essencial.
 */
@Serializable
data class ForecastDto(
    val latitude: Double,
    val longitude: Double,
    @SerialName("utc_offset_seconds") val utcOffsetSeconds: Int? = null,
    val current: CurrentDto? = null,
    val hourly: HourlyDto? = null,
    val daily: DailyDto? = null,
)

@Serializable
data class CurrentDto(
    val time: String,
    @SerialName("temperature_2m") val temperature: Double,
    @SerialName("relative_humidity_2m") val humidity: Int,
    @SerialName("apparent_temperature") val apparentTemperature: Double,
    @SerialName("is_day") val isDay: Int,
    val precipitation: Double,
    @SerialName("weather_code") val weatherCode: Int,
    @SerialName("wind_speed_10m") val windSpeed: Double,
)

@Serializable
data class HourlyDto(
    val time: List<String> = emptyList(),
    @SerialName("temperature_2m") val temperature: List<Double?> = emptyList(),
    @SerialName("precipitation_probability") val precipitationProbability: List<Int?> = emptyList(),
    @SerialName("weather_code") val weatherCode: List<Int?> = emptyList(),
)

@Serializable
data class DailyDto(
    val time: List<String> = emptyList(),
    @SerialName("weather_code") val weatherCode: List<Int?> = emptyList(),
    @SerialName("temperature_2m_max") val temperatureMax: List<Double?> = emptyList(),
    @SerialName("temperature_2m_min") val temperatureMin: List<Double?> = emptyList(),
    @SerialName("precipitation_probability_max") val precipitationProbabilityMax: List<Int?> = emptyList(),
    @SerialName("uv_index_max") val uvIndexMax: List<Double?> = emptyList(),
    // Carimbos ISO locais (ex.: "2026-12-09T05:12"), alinhados com [time].
    val sunrise: List<String?> = emptyList(),
    val sunset: List<String?> = emptyList(),
)
