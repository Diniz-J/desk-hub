package com.deskhub.app.data.weather

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regressao dos defeitos QA-01 a QA-04 encontrados na bateria de QA do modulo
 * de clima. Cada teste descreve o defeito original e trava o comportamento
 * corrigido, para que a volta do bug apareca como falha.
 */
class WeatherCacheDefectTest {

    private val refresh = WeatherRepositoryImpl.REFRESH_INTERVAL_MS

    /**
     * QA-01 — Cache fresco ilegivel virava falha definitiva, sem tentar a rede.
     *
     * O caminho rapido devolvia o resultado do mapeamento do cache fresco direto,
     * sem recuperacao. Um JSON que nao mapeia (bloco `current` ausente, schema
     * antigo depois de um update do app, linha truncada) deixava o usuario com
     * "Weather unavailable" mesmo com rede perfeita, e assim ficava ate o cache
     * envelhecer — 30 minutos.
     *
     * Corrigido: cache ilegivel e tratado como cache ausente e cai para a rede.
     */
    @Test
    fun `QA-01 cache fresco ilegivel cai para a rede`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))
        val dao = InMemoryWeatherDao(
            // JSON valido para o parser, mas sem o bloco `current` obrigatorio.
            cache = qaRawCache("""{"latitude":1.0,"longitude":2.0}""", ageMs = 0),
        )

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertEquals(20.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals(1, api.callCount)
    }

    @Test
    fun `QA-01b cache fresco com JSON corrompido cai para a rede`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))
        val dao = InMemoryWeatherDao(cache = qaRawCache("""{"latitude":1.0,"longi""", ageMs = 0))

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertEquals(20.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals(1, api.callCount)
    }

    @Test
    fun `QA-01c cache ilegivel e rede falhando devolve failure e nao trava a tela`() = runBlocking {
        val api = RecordingWeatherApi.offline()
        val dao = InMemoryWeatherDao(cache = qaRawCache("""{"latitude":1.0,"longi""", ageMs = 0))

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertTrue(result.isFailure)
        assertEquals("a rede precisa ter sido tentada", 1, api.callCount)
    }

    /**
     * QA-02 — Resposta malformada da API envenenava o cache por 30 minutos.
     *
     * `fetchAndCache` gravava o cache ANTES de validar o DTO. Uma resposta 200
     * sem o bloco `current` era persistida com timestamp novo e so entao o
     * mapeamento estourava. Na chamada seguinte o cache parecia fresco, caia no
     * caminho de QA-01 e falhava — sem tentar a rede, que a essa altura ja podia
     * estar devolvendo dados perfeitos.
     *
     * Corrigido: o cache so e gravado depois do mapeamento dar certo.
     */
    @Test
    fun `QA-02 resposta sem bloco current nao e gravada no cache`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0).copy(current = null))
        val dao = InMemoryWeatherDao(cache = null)

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertTrue(result.isFailure)
        assertEquals(1, api.callCount)
        assertNull("resposta invalida nao pode virar cache", dao.cache)
        assertEquals(0, dao.cacheWrites)
    }

    @Test
    fun `QA-02b resposta malformada nao bloqueia a chamada seguinte`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0).copy(current = null))
        val dao = InMemoryWeatherDao(cache = null)
        val repo = repositoryWith(api, dao = dao)

        assertTrue(repo.getWeather(QA_LOCATION).isFailure)

        // A rede volta a devolver uma resposta perfeita.
        api.response = qaForecast(20.0)
        val second = repo.getWeather(QA_LOCATION)

        assertEquals(20.0, second.getOrThrow().current.temperature, 0.0)
        assertEquals("a rede precisa ser consultada de novo", 2, api.callCount)
        assertNotNull(dao.cache)
    }

    @Test
    fun `QA-02c resposta malformada nao destroi o cache valido que ja existia`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0).copy(current = null))
        val dao = InMemoryWeatherDao(cache = qaCache(temperature = 15.0, ageMs = refresh + 1))

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertEquals("o cache velho mas valido segue atendendo", 15.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals(0, dao.cacheWrites)
    }

    /**
     * QA-03 — Relogio que anda para tras congelava o cache indefinidamente.
     *
     * `isStale` fazia `System.currentTimeMillis() - observedAt >= INTERVAL_MS`
     * sem piso. Se o relogio do tablet recuasse (correcao de NTP, troca manual de
     * fuso ou data), a subtracao ficava negativa, o cache era eternamente
     * "fresco" e o app nunca mais buscava clima novo — ate o relogio alcancar o
     * timestamp gravado.
     *
     * Corrigido: idade negativa conta como cache velho.
     */
    @Test
    fun `QA-03 observedAt no futuro e tratado como cache velho`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))
        val oneYearAhead = System.currentTimeMillis() + 365L * 24 * 60 * 60 * 1000
        val dao = InMemoryWeatherDao(
            cache = qaRawCache(
                forecastJson = qaJson.encodeToString(qaForecast(15.0)),
                ageMs = 0,
                observedAtEpochMs = oneYearAhead,
            ),
        )

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertEquals(20.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals(1, api.callCount)
    }

    @Test
    fun `QA-03b observedAt no futuro sem rede ainda serve o cache`() = runBlocking {
        val api = RecordingWeatherApi.offline()
        val oneYearAhead = System.currentTimeMillis() + 365L * 24 * 60 * 60 * 1000
        val dao = InMemoryWeatherDao(
            cache = qaRawCache(
                forecastJson = qaJson.encodeToString(qaForecast(15.0)),
                ageMs = 0,
                observedAtEpochMs = oneYearAhead,
            ),
        )

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertEquals("melhor um dado velho que tela vazia", 15.0, result.getOrThrow().current.temperature, 0.0)
    }

    /**
     * QA-04 — Busca em branco chegava a rede.
     *
     * `searchLocations` nao validava a query: so o SettingsViewModel protegia, e
     * a regra de negocio vivia na UI. Qualquer outro chamador gastava uma
     * requisicao e recebia 400 do Open-Meteo.
     *
     * Corrigido: query vazia ou so com espacos devolve lista vazia sem rede, e o
     * termo vai sempre com trim.
     */
    @Test
    fun `QA-04 query em branco nao chega a API de geocoding`() = runBlocking {
        val geocoding = RecordingGeocodingApi(results = null)
        val repo = repositoryWith(
            RecordingWeatherApi(qaForecast(20.0)),
            geocoding = geocoding,
            dao = InMemoryWeatherDao(),
        )

        val result = repo.searchLocations("   ")

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().isEmpty())
        assertEquals(0, geocoding.callCount)
        assertNull(geocoding.lastName)
    }

    @Test
    fun `QA-04b query vazia nao chega a API de geocoding`() = runBlocking {
        val geocoding = RecordingGeocodingApi(results = null)
        val repo = repositoryWith(
            RecordingWeatherApi(qaForecast(20.0)),
            geocoding = geocoding,
            dao = InMemoryWeatherDao(),
        )

        repo.searchLocations("")

        assertEquals(0, geocoding.callCount)
    }

    @Test
    fun `QA-04c o termo buscado vai sempre com trim`() = runBlocking {
        val geocoding = RecordingGeocodingApi(results = emptyList())
        val repo = repositoryWith(
            RecordingWeatherApi(qaForecast(20.0)),
            geocoding = geocoding,
            dao = InMemoryWeatherDao(),
        )

        repo.searchLocations("  sao paulo  ")

        assertEquals(1, geocoding.callCount)
        assertEquals("sao paulo", geocoding.lastName)
    }
}
