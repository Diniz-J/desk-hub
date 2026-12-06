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
        val rejected = response.request.header("Authorization") ?: return null
        if (responseCount(response) >= 2) return null // ja tentamos uma vez

        val newToken = runBlocking {
            tokenManager.refreshAfterFailure(rejected.removePrefix(BEARER))
        } ?: return null
        // Mesmo token de novo nao resolveria nada: evita uma chamada inutil.
        if (BEARER + newToken == rejected) return null
        return response.request.newBuilder()
            .header("Authorization", BEARER + newToken)
            .build()
    }

    private companion object {
        const val BEARER = "Bearer "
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
        // Espera acima do teto: repetir antes da janela fechar so renderia outro
        // 429, e segurar a chamada por minutos deixaria a aba pendurada. Devolve
        // o 429 para o repositorio tratar como falha temporaria.
        if (retryAfterS > MAX_RETRY_AFTER_S) return response

        response.close()
        Thread.sleep(retryAfterS.coerceAtLeast(0) * 1000L)
        return chain.proceed(chain.request())
    }

    private companion object {
        const val MAX_RETRY_AFTER_S = 10L
    }
}
