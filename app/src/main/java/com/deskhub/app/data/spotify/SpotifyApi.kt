package com.deskhub.app.data.spotify

import com.deskhub.app.data.spotify.dto.DevicesResponseDto
import com.deskhub.app.data.spotify.dto.PlaybackDto
import com.deskhub.app.data.spotify.dto.PlayUrisBody
import com.deskhub.app.data.spotify.dto.QueueResponseDto
import com.deskhub.app.data.spotify.dto.SearchResponseDto
import com.deskhub.app.data.spotify.dto.TransferPlaybackBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Query

/**
 * Endpoints do player da Spotify Web API. As chamadas que podem retornar 204
 * (sem corpo) ou falhar com codigos de negocio usam [Response] para o
 * repositorio inspecionar o status. O Bearer e o refresh sao injetados pelo
 * OkHttpClient configurado no ServiceLocator.
 */
interface SpotifyApi {

    @GET("v1/me/player")
    suspend fun getPlayback(): Response<PlaybackDto>

    @GET("v1/me/player/devices")
    suspend fun getDevices(): DevicesResponseDto

    @GET("v1/me/player/queue")
    suspend fun getQueue(): QueueResponseDto

    @GET("v1/search")
    suspend fun search(
        @Query("q") query: String,
        @Query("type") type: String,
        @Query("limit") limit: Int,
    ): SearchResponseDto

    @PUT("v1/me/player/play")
    suspend fun play(): Response<Unit>

    @PUT("v1/me/player/play")
    suspend fun playUris(@Body body: PlayUrisBody): Response<Unit>

    @PUT("v1/me/player/pause")
    suspend fun pause(): Response<Unit>

    @POST("v1/me/player/next")
    suspend fun next(): Response<Unit>

    @POST("v1/me/player/previous")
    suspend fun previous(): Response<Unit>

    @PUT("v1/me/player/volume")
    suspend fun setVolume(@Query("volume_percent") volumePercent: Int): Response<Unit>

    @PUT("v1/me/player")
    suspend fun transferPlayback(@Body body: TransferPlaybackBody): Response<Unit>

    companion object {
        const val BASE_URL = "https://api.spotify.com/"
    }
}
