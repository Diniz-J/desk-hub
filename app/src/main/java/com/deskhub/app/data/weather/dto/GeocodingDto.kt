package com.deskhub.app.data.weather.dto

import kotlinx.serialization.Serializable

/**
 * Resposta do endpoint /v1/search da Geocoding API do Open-Meteo. `results`
 * vem ausente quando nao ha correspondencia para o termo buscado.
 */
@Serializable
data class GeocodingResponseDto(
    val results: List<GeocodingResultDto>? = null,
)

@Serializable
data class GeocodingResultDto(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val country: String? = null,
    val admin1: String? = null,
)
