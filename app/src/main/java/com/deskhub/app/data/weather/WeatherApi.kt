package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.ForecastDto
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Endpoint de previsao do Open-Meteo (free tier, sem API key). Pede apenas as
 * variaveis necessarias para reduzir trafego, como recomenda a documentacao.
 */
interface WeatherApi {
    @GET("v1/forecast")
    suspend fun getForecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = CURRENT_FIELDS,
        @Query("hourly") hourly: String = HOURLY_FIELDS,
        @Query("daily") daily: String = DAILY_FIELDS,
        @Query("timezone") timezone: String = "auto",
        @Query("forecast_days") forecastDays: Int = 7,
    ): ForecastDto

    companion object {
        const val BASE_URL = "https://api.open-meteo.com/"
        private const val CURRENT_FIELDS =
            "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,wind_speed_10m"
        private const val HOURLY_FIELDS = "temperature_2m,precipitation_probability,weather_code"
        private const val DAILY_FIELDS =
            "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,uv_index_max,sunrise,sunset"
    }
}
