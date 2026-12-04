package com.deskhub.app.data.weather

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reproduções dos defeitos encontrados na bateria de QA do módulo de clima.
 *
 * ATENÇÃO: estes testes fixam o comportamento ATUAL (defeituoso), para que a
 * suíte continue verde e o defeito fique documentado e reproduzível. Cada teste
 * diz, no cabeçalho, qual é o comportamento esperado. Ao corrigir o defeito,
 * este teste vai falhar — isso é intencional: inverta a asserção junto com a
 * correção.
 */
class WeatherCacheDefectTest {

    private val refresh = WeatherRepositoryImpl.REFRESH_INTERVAL_MS

    /**
     * QA-01 — Cache fresco ilegível vira falha definitiva, sem tentar a rede.
     *
     * WeatherRepositoryImpl.kt:54-56 devolve o resultado do mapeamento do cache
     * fresco direto, sem recuperação. Se o JSON gravado não mapeia (bloco
     * `current` ausente, schema antigo depois de um update do app, linha
     * truncada), o usuário vê "Weather unavailable" mesmo com rede perfeita, e
     * assim fica até o cache envelhecer — 30 minutos.
     *
     * Esperado: cache ilegível deve ser tratado como cache ausente e cair para
     * a rede.
     */
    @Test
    fun `QA-01 cache fresco ilegivel falha e nunca tenta a rede`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))
        val dao = InMemoryWeatherDao(
            // JSON válido para o parser, mas sem o bloco `current` obrigatório.
            cache = qaRawCache("""{"latitude":1.0,"longitude":2.0}""", ageMs = 0),
        )

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertTrue("comportamento atual: falha", result.isFailure)
        assertEquals("comportamento atual: rede nunca acionada", 0, api.callCount)
        // Esperado após a correção:
        // assertTrue(result.isSuccess); assertEquals(1, api.callCount)
    }

    @Test
    fun `QA-01b cache fresco com JSON corrompido falha e nunca tenta a rede`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0))
        val dao = InMemoryWeatherDao(cache = qaRawCache("""{"latitude":1.0,"longi""", ageMs = 0))

        val result = repositoryWith(api, dao = dao).getWeather(QA_LOCATION)

        assertTrue(result.isFailure)
        assertEquals(0, api.callCount)
    }

    /**
     * QA-02 — Resposta malformada da API envenena o cache por 30 minutos.
     *
     * `fetchAndCache` (WeatherRepositoryImpl.kt:70-82) grava o cache ANTES de
     * validar o DTO. Uma resposta 200 sem o bloco `current` é persistida com
     * timestamp novo e só então o mapeamento estoura. Na chamada seguinte o
     * cache parece fresco, cai no caminho de QA-01 e falha — sem tentar a rede,
     * que a essa altura já pode estar devolvendo dados perfeitos.
     *
     * Esperado: gravar o cache só depois de mapear com sucesso.
     */
    @Test
    fun `QA-02 resposta sem bloco current envenena o cache e trava a tela por 30 min`() = runBlocking {
        val api = RecordingWeatherApi(qaForecast(20.0).copy(current = null))
        val dao = InMemoryWeatherDao(cache = null)
        val repo = repositoryWith(api, dao = dao)

        val first = repo.getWeather(QA_LOCATION)
        assertTrue(first.isFailure)
        assertEquals(1, api.callCount)
        assertNotNull("comportamento atual: cache invalido foi gravado", dao.cache)
        assertTrue(
            "comportamento atual: gravado com timestamp fresco",
            System.currentTimeMillis() - dao.cache!!.observedAtEpochMs < refresh,
        )

        // A rede volta a devolver uma resposta perfeita.
        api.response = qaForecast(20.0)

        val second = repo.getWeather(QA_LOCATION)
        assertTrue("comportamento atual: continua falhando", second.isFailure)
        assertEquals("comportamento atual: a rede nem foi consultada", 1, api.callCount)
        // Esperado após a correção:
        // assertNull(dao.cache) na primeira chamada, e second.isSuccess com api.callCount == 2
    }

    /**
     * QA-03 — Relógio que anda para trás congela o cache indefinidamente.
     *
     * `isStale` (WeatherRepositoryImpl.kt:84-85) faz
     * `System.currentTimeMillis() - observedAt >= REFRESH_INTERVAL_MS` sem piso.
     * Se o relógio do tablet recuar (correção de NTP, troca manual de fuso ou
     * data), a subtração fica negativa, o cache é eternamente "fresco" e o app
     * nunca mais busca clima novo — até o relógio alcançar o timestamp gravado.
     *
     * Esperado: tratar `observedAt` no futuro como cache velho.
     */
    @Test
    fun `QA-03 observedAt no futuro deixa o cache fresco para sempre`() = runBlocking {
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

        assertEquals(15.0, result.getOrThrow().current.temperature, 0.0)
        assertEquals("comportamento atual: rede nunca acionada", 0, api.callCount)
        // Esperado após a correção: api.callCount == 1
    }

    /**
     * QA-04 — Busca em branco chega à rede.
     *
     * `searchLocations` não valida a query. Hoje só o SettingsViewModel protege
     * (`query.isBlank()`), então a regra de negócio vive na UI: qualquer outro
     * chamador futuro gasta uma requisição e recebe 400 do Open-Meteo.
     *
     * Esperado: o repositório devolver lista vazia sem tocar a rede.
     */
    @Test
    fun `QA-04 query em branco e enviada a API de geocoding`() = runBlocking {
        val geocoding = RecordingGeocodingApi(results = null)
        val repo = repositoryWith(
            RecordingWeatherApi(qaForecast(20.0)),
            geocoding = geocoding,
            dao = InMemoryWeatherDao(),
        )

        repo.searchLocations("   ")

        assertEquals("comportamento atual: a chamada sai", 1, geocoding.callCount)
        assertEquals("comportamento atual: nem trim e aplicado", "   ", geocoding.lastName)
        // Esperado após a correção: geocoding.callCount == 0
    }
}
