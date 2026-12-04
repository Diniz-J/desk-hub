package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.GeocodingResponseDto
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Busca de cidades por nome (Geocoding API do Open-Meteo). Usado para o
 * usuario escolher a localizacao do clima sem depender de GPS.
 */
interface GeocodingApi {
    @GET("v1/search")
    suspend fun search(
        @Query("name") name: String,
        @Query("count") count: Int = 10,
        @Query("language") language: String = "pt",
        @Query("format") format: String = "json",
    ): GeocodingResponseDto

    companion object {
        const val BASE_URL = "https://geocoding-api.open-meteo.com/"
    }
}
