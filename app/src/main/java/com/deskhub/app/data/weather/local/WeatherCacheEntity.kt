package com.deskhub.app.data.weather.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Cache do ultimo clima obtido com sucesso. Linha unica. Guarda o JSON cru do
 * ForecastDto para reaproveitar o mapeamento DTO -> dominio, mais lat/lon
 * (para invalidar o cache se a localizacao mudar) e o instante da coleta
 * (para exibir "atualizado ha X" e decidir quando renovar).
 */
@Entity(tableName = "weather_cache")
data class WeatherCacheEntity(
    @PrimaryKey val id: Int = SINGLE_ROW_ID,
    val latitude: Double,
    val longitude: Double,
    val forecastJson: String,
    val observedAtEpochMs: Long,
) {
    companion object {
        const val SINGLE_ROW_ID = 0
    }
}
