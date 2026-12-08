package com.deskhub.app.domain.weather

/**
 * Converte os codigos WMO do Open-Meteo em [WeatherCondition] internas.
 * Mantido independente da API e dos assets: trocar de provedor ou de pacote de
 * icones nao exige reescrever a UI. A variacao dia/noite nao entra aqui (a
 * condicao e a mesma); ela e resolvida na UI com [CurrentWeather.isDay].
 */
object WeatherMapper {
    fun conditionFor(wmoCode: Int): WeatherCondition = when (wmoCode) {
        0 -> WeatherCondition.CLEAR
        1 -> WeatherCondition.MAINLY_CLEAR
        2 -> WeatherCondition.PARTLY_CLOUDY
        3 -> WeatherCondition.OVERCAST
        45, 48 -> WeatherCondition.FOG
        51, 53, 55 -> WeatherCondition.DRIZZLE
        56, 57 -> WeatherCondition.FREEZING_DRIZZLE
        61, 63, 65 -> WeatherCondition.RAIN
        66, 67 -> WeatherCondition.FREEZING_RAIN
        71, 73, 75, 77 -> WeatherCondition.SNOW
        80, 81, 82 -> WeatherCondition.RAIN_SHOWERS
        85, 86 -> WeatherCondition.SNOW_SHOWERS
        95 -> WeatherCondition.THUNDERSTORM
        96, 99 -> WeatherCondition.THUNDERSTORM_HAIL
        else -> WeatherCondition.UNKNOWN
    }

    /**
     * Condicao do clima ATUAL, levando a precipitacao medida em conta. O
     * best_match do Open-Meteo marca garoa (51/53/55) em dia seco com frequencia:
     * o codigo diz garoa, mas nao cai nada (ex.: 0.1 mm sob sol forte). Quando a
     * precipitacao medida e ~zero, rebaixa a garoa para parcialmente nublado, em
     * vez de pingar um icone de chuva num dia de sol. So o atual usa isto, onde a
     * precipitacao real existe; o forecast horario/diario mantem o codigo cru.
     * Nunca mexe em chuva de verdade (61+), pancadas nem trovoada.
     */
    fun currentConditionFor(wmoCode: Int, precipitationMm: Double): WeatherCondition {
        val condition = conditionFor(wmoCode)
        return if (condition == WeatherCondition.DRIZZLE && precipitationMm < DRY_PRECIPITATION_MM) {
            WeatherCondition.PARTLY_CLOUDY
        } else {
            condition
        }
    }

    // Abaixo disto a "garoa" do codigo e tratada como dia seco (traco de chuva).
    // 0.5mm/h cobre casos reais de ceu de sol reportado como garoa densa (55) com
    // chuva irrisoria (~0.3mm); como so a garoa (51/53/55) e amaciada, nunca chuva
    // de verdade (61+), o limiar pode ser folgado sem suprimir chuva relevante.
    private const val DRY_PRECIPITATION_MM = 0.5
}
