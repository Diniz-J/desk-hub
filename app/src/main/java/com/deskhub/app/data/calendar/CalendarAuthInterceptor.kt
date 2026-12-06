package com.deskhub.app.data.calendar

import com.deskhub.app.data.calendar.auth.CalendarAuthClient
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Anexa o Bearer da conta Google as chamadas da Calendar API. O token (~1h) e
 * obtido sob demanda e silenciosamente via [CalendarAuthClient.peekAccessToken];
 * interceptors sao bloqueantes, dai o runBlocking sobre a chamada suspensa.
 *
 * Sem token (desconectado ou consentimento pendente) a requisicao segue sem o
 * header e o servidor respondera 401 — propagado ao chamador de proposito.
 * Diferente do Spotify, nao ha refresh token no dispositivo (decisao de OAuth
 * da Etapa 2): nao existe o que renovar em um Authenticator, entao o 401 nao e
 * repetido aqui. A reautorizacao interativa cabe as etapas de sincronizacao.
 */
class CalendarAuthInterceptor(
    private val authClient: CalendarAuthClient,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = runBlocking { authClient.peekAccessToken() }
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
