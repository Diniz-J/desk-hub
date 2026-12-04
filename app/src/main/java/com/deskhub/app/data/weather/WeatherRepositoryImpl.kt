package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.CurrentDto
import com.deskhub.app.data.weather.dto.DailyDto
import com.deskhub.app.data.weather.dto.ForecastDto
import com.deskhub.app.data.weather.dto.GeocodingResultDto
import com.deskhub.app.data.weather.dto.HourlyDto
import com.deskhub.app.data.weather.local.SelectedLocationEntity
import com.deskhub.app.data.weather.local.WeatherCacheEntity
import com.deskhub.app.data.weather.local.WeatherDao
import com.deskhub.app.domain.weather.CurrentWeather
import com.deskhub.app.domain.weather.DailyForecast
import com.deskhub.app.domain.weather.HourlyForecast
import com.deskhub.app.domain.weather.Weather
import com.deskhub.app.domain.weather.WeatherLocation
import com.deskhub.app.domain.weather.WeatherMapper
import com.deskhub.app.domain.weather.WeatherRepository
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Implementacao da camada de clima sobre o Open-Meteo, com cache offline-first
 * no Room. A localizacao selecionada e o ultimo forecast ficam persistidos; a
 * leitura serve o cache quando esta fresco (< [REFRESH_INTERVAL_MS]) ou quando
 * a rede falha, e so vai a rede quando o cache esta velho, ausente, de outra
 * localizacao, ou quando [getWeather] e chamado com forceRefresh.
 */
class WeatherRepositoryImpl(
    private val weatherApi: WeatherApi,
    private val geocodingApi: GeocodingApi,
    private val weatherDao: WeatherDao,
    private val json: Json,
) : WeatherRepository {

    override suspend fun getSelectedLocation(): WeatherLocation? =
        weatherDao.getSelectedLocation()?.toDomain()

    override suspend fun setSelectedLocation(location: WeatherLocation) {
        weatherDao.upsertSelectedLocation(location.toSelectedEntity())
    }

    override suspend fun getWeather(location: WeatherLocation, forceRefresh: Boolean): Result<Weather> {
        val cache = weatherDao.getCache()
        val cacheMatches = cache != null &&
            cache.latitude == location.latitude &&
            cache.longitude == location.longitude

        // Cache fresco para a mesma localizacao: serve sem ir a rede.
        if (!forceRefresh && cacheMatches && !isStale(cache!!.observedAtEpochMs)) {
            return runCatchingWeather { cache.toDomain(location, json) }
        }

        // Caso contrario tenta a rede; se falhar, cai para o cache (mesmo velho),
        // sem apaga-lo, quando ele existe para esta localizacao.
        val fromNetwork = runCatchingWeather { fetchAndCache(location) }
        return fromNetwork.recoverCatching { error ->
            if (cacheMatches) cache!!.toDomain(location, json) else throw error
        }
    }

    override suspend fun searchLocations(query: String): Result<List<WeatherLocation>> = runCatchingWeather {
        geocodingApi.search(query).results.orEmpty().map { it.toDomain() }
    }

    private suspend fun fetchAndCache(location: WeatherLocation): Weather {
        val dto = weatherApi.getForecast(location.latitude, location.longitude)
        val observedAtMs = System.currentTimeMillis()
        weatherDao.upsertCache(
            WeatherCacheEntity(
                latitude = location.latitude,
                longitude = location.longitude,
                forecastJson = json.encodeToString(dto),
                observedAtEpochMs = observedAtMs,
            ),
        )
        return dto.toDomain(location, Instant.ofEpochMilli(observedAtMs))
    }

    private fun isStale(observedAtEpochMs: Long): Boolean =
        System.currentTimeMillis() - observedAtEpochMs >= REFRESH_INTERVAL_MS

    companion object {
        /** Intervalo de atualizacao enquanto a tela de clima esta ativa. */
        const val REFRESH_INTERVAL_MS = 30 * 60 * 1000L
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

// Mapeamento cache/DTO -> dominio. Usa getOrNull para tolerar arrays de
// tamanhos diferentes ou valores nulos que a API pode devolver.

private fun WeatherCacheEntity.toDomain(location: WeatherLocation, json: Json): Weather =
    json.decodeFromString<ForecastDto>(forecastJson)
        .toDomain(location, Instant.ofEpochMilli(observedAtEpochMs))

private fun ForecastDto.toDomain(location: WeatherLocation, observedAt: Instant): Weather = Weather(
    location = location,
    current = requireNotNull(current) { "Open-Meteo retornou sem bloco current" }.toDomain(),
    hourly = hourly?.toDomain().orEmpty(),
    daily = daily?.toDomain().orEmpty(),
    observedAt = observedAt,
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

private fun SelectedLocationEntity.toDomain(): WeatherLocation = WeatherLocation(
    name = name,
    admin1 = admin1,
    country = country,
    latitude = latitude,
    longitude = longitude,
)

private fun WeatherLocation.toSelectedEntity(): SelectedLocationEntity = SelectedLocationEntity(
    name = name,
    admin1 = admin1,
    country = country,
    latitude = latitude,
    longitude = longitude,
)
