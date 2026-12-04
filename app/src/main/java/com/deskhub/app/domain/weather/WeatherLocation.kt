package com.deskhub.app.domain.weather

/**
 * Local selecionado para o clima. Nao depende de GPS: e escolhido pela busca
 * por nome (geocoding) e persistido localmente na fase de persistencia.
 */
data class WeatherLocation(
    val name: String,
    val admin1: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
)
