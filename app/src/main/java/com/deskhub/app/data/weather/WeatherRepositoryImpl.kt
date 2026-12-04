package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.CurrentDto
import com.deskhub.app.data.weather.dto.DailyDto
import com.deskhub.app.data.weather.dto.ForecastDto
import com.deskhub.app.data.weather.dto.GeocodingResultDto
import com.deskhub.app.data.weather.dto.HourlyDto
import com.deskhub.app.domain.weather.CurrentWeather
import com.deskhub.app.domain.weather.DailyForecast
import com.deskhub.app.domain.weather.HourlyForecast
import com.deskhub.app.domain.weather.Weather
import com.deskhub.app.domain.weather.WeatherLocation
import com.deskhub.app.domain.weather.WeatherMapper
import com.deskhub.app.domain.weather.WeatherRepository
import kotlin.coroutines.cancellation.CancellationException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Implementacao da camada de clima sobre o Open-Meteo. Nesta fase busca os
 * dados pela rede; o cache offline entra na fase de persistencia. Erros de
 * rede/parsing viram Result.failure para o chamador decidir o fallback.
 */
class WeatherRepositoryImpl(
    private val weatherApi: WeatherApi,
    private val geocodingApi: GeocodingApi,
) : WeatherRepository {

    override suspend fun getWeather(location: WeatherLocation): Result<Weather> = runCatchingWeather {
        weatherApi.getForecast(location.latitude, location.longitude).toDomain(location)
    }

    override suspend fun searchLocations(query: String): Result<List<WeatherLocation>> = runCatchingWeather {
        geocodingApi.search(query).results.orEmpty().map { it.toDomain() }
    }
}

// Como runCatching, mas re-lanca CancellationException para nao quebrar o
// cancelamento estruturado de corrotinas: o cancelamento do escopo do chamador
// nao pode virar Result.failure (seria tratado como erro de rede).
private inline fun <T> runCatchingWeather(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

// Mapeamento DTO -> dominio. Usa getOrNull para tolerar arrays de tamanhos
// diferentes ou valores nulos que a API pode devolver em algumas horas/dias.

private fun ForecastDto.toDomain(location: WeatherLocation): Weather = Weather(
    location = location,
    current = requireNotNull(current) { "Open-Meteo retornou sem bloco current" }.toDomain(),
    hourly = hourly?.toDomain().orEmpty(),
    daily = daily?.toDomain().orEmpty(),
    observedAt = Instant.now(),
)

private fun CurrentDto.toDomain(): CurrentWeather = CurrentWeather(
    temperature = temperature,
    apparentTemperature = apparentTemperature,
    humidity = humidity,
    precipitation = precipitation,
    windSpeed = windSpeed,
    isDay = isDay == 1,
    condition = WeatherMapper.conditionFor(weatherCode),
)

private fun HourlyDto.toDomain(): List<HourlyForecast> =
    time.indices.map { i ->
        HourlyForecast(
            time = LocalDateTime.parse(time[i]),
            temperature = temperature.getOrNull(i) ?: 0.0,
            precipitationProbability = precipitationProbability.getOrNull(i) ?: 0,
            condition = WeatherMapper.conditionFor(weatherCode.getOrNull(i) ?: -1),
        )
    }

private fun DailyDto.toDomain(): List<DailyForecast> =
    time.indices.map { i ->
        DailyForecast(
            date = LocalDate.parse(time[i]),
            temperatureMax = temperatureMax.getOrNull(i) ?: 0.0,
            temperatureMin = temperatureMin.getOrNull(i) ?: 0.0,
            precipitationProbabilityMax = precipitationProbabilityMax.getOrNull(i) ?: 0,
            uvIndexMax = uvIndexMax.getOrNull(i) ?: 0.0,
            condition = WeatherMapper.conditionFor(weatherCode.getOrNull(i) ?: -1),
        )
    }

private fun GeocodingResultDto.toDomain(): WeatherLocation = WeatherLocation(
    name = name,
    admin1 = admin1,
    country = country,
    latitude = latitude,
    longitude = longitude,
)
