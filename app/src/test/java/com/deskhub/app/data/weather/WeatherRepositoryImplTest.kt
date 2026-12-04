package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.CurrentDto
import com.deskhub.app.data.weather.dto.ForecastDto
import com.deskhub.app.data.weather.dto.GeocodingResponseDto
import com.deskhub.app.data.weather.local.SelectedLocationEntity
import com.deskhub.app.data.weather.local.WeatherCacheEntity
import com.deskhub.app.data.weather.local.WeatherDao
import com.deskhub.app.domain.weather.WeatherLocation
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class WeatherRepositoryImplTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val location = WeatherLocation("Test City", null, null, 1.0, 2.0)

    @Test
    fun `cache fresco nao vai a rede`() = runBlocking {
        val api = FakeWeatherApi(forecast(20.0))
        val dao = FakeWeatherDao(cache = cacheEntity(temp = 15.0, ageMs = 0))
        val repo = WeatherRepositoryImpl(api, FakeGeocodingApi(), dao, json)

        val result = repo.getWeather(location)

        assertTrue(result.isSuccess)
        assertEquals(15.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals(0, api.callCount)
    }

    @Test
    fun `cache velho busca na rede e atualiza o cache`() = runBlocking {
        val api = FakeWeatherApi(forecast(20.0))
        val dao = FakeWeatherDao(cache = cacheEntity(temp = 15.0, ageMs = STALE_AGE))
        val repo = WeatherRepositoryImpl(api, FakeGeocodingApi(), dao, json)

        val result = repo.getWeather(location)

        assertTrue(result.isSuccess)
        assertEquals(20.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals(1, api.callCount)
        // Cache reescrito com timestamp recente (deixou de estar velho).
        assertTrue(System.currentTimeMillis() - dao.cache!!.observedAtEpochMs < STALE_AGE)
    }

    @Test
    fun `sem cache e rede falha retorna failure`() = runBlocking {
        val api = FakeWeatherApi(forecast(20.0), shouldFail = true)
        val dao = FakeWeatherDao(cache = null)
        val repo = WeatherRepositoryImpl(api, FakeGeocodingApi(), dao, json)

        val result = repo.getWeather(location)

        assertTrue(result.isFailure)
    }

    @Test
    fun `cache velho e rede falha serve o cache antigo sem apagar`() = runBlocking {
        val api = FakeWeatherApi(forecast(20.0), shouldFail = true)
        val dao = FakeWeatherDao(cache = cacheEntity(temp = 15.0, ageMs = STALE_AGE))
        val repo = WeatherRepositoryImpl(api, FakeGeocodingApi(), dao, json)

        val result = repo.getWeather(location)

        assertTrue(result.isSuccess)
        assertEquals(15.0, result.getOrThrow().current.temperature, 0.0)
        assertFalse(dao.cache == null)
    }

    @Test
    fun `setSelectedLocation persiste e getSelectedLocation le de volta`() = runBlocking {
        val dao = FakeWeatherDao()
        val repo = WeatherRepositoryImpl(FakeWeatherApi(forecast(20.0)), FakeGeocodingApi(), dao, json)

        repo.setSelectedLocation(location)

        assertEquals(location, repo.getSelectedLocation())
    }

    private fun forecast(temp: Double) = ForecastDto(
        latitude = location.latitude,
        longitude = location.longitude,
        current = CurrentDto(
            time = "2026-12-04T15:00",
            temperature = temp,
            humidity = 50,
            apparentTemperature = temp,
            isDay = 1,
            precipitation = 0.0,
            weatherCode = 0,
            windSpeed = 5.0,
        ),
        hourly = null,
        daily = null,
    )

    private fun cacheEntity(temp: Double, ageMs: Long) = WeatherCacheEntity(
        latitude = location.latitude,
        longitude = location.longitude,
        forecastJson = json.encodeToString(forecast(temp)),
        observedAtEpochMs = System.currentTimeMillis() - ageMs,
    )

    companion object {
        private val STALE_AGE = WeatherRepositoryImpl.REFRESH_INTERVAL_MS + 60_000L
    }
}

private class FakeWeatherApi(
    private val response: ForecastDto,
    private val shouldFail: Boolean = false,
) : WeatherApi {
    var callCount = 0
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
        if (shouldFail) throw IOException("rede indisponivel")
        return response
    }
}

private class FakeGeocodingApi : GeocodingApi {
    override suspend fun search(
        name: String,
        count: Int,
        language: String,
        format: String,
    ): GeocodingResponseDto = GeocodingResponseDto(results = null)
}

private class FakeWeatherDao(
    var selected: SelectedLocationEntity? = null,
    var cache: WeatherCacheEntity? = null,
) : WeatherDao {
    override suspend fun getSelectedLocation(): SelectedLocationEntity? = selected
    override suspend fun upsertSelectedLocation(entity: SelectedLocationEntity) { selected = entity }
    override suspend fun getCache(): WeatherCacheEntity? = cache
    override suspend fun upsertCache(entity: WeatherCacheEntity) { cache = entity }
}
