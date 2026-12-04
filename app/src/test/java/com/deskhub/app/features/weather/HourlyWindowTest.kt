package com.deskhub.app.features.weather

import com.deskhub.app.domain.weather.HourlyForecast
import com.deskhub.app.domain.weather.WeatherCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * A faixa "Next hours" é montada em WeatherScreen.kt:65 com
 * `weather.hourly.filter { it.time.isAfter(now) }.take(HOURLY_COUNT)`, onde
 * `now` chega como `LocalDateTime.now()` — o relógio do **dispositivo**.
 *
 * Como [com.deskhub.app.data.weather.WeatherApi] pede `timezone=auto`, os
 * carimbos de `hourly`/`daily` vêm no fuso da **cidade escolhida**, sem offset,
 * e são desserializados como `LocalDateTime` ingênuos. Enquanto a cidade está no
 * mesmo fuso do tablet os dois coincidem; em fusos diferentes a comparação passa
 * a confrontar grandezas distintas.
 *
 * [hourlyWindow] replica a expressão da tela para poder exercitá-la sem subir o
 * Compose. Se WeatherScreen.kt:65 mudar, esta cópia precisa acompanhar.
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

    @Test
    fun `mesmo fuso a faixa comeca na proxima hora cheia`() {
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

        val window = hourlyWindow(hourly, now)

        assertEquals(LocalDateTime.of(2026, 12, 4, 15, 0), window.first().time)
    }

    @Test
    fun `faixa vazia quando todas as horas ja passaram`() {
        val now = LocalDateTime.of(2026, 12, 10, 0, 0)
        val hourly = dayOfHours(LocalDateTime.of(2026, 12, 4, 0, 0), count = 24)

        assertTrue(hourlyWindow(hourly, now).isEmpty())
    }

    /**
     * QA-07 — Com `timezone=auto`, a faixa de horas é filtrada contra o relógio
     * do tablet, não o da cidade.
     *
     * Cidade 12 h à frente do dispositivo (ex.: tablet em São Paulo, cidade
     * escolhida Tóquio): a cidade já está às 02:00 do dia seguinte, mas o filtro
     * usa as 14:00 locais do tablet. Todas as horas da cidade são posteriores a
     * esse instante, então a faixa começa corretamente — por coincidência.
     *
     * No sentido inverso (cidade 12 h atrás) o defeito aparece: a cidade está às
     * 02:00, as próximas horas dela são 03:00, 04:00..., mas o filtro descarta
     * tudo até as 14:00 do tablet. A faixa pula 12 horas de previsão válida e
     * abre às 15:00 — a tela afirma "Next hours" mostrando um intervalo que, na
     * cidade, só começa de tarde.
     *
     * Esperado: comparar no mesmo fuso — pedir `timezone=UTC` e converter com o
     * `ZoneId` da cidade, ou derivar o "agora" da cidade a partir do
     * `utc_offset_seconds` que a resposta já traz.
     */
    @Test
    fun `QA-07 cidade 12h atras do dispositivo perde meio dia de previsao`() {
        val deviceNow = LocalDateTime.of(2026, 12, 4, 14, 0)   // 14:00 no tablet
        val cityNow = LocalDateTime.of(2026, 12, 4, 2, 0)      // mesmo instante, cidade 12h atras
        val hourly = dayOfHours(cityNow)

        val window = hourlyWindow(hourly, deviceNow)

        // Correto seria abrir em 03:00 (a hora seguinte na cidade).
        assertEquals(
            "comportamento atual: a faixa abre as 15h da cidade",
            LocalDateTime.of(2026, 12, 4, 15, 0),
            window.first().time,
        )
        assertNotEquals(
            "a primeira hora deveria ser a seguinte no fuso da cidade",
            LocalDateTime.of(2026, 12, 4, 3, 0),
            window.first().time,
        )
        val discarded = hourly.count { !it.time.isAfter(deviceNow) }
        assertEquals("comportamento atual: 13 horas validas descartadas", 13, discarded)
    }

    /**
     * QA-07b — No sentido oposto, uma cidade à frente do dispositivo mantém na
     * faixa horas que, no fuso dela, já passaram.
     */
    @Test
    fun `QA-07b cidade 12h a frente mostra horas que ja passaram na cidade`() {
        val deviceNow = LocalDateTime.of(2026, 12, 4, 14, 0)
        // A cidade começou o dia há muito: a previsão dela cobre 00:00 em diante
        // do mesmo dia-calendário, e às 14:00 do tablet já são 02:00 do dia 5 lá.
        val cityHourly = dayOfHours(LocalDateTime.of(2026, 12, 4, 18, 0))
        val cityNow = LocalDateTime.of(2026, 12, 5, 2, 0)

        val window = hourlyWindow(cityHourly, deviceNow)

        // A faixa abre as 18:00 do dia 4 e vai ate as 05:00 do dia 5; na cidade
        // ja sao 02:00 do dia 5, logo 18h..02h (9 entradas) sao passado.
        val alreadyElapsedInCity = window.count { !it.time.isAfter(cityNow) }
        assertEquals(
            "comportamento atual: horas ja vencidas na cidade seguem na faixa",
            9,
            alreadyElapsedInCity,
        )
        assertEquals(LocalDateTime.of(2026, 12, 4, 18, 0), window.first().time)
    }

    @Test
    fun `a faixa nunca excede HOURLY_COUNT mesmo com 168 horas disponiveis`() {
        val now = LocalDateTime.of(2026, 12, 4, 0, 0)
        val hourly = dayOfHours(LocalDateTime.of(2026, 12, 4, 1, 0), count = 168)

        assertEquals(HOURLY_COUNT, hourlyWindow(hourly, now).size)
    }

    private companion object {
        /** Espelha o HOURLY_COUNT privado de WeatherScreen.kt. */
        const val HOURLY_COUNT = 12
    }
}
