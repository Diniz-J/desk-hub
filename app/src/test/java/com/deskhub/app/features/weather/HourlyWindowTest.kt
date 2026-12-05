package com.deskhub.app.features.weather

import com.deskhub.app.domain.weather.CurrentWeather
import com.deskhub.app.domain.weather.HourlyForecast
import com.deskhub.app.domain.weather.Weather
import com.deskhub.app.domain.weather.WeatherCondition
import com.deskhub.app.domain.weather.WeatherLocation
import com.deskhub.app.domain.weather.localNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * A faixa "Next hours" e montada em WeatherScreen.kt com
 * `weather.hourly.filter { it.time.isAfter(now) }.take(HOURLY_COUNT)`.
 *
 * [hourlyWindow] replica essa expressao para poder exercita-la sem subir o
 * Compose. Se a expressao na tela mudar, esta copia precisa acompanhar.
 *
 * QA-07 — `now` chegava como `LocalDateTime.now()`, o relogio do *aparelho*,
 * enquanto os carimbos de `hourly` vem na hora local da cidade prevista
 * (`timezone=auto`). Em fusos diferentes a comparacao confrontava grandezas
 * distintas. Corrigido: a tela passa a usar `Weather.localNow()`, que aplica o
 * `utc_offset_seconds` da resposta.
 */
class HourlyWindowTest {

    private fun hourlyWindow(
        hourly: List<HourlyForecast>,
        now: LocalDateTime,
        count: Int = HOURLY_COUNT,
    ): List<HourlyForecast> = hourly.filter { it.time.isAfter(now) }.take(count)

    private fun dayOfHours(start: LocalDateTime, count: Int = 48): List<HourlyForecast> =
        (0 until count).map {
            HourlyForecast(
                time = start.plusHours(it.toLong()),
                temperature = 20.0 + it % 10,
                precipitationProbability = it % 101,
                condition = WeatherCondition.PARTLY_CLOUDY,
            )
        }

    private fun weatherAt(
        hourlyStart: LocalDateTime,
        utcOffsetSeconds: Int?,
        hours: Int = 48,
    ) = Weather(
        location = WeatherLocation("Elsewhere", null, null, 0.0, 0.0),
        current = CurrentWeather(20.0, 20.0, 50, 0.0, 5.0, true, WeatherCondition.PARTLY_CLOUDY),
        hourly = dayOfHours(hourlyStart, hours),
        daily = emptyList(),
        observedAt = Instant.parse("2026-12-04T17:00:00Z"),
        utcOffsetSeconds = utcOffsetSeconds,
    )

    // --- Comportamento geral da janela --------------------------------------

    @Test
    fun `a faixa comeca na proxima hora cheia`() {
        val now = LocalDateTime.of(2026, 12, 4, 14, 30)
        val hourly = dayOfHours(LocalDateTime.of(2026, 12, 4, 0, 0))

        val window = hourlyWindow(hourly, now)

        assertEquals(HOURLY_COUNT, window.size)
        assertEquals(LocalDateTime.of(2026, 12, 4, 15, 0), window.first().time)
        assertEquals(LocalDateTime.of(2026, 12, 5, 2, 0), window.last().time)
    }

    @Test
    fun `a hora corrente ja iniciada nao aparece na faixa`() {
        val now = LocalDateTime.of(2026, 12, 4, 14, 0)
        val hourly = dayOfHours(LocalDateTime.of(2026, 12, 4, 0, 0))

        assertEquals(LocalDateTime.of(2026, 12, 4, 15, 0), hourlyWindow(hourly, now).first().time)
    }

    @Test
    fun `faixa vazia quando todas as horas ja passaram`() {
        val now = LocalDateTime.of(2026, 12, 10, 0, 0)
        val hourly = dayOfHours(LocalDateTime.of(2026, 12, 4, 0, 0), count = 24)

        assertTrue(hourlyWindow(hourly, now).isEmpty())
    }

    @Test
    fun `a faixa nunca excede HOURLY_COUNT mesmo com 168 horas disponiveis`() {
        val now = LocalDateTime.of(2026, 12, 4, 0, 0)
        val hourly = dayOfHours(LocalDateTime.of(2026, 12, 4, 1, 0), count = 168)

        assertEquals(HOURLY_COUNT, hourlyWindow(hourly, now).size)
    }

