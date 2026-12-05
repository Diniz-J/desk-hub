package com.deskhub.app.data.spotify

import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/**
 * Anexa o Bearer token as chamadas da Web API, renovando proativamente quando
 * esta perto de expirar. Interceptors sao bloqueantes, dai o runBlocking sobre
 * a logica suspensa do [SpotifyTokenManager].
 */
class SpotifyAuthInterceptor(
    private val tokenManager: SpotifyTokenManager,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = runBlocking { tokenManager.validAccessToken() }
        val request = if (token != null) {
            chain.request().newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        } else {
            chain.request()
        }
        return chain.proceed(request)
    }
}

/**
 * Renovacao reativa: se o Spotify responder 401 (token expirado/invalido),
 * tenta um refresh e repete a chamada uma unica vez. Sem novo token, desiste.
 */
class SpotifyTokenAuthenticator(
    private val tokenManager: SpotifyTokenManager,
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.request.header("Authorization") == null) return null
        if (responseCount(response) >= 2) return null // ja tentamos uma vez

        val newToken = runBlocking { tokenManager.refresh() } ?: return null
        return response.request.newBuilder()
            .header("Authorization", "Bearer $newToken")
            .build()
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}

/**
 * Respeita o rate limit da Web API: em HTTP 429 aguarda o Retry-After (em
 * segundos) e repete a chamada uma vez. O tempo e limitado para nao travar a
 * UI indefinidamente.
 */
class SpotifyRateLimitInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (response.code != 429) return response

        val retryAfterS = response.header("Retry-After")?.toLongOrNull() ?: return response
        val waitMs = (retryAfterS.coerceIn(0, MAX_RETRY_AFTER_S)) * 1000L
        response.close()
        Thread.sleep(waitMs)
        return chain.proceed(chain.request())
    }

    private companion object {
        const val MAX_RETRY_AFTER_S = 10L
    }
}
