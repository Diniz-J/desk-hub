package com.deskhub.app.data.spotify

import com.deskhub.app.data.spotify.dto.TokenResponseDto
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.POST

/**
 * Endpoint de tokens do Spotify Accounts Service. Fica num Retrofit separado,
 * sem interceptor de autenticacao, para o refresh nao recair sobre si mesmo.
 * Fluxo PKCE: sem Client Secret, apenas client_id + code_verifier.
 */
interface SpotifyAuthApi {

    @FormUrlEncoded
    @POST("api/token")
    suspend fun exchangeCode(
        @Field("grant_type") grantType: String = "authorization_code",
        @Field("code") code: String,
        @Field("redirect_uri") redirectUri: String,
        @Field("client_id") clientId: String,
        @Field("code_verifier") codeVerifier: String,
    ): TokenResponseDto

    @FormUrlEncoded
    @POST("api/token")
    suspend fun refreshToken(
        @Field("grant_type") grantType: String = "refresh_token",
        @Field("refresh_token") refreshToken: String,
        @Field("client_id") clientId: String,
    ): TokenResponseDto

    companion object {
        const val BASE_URL = "https://accounts.spotify.com/"
        const val AUTHORIZE_URL = "https://accounts.spotify.com/authorize"

        /** Scopes minimos para acompanhar e controlar a reproducao. */
        val SCOPES = listOf(
            "user-read-playback-state",
            "user-read-currently-playing",
            "user-modify-playback-state",
        )
    }
}