    // --- QA-07 ---------------------------------------------------------------

    @Test
    fun `QA-07 cidade 12h atras do aparelho abre a faixa na hora certa dela`() {
        val instant = Instant.parse("2026-12-04T17:00:00Z")
        // Cidade em UTC-15 nao existe; usa-se UTC-11 (Pacifico) contra um
        // aparelho em UTC+1, ou seja 12h de diferenca.
        val weather = weatherAt(
            hourlyStart = LocalDateTime.of(2026, 12, 4, 6, 0),  // hora local da cidade
            utcOffsetSeconds = -11 * 3600,
        )
        val cityNow = weather.localNow(instant)                  // 06:00 na cidade
        val deviceNow = LocalDateTime.ofInstant(instant, ZoneId.of("Europe/Paris")) // 18:00

        val fixed = hourlyWindow(weather.hourly, cityNow)
        val buggy = hourlyWindow(weather.hourly, deviceNow)

        assertEquals(LocalDateTime.of(2026, 12, 4, 6, 0), cityNow)
        assertEquals("a faixa abre na hora seguinte da cidade", LocalDateTime.of(2026, 12, 4, 7, 0), fixed.first().time)
        assertEquals("o comportamento antigo pulava meio dia", LocalDateTime.of(2026, 12, 4, 19, 0), buggy.first().time)
        assertNotEquals(fixed.first().time, buggy.first().time)
    }

    @Test
    fun `QA-07b cidade a frente do aparelho nao mostra horas ja vencidas`() {
        val instant = Instant.parse("2026-12-04T17:00:00Z")
        val weather = weatherAt(
            hourlyStart = LocalDateTime.of(2026, 12, 4, 18, 0),  // hora local da cidade
            utcOffsetSeconds = 9 * 3600,                          // Tóquio
        )
        val cityNow = weather.localNow(instant)                   // 02:00 do dia 5
        val deviceNow = LocalDateTime.ofInstant(instant, ZoneId.of("America/Sao_Paulo")) // 14:00 do dia 4

        val fixed = hourlyWindow(weather.hourly, cityNow)
        val buggy = hourlyWindow(weather.hourly, deviceNow)

        assertEquals(LocalDateTime.of(2026, 12, 5, 2, 0), cityNow)
        assertTrue(
            "nenhuma hora da faixa pode estar no passado da cidade",
            fixed.all { it.time.isAfter(cityNow) },
        )
        assertEquals(
            "o comportamento antigo mantinha 9 horas ja vencidas",
            9,
            buggy.count { !it.time.isAfter(cityNow) },
        )
    }

    @Test
    fun `QA-07c sem offset na resposta a faixa usa o fuso do aparelho`() {
        val instant = Instant.parse("2026-12-04T17:00:00Z")
        val deviceNow = LocalDateTime.ofInstant(instant, ZoneId.systemDefault())
        val weather = weatherAt(
            hourlyStart = deviceNow.withMinute(0).minusHours(2),
            utcOffsetSeconds = null,
        )

        val window = hourlyWindow(weather.hourly, weather.localNow(instant))

        assertTrue(window.all { it.time.isAfter(deviceNow) })
    }

    @Test
    fun `QA-07d cidade no mesmo fuso do aparelho continua funcionando igual`() {
        val instant = Instant.parse("2026-12-04T17:00:00Z")
        val zone = ZoneId.systemDefault()
        val offset = zone.rules.getOffset(instant).totalSeconds
        val deviceNow = LocalDateTime.ofInstant(instant, zone)
        val weather = weatherAt(
            hourlyStart = deviceNow.withMinute(0).withSecond(0).withNano(0),
            utcOffsetSeconds = offset,
        )

        val fromCity = hourlyWindow(weather.hourly, weather.localNow(instant))
        val fromDevice = hourlyWindow(weather.hourly, deviceNow)

        assertEquals(fromDevice.map { it.time }, fromCity.map { it.time })
    }

    private companion object {
        /** Espelha o HOURLY_COUNT privado de WeatherScreen.kt. */
        const val HOURLY_COUNT = 12
    }
}
