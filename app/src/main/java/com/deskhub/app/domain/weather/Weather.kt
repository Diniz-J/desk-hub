package com.deskhub.app.domain.weather

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Snapshot de clima para uma localizacao: condicao atual e previsoes.
 * [observedAt] guarda quando os dados foram obtidos, para exibir "atualizado
 * ha X" e decidir quando renovar (fase de persistencia/offline).
 *
 * [utcOffsetSeconds] e o deslocamento do fuso da *localizacao* previstа, como a
 * API devolve. Os carimbos de [hourly] e [daily] vem nesse fuso e sem offset,
 * entao e ele - e nao o relogio do aparelho - que define o "agora" com que a UI
 * pode compara-los (ver [localNow]). Null quando a resposta nao informou o
 * offset, inclusive em linhas de cache gravadas por versoes antigas do app.
 */
data class Weather(
    val location: WeatherLocation,
    val current: CurrentWeather,
    val hourly: List<HourlyForecast>,
    val daily: List<DailyForecast>,
    val observedAt: Instant,
    val utcOffsetSeconds: Int? = null,
)

/**
 * Instante [at] expresso no fuso da localizacao prevista, pronto para comparar
 * com os carimbos de [Weather.hourly] e [Weather.daily].
 *
 * Sem isso a UI compararia um horario local da cidade com o relogio do tablet:
 * para uma cidade em outro fuso isso descarta horas de previsao validas ou
 * mantem horas que ja passaram no local. Quando o offset e desconhecido ou
 * absurdo, cai no fuso do aparelho - que e o caso comum de um tablet de mesa
 * mostrando a propria cidade.
 */
fun Weather.localNow(at: Instant = Instant.now()): LocalDateTime {
    val offset = utcOffsetSeconds?.takeIf { it in VALID_OFFSET_RANGE }
        ?: return LocalDateTime.ofInstant(at, ZoneId.systemDefault())
    return LocalDateTime.ofInstant(at, ZoneOffset.ofTotalSeconds(offset))
}

/** Limites que [ZoneOffset.ofTotalSeconds] aceita: +-18h. */
private val VALID_OFFSET_RANGE = -18 * 3600..18 * 3600

data class CurrentWeather(
    val temperature: Double,
    val apparentTemperature: Double,
    val humidity: Int,
    val precipitation: Double,
    val windSpeed: Double,
    val isDay: Boolean,
    val condition: WeatherCondition,
)

data class HourlyForecast(
    val time: LocalDateTime,
    val temperature: Double,
    val precipitationProbability: Int,
    val condition: WeatherCondition,
)

data class DailyForecast(
    val date: LocalDate,
    val temperatureMax: Double,
    val temperatureMin: Double,
    val precipitationProbabilityMax: Int,
    val uvIndexMax: Double,
    val condition: WeatherCondition,
    // Nascer/por do sol no fuso da localizacao. Null quando a API nao informou
    // ou o carimbo veio malformado; o tema cai nas horas fixas nesse caso.
    val sunrise: LocalDateTime? = null,
    val sunset: LocalDateTime? = null,
)
