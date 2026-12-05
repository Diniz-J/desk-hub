package com.deskhub.app.data.weather

import com.deskhub.app.data.weather.dto.GeocodingResponseDto
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Busca de cidades por nome (Geocoding API do Open-Meteo). Usado para o
 * usuario escolher a localizacao do clima sem depender de GPS.
 *
 * O repositorio sobrescreve [search]'s `language` com o idioma do aparelho: o
 * default fixo em "pt" devolvia nomes em portugues numa UI em ingles.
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
