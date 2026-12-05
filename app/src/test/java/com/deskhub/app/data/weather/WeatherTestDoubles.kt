package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.CurrentDto
import com.deskhub.app.data.weather.dto.ForecastDto
import com.deskhub.app.data.weather.dto.GeocodingResponseDto
import com.deskhub.app.data.weather.dto.GeocodingResultDto
import com.deskhub.app.data.weather.local.SelectedLocationEntity
import com.deskhub.app.data.weather.local.WeatherCacheEntity
import com.deskhub.app.data.weather.local.WeatherDao
import com.deskhub.app.domain.weather.WeatherLocation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * Dublês compartilhados pela bateria de QA do módulo de clima. Diferente dos
 * fakes privados de [WeatherRepositoryImplTest], estes registram chamadas para
 * permitir asserções sobre *quando* a rede é (ou não é) acionada.
 */

internal val qaJson = Json { ignoreUnknownKeys = true }

internal val QA_LOCATION = WeatherLocation("Testville", "TS", "Testland", 1.0, 2.0)
internal val QA_OTHER_LOCATION = WeatherLocation("Elsewhere", null, null, 50.0, 60.0)

/** Previsão mínima válida, com [temperature] no bloco current. */
internal fun qaForecast(
    temperature: Double,
    location: WeatherLocation = QA_LOCATION,
    weatherCode: Int = 0,
): ForecastDto = ForecastDto(
    latitude = location.latitude,
    longitude = location.longitude,
    current = CurrentDto(
        time = "2026-12-04T15:00",
        temperature = temperature,
        humidity = 50,
        apparentTemperature = temperature,
        isDay = 1,
        precipitation = 0.0,
        weatherCode = weatherCode,
        windSpeed = 5.0,
    ),
    hourly = null,
    daily = null,
)

/** Linha de cache para [location] com a idade pedida (ms atrás de agora). */
internal fun qaCache(
    temperature: Double,
    ageMs: Long,
    location: WeatherLocation = QA_LOCATION,
): WeatherCacheEntity = WeatherCacheEntity(
    latitude = location.latitude,
    longitude = location.longitude,
    forecastJson = qaJson.encodeToString(qaForecast(temperature, location)),
    observedAtEpochMs = System.currentTimeMillis() - ageMs,
)

/** Linha de cache com um corpo JSON arbitrário (válido ou não). */
internal fun qaRawCache(
    forecastJson: String,
    ageMs: Long,
    location: WeatherLocation = QA_LOCATION,
    observedAtEpochMs: Long = System.currentTimeMillis() - ageMs,
): WeatherCacheEntity = WeatherCacheEntity(
    latitude = location.latitude,
    longitude = location.longitude,
    forecastJson = forecastJson,
    observedAtEpochMs = observedAtEpochMs,
)

internal class RecordingWeatherApi(
    var response: ForecastDto? = null,
    var failure: Throwable? = null,
) : WeatherApi {
    var callCount = 0
        private set
    var lastLatitude: Double? = null
        private set
    var lastLongitude: Double? = null
        private set

    override suspend fun getForecast(
        latitude: Double,
        longitude: Double,
        current: String,
        hourly: String,
        daily: String,
        timezone: String,
        forecastDays: Int,
    ): ForecastDto {
        callCount++
        lastLatitude = latitude
        lastLongitude = longitude
        failure?.let { throw it }
        return requireNotNull(response) { "RecordingWeatherApi sem response configurada" }
    }

    companion object {
        fun offline(response: ForecastDto? = null) =
            RecordingWeatherApi(response, IOException("rede indisponivel"))
    }
}

internal class RecordingGeocodingApi(
    var results: List<GeocodingResultDto>? = null,
    var failure: Throwable? = null,
) : GeocodingApi {
    var callCount = 0
        private set
    var lastName: String? = null
        private set

    override suspend fun search(
        name: String,
        count: Int,
        language: String,
        format: String,
    ): GeocodingResponseDto {
        callCount++
        lastName = name
        failure?.let { throw it }
        return GeocodingResponseDto(results = results)
    }
}

internal class InMemoryWeatherDao(
    var selected: SelectedLocationEntity? = null,
    var cache: WeatherCacheEntity? = null,
) : WeatherDao {
    var cacheWrites = 0
        private set

    /** Thread em que o repositorio tocou o banco, para checar o dispatcher. */
    var lastThreadName: String? = null
        private set

    override suspend fun getSelectedLocation(): SelectedLocationEntity? = selected
    override suspend fun upsertSelectedLocation(entity: SelectedLocationEntity) { selected = entity }
    override suspend fun getCache(): WeatherCacheEntity? {
        lastThreadName = Thread.currentThread().name
        return cache
    }
    override suspend fun upsertCache(entity: WeatherCacheEntity) {
        cache = entity
        cacheWrites++
    }
}

internal fun repositoryWith(
    api: WeatherApi,
    geocoding: GeocodingApi = RecordingGeocodingApi(),
    dao: WeatherDao,
    dispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
    currentTimeMillis: () -> Long = System::currentTimeMillis,
): WeatherRepositoryImpl =
    WeatherRepositoryImpl(api, geocoding, dao, qaJson, dispatcher, currentTimeMillis)

/**
 * Relogio parado, para exercitar a fronteira de expiracao do cache sem corrida
 * com o tempo de execucao do proprio teste.
 */
internal class FixedClock(var nowMs: Long = 1_800_000_000_000L) : () -> Long {
    override fun invoke(): Long = nowMs
}
