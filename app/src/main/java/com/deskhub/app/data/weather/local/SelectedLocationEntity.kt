package com.deskhub.app.data.weather.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Localizacao selecionada para o clima. Linha unica (id fixo): o app tem uma
 * localizacao ativa por vez. Persistida para nao depender de GPS e sobreviver
 * a reinicios.
 */
@Entity(tableName = "weather_selected_location")
data class SelectedLocationEntity(
    @PrimaryKey val id: Int = SINGLE_ROW_ID,
    val name: String,
    val admin1: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
) {
    companion object {
        const val SINGLE_ROW_ID = 0
    }
}
