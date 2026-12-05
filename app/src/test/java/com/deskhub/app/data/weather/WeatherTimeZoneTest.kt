package com.deskhub.app.data.weather

import com.deskhub.app.domain.weather.localNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.Executors

/**
 * QA-07 — `timezone=auto` faz os carimbos de `hourly`/`daily` vierem no fuso da
 * cidade prevista, sem offset. A tela comparava esses carimbos com
 * `LocalDateTime.now()`, o relogio do *aparelho*: para uma cidade em outro fuso
 * isso descartava horas de previsao validas ou mantinha horas ja vencidas.
 *
 * A correcao traz `utc_offset_seconds` da resposta para o dominio e expoe
 * `Weather.localNow()`, que da o "agora" no fuso da cidade.
 *
 * Tambem cobre a mudanca de dispatcher: o mapeamento do payload nao pode rodar
 * na thread do chamador, que para um viewModelScope e a Main.
 */
class WeatherTimeZoneTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun forecastWithOffset(offsetSeconds: String) = """
        {"latitude":35.68,"longitude":139.76,"utc_offset_seconds":$offsetSeconds,
         "timezone":"Asia/Tokyo",
         "current":{"time":"2026-12-05T02:00","temperature_2m":8.0,
                    "relative_humidity_2m":60,"apparent_temperature":6.0,"is_day":0,
                    "precipitation":0.0,"weather_code":0,"wind_speed_10m":4.0}}
    """.trimIndent()

    // --- utc_offset_seconds chega ao domínio ---------------------------------

    @Test
    fun `utc_offset_seconds da resposta chega ao dominio`() = runBlocking {
        val api = RecordingWeatherApi(json.decodeFromString(forecastWithOffset("32400")))

        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()

        assertEquals(32400, weather.utcOffsetSeconds)
    }

    @Test
    fun `offset negativo chega ao dominio`() = runBlocking {
        val api = RecordingWeatherApi(json.decodeFromString(forecastWithOffset("-10800")))

        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()

        assertEquals(-10800, weather.utcOffsetSeconds)
    }

    @Test
    fun `resposta sem utc_offset_seconds deixa o offset nulo`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))

        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()

        assertNull(weather.utcOffsetSeconds)
    }

    @Test
    fun `o offset sobrevive ao round trip pelo cache`() = runBlocking {
        val dao = InMemoryWeatherDao()
        val api = RecordingWeatherApi(json.decodeFromString(forecastWithOffset("32400")))
        val repo = repositoryWith(api, dao = dao)

        repo.getWeather(QA_LOCATION)
        val fromCache = repo.getWeather(QA_LOCATION).getOrThrow()

        assertEquals(1, api.callCount)
        assertEquals(32400, fromCache.utcOffsetSeconds)
    }

    // --- localNow ------------------------------------------------------------

    @Test
    fun `localNow devolve o instante no fuso da cidade`() = runBlocking {
        val api = RecordingWeatherApi(json.decodeFromString(forecastWithOffset("32400")))
        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()
        // 2026-12-04T17:00Z == 2026-12-05T02:00 em Tóquio (+9).
        val instant = Instant.parse("2026-12-04T17:00:00Z")

        assertEquals(LocalDateTime.of(2026, 12, 5, 2, 0), weather.localNow(instant))
    }

    @Test
    fun `localNow com offset negativo recua o dia`() = runBlocking {
        val api = RecordingWeatherApi(json.decodeFromString(forecastWithOffset("-36000")))
        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()
        val instant = Instant.parse("2026-12-05T05:00:00Z")

        assertEquals(LocalDateTime.of(2026, 12, 4, 19, 0), weather.localNow(instant))
    }

    @Test
    fun `localNow sem offset cai no fuso do aparelho`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))
        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()
        val instant = Instant.parse("2026-12-04T17:00:00Z")

        assertEquals(
            LocalDateTime.ofInstant(instant, ZoneId.systemDefault()),
            weather.localNow(instant),
        )
    }

    @Test
    fun `localNow ignora offset absurdo e cai no fuso do aparelho`() = runBlocking {
        // Fora do +-18h que ZoneOffset aceita: nao pode virar excecao na UI.
        val api = RecordingWeatherApi(json.decodeFromString(forecastWithOffset("999999")))
        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()
        val instant = Instant.parse("2026-12-04T17:00:00Z")

        assertEquals(
            LocalDateTime.ofInstant(instant, ZoneId.systemDefault()),
            weather.localNow(instant),
        )
    }

    @Test
    fun `localNow da cidade difere do relogio do aparelho em fusos distintos`() = runBlocking {
        val api = RecordingWeatherApi(json.decodeFromString(forecastWithOffset("32400")))
        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()
        val instant = Instant.parse("2026-12-04T17:00:00Z")

        val deviceNow = LocalDateTime.ofInstant(instant, ZoneId.of("America/Sao_Paulo"))

        assertNotEquals(
            "era exatamente essa confusao que a faixa de horas fazia",
            deviceNow,
            weather.localNow(instant),
        )
    }

    // --- Dispatcher ----------------------------------------------------------

    @Test
    fun `o repositorio sai da thread do chamador para ler e mapear`() {
        val io = Executors.newSingleThreadExecutor { r -> Thread(r, "weather-io") }
        try {
            val dao = InMemoryWeatherDao(cache = qaCache(temperature = 15.0, ageMs = 0))
            val repo = repositoryWith(
                RecordingWeatherApi(qaForecast(20.0)),
                dao = dao,
                dispatcher = io.asCoroutineDispatcher(),
            )

            val callerThread = runBlocking(Dispatchers.Unconfined) {
                val name = Thread.currentThread().name
                repo.getWeather(QA_LOCATION).getOrThrow()
                name
            }

            // Prefixo, nao igualdade exata: em debug mode o kotlinx.coroutines
            // decora o nome da thread com " @coroutine#N" enquanto a corrotina
            // roda. O que importa e ter saido para o dispatcher weather-io.
            assertTrue(
                "esperava a thread weather-io, veio ${dao.lastThreadName}",
                dao.lastThreadName?.startsWith("weather-io") == true,
            )
            assertNotEquals(
                "serializar ~170 entradas na thread do chamador derruba frames",
                callerThread,
                dao.lastThreadName,
            )
        } finally {
            io.shutdownNow()
        }
    }

    @Test
    fun `searchLocations tambem roda fora da thread do chamador`() {
        val io = Executors.newSingleThreadExecutor { r -> Thread(r, "weather-io") }
        try {
            var searchThread: String? = null
            val geocoding = object : GeocodingApi {
                override suspend fun search(
                    name: String,
                    count: Int,
                    language: String,
                    format: String,
                ) = run {
                    searchThread = Thread.currentThread().name
                    com.deskhub.app.data.weather.dto.GeocodingResponseDto(results = null)
                }
            }
            val repo = repositoryWith(
                RecordingWeatherApi(qaForecast(20.0)),
                geocoding = geocoding,
                dao = InMemoryWeatherDao(),
                dispatcher = io.asCoroutineDispatcher(),
            )

            runBlocking { withContext(Dispatchers.Unconfined) { repo.searchLocations("sao") } }

            assertTrue(
                "esperava a thread weather-io, veio $searchThread",
                searchThread?.startsWith("weather-io") == true,
            )
        } finally {
            io.shutdownNow()
        }
    }

    @Test
    fun `getSelectedLocation tambem roda fora da thread do chamador`() {
        val io = Executors.newSingleThreadExecutor { r -> Thread(r, "weather-io") }
        try {
            var threadName: String? = null
            val dao = object : com.deskhub.app.data.weather.local.WeatherDao {
                override suspend fun getSelectedLocation() = run {
                    threadName = Thread.currentThread().name
                    null
                }
                override suspend fun upsertSelectedLocation(
                    entity: com.deskhub.app.data.weather.local.SelectedLocationEntity,
                ) = Unit
                override suspend fun getCache() = null
                override suspend fun upsertCache(
                    entity: com.deskhub.app.data.weather.local.WeatherCacheEntity,
                ) = Unit
            }
            val repo = repositoryWith(
                RecordingWeatherApi(qaForecast(20.0)),
                dao = dao,
                dispatcher = io.asCoroutineDispatcher(),
            )

            runBlocking { withContext(Dispatchers.Unconfined) { repo.getSelectedLocation() } }

            assertTrue(
                "esperava a thread weather-io, veio $threadName",
                threadName?.startsWith("weather-io") == true,
            )
        } finally {
            io.shutdownNow()
        }
    }
}
