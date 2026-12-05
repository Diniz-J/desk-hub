package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.ForecastDto
import com.deskhub.app.domain.weather.WeatherCondition
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Tolerância do parser a respostas reais do Open-Meteo: nulos dentro dos arrays
 * paralelos, arrays de tamanhos diferentes e um payload completo de 7 dias.
 *
 * Os arrays do /v1/forecast vêm em paralelo (`time[i]` casa com
 * `temperature_2m[i]`) e o provedor pode devolver `null` em posições onde a
 * variável não existe para aquele passo de tempo.
 */
class WeatherPayloadToleranceTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun hourlyBody(temperature: String, pop: String, code: String) = """
        {"latitude":1.0,"longitude":2.0,
         "hourly":{"time":["2026-12-04T15:00"],
                   "temperature_2m":[$temperature],
                   "precipitation_probability":[$pop],
                   "weather_code":[$code]}}
    """.trimIndent()

    // --- Nulos nos arrays ----------------------------------------------------

    @Test
    fun `nulo em precipitation_probability e tolerado`() {
        val dto = json.decodeFromString<ForecastDto>(hourlyBody("20.0", "null", "0"))
        assertEquals(1, dto.hourly!!.time.size)
    }

    @Test
    fun `nulo em uv_index_max e tolerado`() {
        val body = """
            {"latitude":1.0,"longitude":2.0,
             "daily":{"time":["2026-12-04"],"weather_code":[0],
                      "temperature_2m_max":[30.0],"temperature_2m_min":[20.0],
                      "precipitation_probability_max":[10],"uv_index_max":[null]}}
        """.trimIndent()
        val dto = json.decodeFromString<ForecastDto>(body)
        assertEquals(1, dto.daily!!.time.size)
    }

    /**
     * QA-05 — A tolerância a nulos era inconsistente entre os arrays.
     *
     * `precipitation_probability` e `uv_index_max` eram `List<Int?>` /
     * `List<Double?>`, mas `temperature_2m` era `List<Double>` e `weather_code`
     * era `List<Int>`. Um único `null` vindo do provedor nesses dois campos
     * estourava a desserialização, o `Result` virava failure e a tela inteira
     * caía para "Weather unavailable" — mesmo com 167 das 168 horas íntegras.
     *
     * Corrigido: os quatro arrays aceitam nulo por posição, e o mapeamento
     * descarta só as posições sem dado essencial.
     */
    @Test
    fun `QA-05 nulo em temperature_2m e tolerado`() {
        val dto = json.decodeFromString<ForecastDto>(hourlyBody("null", "10", "0"))
        assertEquals(1, dto.hourly!!.time.size)
        assertNull(dto.hourly!!.temperature[0])
    }

    @Test
    fun `QA-05b nulo em weather_code e tolerado`() {
        val dto = json.decodeFromString<ForecastDto>(hourlyBody("20.0", "10", "null"))
        assertNull(dto.hourly!!.weatherCode[0])
    }

    @Test
    fun `QA-05c nulo em temperature_2m_max e tolerado`() {
        val body = """
            {"latitude":1.0,"longitude":2.0,
             "daily":{"time":["2026-12-04"],"weather_code":[0],
                      "temperature_2m_max":[null],"temperature_2m_min":[20.0],
                      "precipitation_probability_max":[10],"uv_index_max":[8.0]}}
        """.trimIndent()

        val dto = json.decodeFromString<ForecastDto>(body)

        assertNull(dto.daily!!.temperatureMax[0])
    }

    @Test
    fun `QA-05d uma hora nula nao derruba as outras 167`() = runBlocking {
        val payload = fullWeekPayload().replace(
            "\"temperature_2m\":[20.0,", "\"temperature_2m\":[null,",
        )
        val api = RecordingWeatherApi(json.decodeFromString<ForecastDto>(payload))

        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()

        assertEquals("a hora sem temperatura sai; as demais ficam", 167, weather.hourly.size)
    }

    @Test
    fun `QA-05e array de valores ausente nao derruba o bloco`() {
        val body = """
            {"latitude":1.0,"longitude":2.0,
             "hourly":{"time":["2026-12-04T15:00"],"temperature_2m":[20.0]}}
        """.trimIndent()

        val dto = json.decodeFromString<ForecastDto>(body)

        assertTrue(dto.hourly!!.weatherCode.isEmpty())
        assertTrue(dto.hourly!!.precipitationProbability.isEmpty())
    }

    // --- Arrays de tamanhos diferentes ---------------------------------------

    /**
     * QA-06 — Arrays desalinhados produziam dados fabricados, não lacunas.
     *
     * `HourlyDto.toDomain` iterava `time.indices` e usava `getOrNull(i) ?: 0.0`.
     * Com `time` maior que os demais, as posições que faltavam viravam 0.0 °C /
     * UNKNOWN e iam para a UI exatamente como se fossem medições reais: a faixa
     * de horas mostrava "0°" num dia de 30 °C.
     *
     * Corrigido: posições sem carimbo de tempo ou sem temperatura são
     * descartadas.
     */
    @Test
    fun `QA-06 time maior que os outros arrays descarta as horas sem dado`() = runBlocking {
        val body = """
            {"latitude":1.0,"longitude":2.0,
             "current":{"time":"2026-12-04T15:00","temperature_2m":30.0,
                        "relative_humidity_2m":50,"apparent_temperature":31.0,"is_day":1,
                        "precipitation":0.0,"weather_code":0,"wind_speed_10m":5.0},
             "hourly":{"time":["2026-12-04T15:00","2026-12-04T16:00","2026-12-04T17:00"],
                       "temperature_2m":[30.5],
                       "precipitation_probability":[10],
                       "weather_code":[61]}}
        """.trimIndent()
        val api = RecordingWeatherApi(json.decodeFromString<ForecastDto>(body))

        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()

        assertEquals("so a hora com dado real sobrevive", 1, weather.hourly.size)
        assertEquals(30.5, weather.hourly[0].temperature, 0.0)
        assertEquals(WeatherCondition.RAIN, weather.hourly[0].condition)
        assertTrue("nenhuma hora inventada a 0 grau", weather.hourly.none { it.temperature == 0.0 })
    }

    @Test
    fun `QA-06b time menor que os outros arrays descarta o excedente`() = runBlocking {
        val body = """
            {"latitude":1.0,"longitude":2.0,
             "current":{"time":"2026-12-04T15:00","temperature_2m":30.0,
                        "relative_humidity_2m":50,"apparent_temperature":31.0,"is_day":1,
                        "precipitation":0.0,"weather_code":0,"wind_speed_10m":5.0},
             "hourly":{"time":["2026-12-04T15:00"],
                       "temperature_2m":[30.5,31.0,31.5],
                       "precipitation_probability":[10,20,30],
                       "weather_code":[61,61,61]}}
        """.trimIndent()
        val api = RecordingWeatherApi(json.decodeFromString<ForecastDto>(body))

        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()

        assertEquals(1, weather.hourly.size)
    }

    @Test
    fun `QA-06c dia sem temperatura maxima ou minima e descartado`() = runBlocking {
        val body = """
            {"latitude":1.0,"longitude":2.0,
             "current":{"time":"2026-12-04T15:00","temperature_2m":30.0,
                        "relative_humidity_2m":50,"apparent_temperature":31.0,"is_day":1,
                        "precipitation":0.0,"weather_code":0,"wind_speed_10m":5.0},
             "daily":{"time":["2026-12-04","2026-12-05","2026-12-06"],
                      "weather_code":[0,1,2],
                      "temperature_2m_max":[30.0,null,28.0],
                      "temperature_2m_min":[20.0,21.0,null],
                      "precipitation_probability_max":[0,10,20],
                      "uv_index_max":[8.0,7.0,6.0]}}
        """.trimIndent()
        val api = RecordingWeatherApi(json.decodeFromString<ForecastDto>(body))

        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()

        assertEquals(1, weather.daily.size)
        assertEquals(java.time.LocalDate.of(2026, 12, 4), weather.daily[0].date)
    }

    @Test
    fun `QA-06d carimbo de tempo malformado derruba apenas a propria posicao`() = runBlocking {
        val body = """
            {"latitude":1.0,"longitude":2.0,
             "current":{"time":"2026-12-04T15:00","temperature_2m":30.0,
                        "relative_humidity_2m":50,"apparent_temperature":31.0,"is_day":1,
                        "precipitation":0.0,"weather_code":0,"wind_speed_10m":5.0},
             "hourly":{"time":["2026-12-04T15:00","nao-e-data","2026-12-04T17:00"],
                       "temperature_2m":[30.5,31.0,31.5],
                       "precipitation_probability":[10,20,30],
                       "weather_code":[61,61,61]}}
        """.trimIndent()
        val api = RecordingWeatherApi(json.decodeFromString<ForecastDto>(body))

        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()

        assertEquals(2, weather.hourly.size)
        assertEquals(30.5, weather.hourly[0].temperature, 0.0)
        assertEquals(31.5, weather.hourly[1].temperature, 0.0)
    }

    // --- Payload completo ----------------------------------------------------

    @Test
    fun `payload completo de 7 dias mapeia 168 horas e 7 dias`() = runBlocking {
        val api = RecordingWeatherApi(json.decodeFromString<ForecastDto>(fullWeekPayload()))

        val weather = repositoryWith(api, dao = InMemoryWeatherDao())
            .getWeather(QA_LOCATION).getOrThrow()

        assertEquals(168, weather.hourly.size)
        assertEquals(7, weather.daily.size)
        assertEquals(WeatherCondition.PARTLY_CLOUDY, weather.current.condition)
        assertTrue(weather.current.isDay)
        assertEquals(8.0, weather.daily[0].uvIndexMax, 0.0)
    }

    @Test
    fun `payload completo sobrevive ao round trip pelo cache`() = runBlocking {
        val dao = InMemoryWeatherDao()
        val api = RecordingWeatherApi(json.decodeFromString<ForecastDto>(fullWeekPayload()))
        val repo = repositoryWith(api, dao = dao)

        val fromNetwork = repo.getWeather(QA_LOCATION).getOrThrow()
        val fromCache = repo.getWeather(QA_LOCATION).getOrThrow()

        assertEquals(1, api.callCount)
        assertEquals(fromNetwork.hourly, fromCache.hourly)
        assertEquals(fromNetwork.daily, fromCache.daily)
        assertEquals(fromNetwork.current, fromCache.current)
    }

    @Test
    fun `campos desconhecidos da API nao quebram o parser`() {
        val body = """
            {"latitude":1.0,"longitude":2.0,"elevation":760.0,"generationtime_ms":0.21,
             "utc_offset_seconds":-10800,"timezone":"America/Sao_Paulo",
             "current_units":{"temperature_2m":"C"},
             "current":{"time":"2026-12-04T15:00","temperature_2m":30.0,
                        "relative_humidity_2m":50,"apparent_temperature":31.0,"is_day":1,
                        "precipitation":0.0,"weather_code":0,"wind_speed_10m":5.0,
                        "interval":900}}
        """.trimIndent()

        val dto = json.decodeFromString<ForecastDto>(body)

        assertEquals(30.0, dto.current!!.temperature, 0.0)
    }

    private fun fullWeekPayload(): String {
        val hours = 168
        val times = (0 until hours).joinToString(",") {
            "\"2026-12-%02dT%02d:00\"".format(4 + it / 24, it % 24)
        }
        // Locale.ROOT: sem isso, em locales com virgula decimal (ex.: pt-BR) o
        // payload sairia "20,0" e quebraria tanto o JSON quanto o replace do QA-05d.
        val temps = (0 until hours).joinToString(",") { "%.1f".format(Locale.ROOT, 20.0 + it % 10) }
        val pops = (0 until hours).joinToString(",") { "${it % 101}" }
        val codes = (0 until hours).joinToString(",") { "${listOf(0, 1, 2, 3, 61, 63, 80, 95)[it % 8]}" }
        val dTimes = (0 until 7).joinToString(",") { "\"2026-12-%02d\"".format(4 + it) }
        return """
            {"latitude":1.0,"longitude":2.0,
             "current":{"time":"2026-12-04T15:00","temperature_2m":27.3,
                        "relative_humidity_2m":64,"apparent_temperature":29.1,"is_day":1,
                        "precipitation":0.0,"weather_code":2,"wind_speed_10m":11.5},
             "hourly":{"time":[$times],"temperature_2m":[$temps],
                       "precipitation_probability":[$pops],"weather_code":[$codes]},
             "daily":{"time":[$dTimes],"weather_code":[0,1,2,3,61,63,95],
                      "temperature_2m_max":[30.0,31.0,29.0,28.0,27.0,26.0,25.0],
                      "temperature_2m_min":[20.0,21.0,19.0,18.0,17.0,16.0,15.0],
                      "precipitation_probability_max":[0,10,20,30,40,50,60],
                      "uv_index_max":[8.0,7.0,6.0,5.0,4.0,3.0,2.0]}}
        """.trimIndent()
    }
}
