package com.deskhub.app.domain.weather

/**
 * Condicoes de tempo internas do app, desacopladas tanto dos codigos WMO do
 * Open-Meteo quanto dos nomes de assets do Meteocons. O mapeamento de codigo
 * WMO -> condicao vive em [WeatherMapper]; a escolha do icone (incluindo a
 * variacao dia/noite, que usa [CurrentWeather.isDay]) fica na camada de
 * apresentacao. Assim, trocar de provedor ou de pacote de icones nao obriga a
 * reescrever a UI.
 */
enum class WeatherCondition {
    CLEAR,
    MAINLY_CLEAR,
    PARTLY_CLOUDY,
    OVERCAST,
    FOG,
    DRIZZLE,
    FREEZING_DRIZZLE,
    RAIN,
    FREEZING_RAIN,
    SNOW,
    RAIN_SHOWERS,
    SNOW_SHOWERS,
    THUNDERSTORM,
    THUNDERSTORM_HAIL,
    UNKNOWN,
}
