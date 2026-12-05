package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.GeocodingResultDto
import com.deskhub.app.domain.weather.WeatherLocation
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Cobre a máquina de estados de cache de [WeatherRepositoryImpl] nos pontos que
 * o teste existente não alcança: a fronteira exata de expiração, o caminho
 * forceRefresh (hoje sem nenhum chamador em produção) e a troca de localização.
 *
 * Tudo aqui descreve o comportamento *correto* e passa na implementação atual —
 * é rede de segurança para regressão, não relatório de defeito. Os defeitos
 * encontrados estão em [WeatherCacheDefectTest].
 */
class WeatherCacheStateMachineTest {

    private val refresh = WeatherRepositoryImpl.REFRESH_INTERVAL_MS

    // --- Fronteira de expiração ---------------------------------------------
    //
    // Exercitada com relógio fixo: com o relógio real, uma margem de 1 ms não
    // sobrevive ao tempo de execução do próprio teste.

    @Test
    fun `cache com 1ms a menos que o intervalo ainda e servido sem rede`() = runBlocking {
        val clock = FixedClock()
        val api = RecordingWeatherApi(qaForecast(20.0))
        val dao = InMemoryWeatherDao(
            cache = qaRawCache(
                forecastJson = qaJson.encodeToString(qaForecast(15.0)),
                ageMs = 0,
                observedAtEpochMs = clock.nowMs - (refresh - 1),
            ),
        )

        val result = repositoryWith(api, dao = dao, currentTimeMillis = clock)
            .getWeather(QA_LOCATION)

        assertEquals(15.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals("cache ainda fresco nao deve ir a rede", 0, api.callCount)
    }

    @Test
    fun `cache com exatamente o intervalo de idade ja e considerado velho`() = runBlocking {
        val clock = FixedClock()
        val api = RecordingWeatherApi(qaForecast(20.0))
        val dao = InMemoryWeatherDao(
            cache = qaRawCache(
                forecastJson = qaJson.encodeToString(qaForecast(15.0)),
                ageMs = 0,
                observedAtEpochMs = clock.nowMs - refresh,
            ),
        )

        val result = repositoryWith(api, dao = dao, currentTimeMillis = clock)
            .getWeather(QA_LOCATION)

        assertEquals(20.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals(1, api.callCount)
    }

    @Test
    fun `cache gravado na rede nasce com o instante da coleta`() = runBlocking {
        val clock = FixedClock()
        val dao = InMemoryWeatherDao()

        val weather = repositoryWith(
            RecordingWeatherApi(qaForecast(20.0)),
            dao = dao,
            currentTimeMillis = clock,
        ).getWeather(QA_LOCATION).getOrThrow()

        assertEquals(clock.nowMs, dao.cache!!.observedAtEpochMs)
        assertEquals(clock.nowMs, weather.observedAt.toEpochMilli())
    }

    // --- forceRefresh --------------------------------------------------------

    @Test
    fun `forceRefresh ignora cache fresco e vai a rede`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))
        val dao = InMemoryWeatherDao(cache = qaCache(temperature = 15.0, ageMs = 0))

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION, forceRefresh = true)

        assertEquals(20.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals(1, api.callCount)
    }

    @Test
    fun `forceRefresh sem rede volta a servir o cache fresco em vez de falhar`() = runBlocking {
        val api = RecordingWeatherApi.offline()
        val dao = InMemoryWeatherDao(cache = qaCache(temperature = 15.0, ageMs = 0))

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION, forceRefresh = true)

        assertTrue(result.isSuccess)
        assertEquals(15.0, result.getOrThrow().current.temperature, 0.0)
    }

    // --- Troca de localização ------------------------------------------------

    @Test
    fun `cache de outra localizacao sem rede falha em vez de mostrar a cidade errada`() = runBlocking {
        val api = RecordingWeatherApi.offline()
        val dao = InMemoryWeatherDao(
            cache = qaCache(temperature = 15.0, ageMs = 0, location = QA_OTHER_LOCATION),
        )

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertTrue("servir o clima de outra cidade seria pior que falhar", result.isFailure)
    }

    @Test
    fun `cache de outra localizacao e substituido pelas coordenadas pedidas`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))
        val dao = InMemoryWeatherDao(
            cache = qaCache(temperature = 15.0, ageMs = 0, location = QA_OTHER_LOCATION),
        )

        repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertEquals(QA_LOCATION.latitude, dao.cache!!.latitude, 0.0)
        assertEquals(QA_LOCATION.longitude, dao.cache!!.longitude, 0.0)
        assertEquals(QA_LOCATION.latitude, api.lastLatitude!!, 0.0)
        assertEquals(QA_LOCATION.longitude, api.lastLongitude!!, 0.0)
    }

    @Test
    fun `o Weather devolvido carrega a localizacao pedida e nao a do cache`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))
        val dao = InMemoryWeatherDao(cache = qaCache(temperature = 15.0, ageMs = 0))

        val weather = repositoryWith(api, dao = dao).getWeather(QA_LOCATION).getOrThrow()

        assertEquals(QA_LOCATION, weather.location)
    }

    @Test
    fun `cache servido preserva o observedAt gravado e nao o instante da leitura`() = runBlocking {
        val ageMs = 5 * 60 * 1000L
        val dao = InMemoryWeatherDao(cache = qaCache(temperature = 15.0, ageMs = ageMs))
        val expected = dao.cache!!.observedAtEpochMs

        val weather = repositoryWith(RecordingWeatherApi(qaForecast(20.0)), dao = dao)
            .getWeather(QA_LOCATION).getOrThrow()

        assertEquals(expected, weather.observedAt.toEpochMilli())
    }

    @Test
    fun `falha de rede com cache velho nao regrava o cache`() = runBlocking {
        val api = RecordingWeatherApi.offline()
        val dao = InMemoryWeatherDao(cache = qaCache(temperature = 15.0, ageMs = refresh + 1))

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertTrue(result.isSuccess)
        assertEquals(0, dao.cacheWrites)
        assertNotNull(dao.cache)
    }

    // --- Localização selecionada --------------------------------------------

    @Test
    fun `getSelectedLocation sem nada persistido devolve null`() = runBlocking {
        val repo = repositoryWith(RecordingWeatherApi(qaForecast(20.0)), dao = InMemoryWeatherDao())

        assertNull(repo.getSelectedLocation())
    }

    @Test
    fun `setSelectedLocation sobrescreve a selecao anterior em vez de acumular`() = runBlocking {
        val dao = InMemoryWeatherDao()
        val repo = repositoryWith(RecordingWeatherApi(qaForecast(20.0)), dao = dao)

        repo.setSelectedLocation(QA_LOCATION)
        repo.setSelectedLocation(QA_OTHER_LOCATION)

        assertEquals(QA_OTHER_LOCATION, repo.getSelectedLocation())
        assertEquals(0, dao.selected!!.id)
    }

    @Test
    fun `campos opcionais nulos sobrevivem ao round trip da selecao`() = runBlocking {
        val sparse = WeatherLocation("Nowhere", null, null, -3.5, -40.25)
        val repo = repositoryWith(RecordingWeatherApi(qaForecast(20.0)), dao = InMemoryWeatherDao())

        repo.setSelectedLocation(sparse)

        assertEquals(sparse, repo.getSelectedLocation())
    }

    // --- Busca de cidades ----------------------------------------------------

    @Test
    fun `searchLocations mapeia os resultados preservando admin1 e country`() = runBlocking {
        val geocoding = RecordingGeocodingApi(
            results = listOf(
                GeocodingResultDto("Sao Paulo", -23.5475, -46.6361, "Brazil", "Sao Paulo"),
                GeocodingResultDto("Santos", -23.9608, -46.3336, null, null),
            ),
        )
        val repo = repositoryWith(
            RecordingWeatherApi(qaForecast(20.0)),
            geocoding = geocoding,
            dao = InMemoryWeatherDao(),
        )

        val results = repo.searchLocations("sao").getOrThrow()

        assertEquals(2, results.size)
        assertEquals(WeatherLocation("Sao Paulo", "Sao Paulo", "Brazil", -23.5475, -46.6361), results[0])
        assertNull(results[1].admin1)
        assertNull(results[1].country)
    }

    @Test
    fun `searchLocations com results ausente devolve lista vazia e nao falha`() = runBlocking {
        val repo = repositoryWith(
            RecordingWeatherApi(qaForecast(20.0)),
            geocoding = RecordingGeocodingApi(results = null),
            dao = InMemoryWeatherDao(),
        )

        val result = repo.searchLocations("zzzzz")

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().isEmpty())
    }

    @Test
    fun `searchLocations converte erro de rede em failure em vez de propagar`() = runBlocking {
        val repo = repositoryWith(
            RecordingWeatherApi(qaForecast(20.0)),
            geocoding = RecordingGeocodingApi(failure = IOException("offline")),
            dao = InMemoryWeatherDao(),
        )

        val result = repo.searchLocations("sao")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IOException)
    }

    // --- Cancelamento estruturado -------------------------------------------

    @Test
    fun `cancelamento nao e engolido como failure de rede`() = runBlocking {
        val api = RecordingWeatherApi(
            qaForecast(20.0),
            failure = kotlin.coroutines.cancellation.CancellationException("escopo cancelado"),
        )
        val repo = repositoryWith(api, dao = InMemoryWeatherDao())

        var propagated = false
        try {
            repo.getWeather(QA_LOCATION)
        } catch (expected: kotlin.coroutines.cancellation.CancellationException) {
            propagated = true
        }

        assertTrue("CancellationException precisa subir, nao virar Result.failure", propagated)
    }
}
