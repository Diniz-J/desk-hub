package com.deskhub.app.data.calendar.auth

import android.content.Context
import android.content.Intent
import com.deskhub.app.domain.calendar.CalendarConnection
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Implementacao sobre o AuthorizationClient do Google Identity Services. Pede
 * [CALENDAR_EVENTS_SCOPE] (ler/editar eventos) e [CALENDAR_LIST_SCOPE] (listar
 * os calendarios do usuario, necessario para o seletor multi-calendario). O
 * token de acesso tem vida curta e e gerenciado pelo Play Services; a cada
 * necessidade pedimos um novo via [peekAccessToken] (silencioso) — por isso
 * nada e guardado em disco.
 */
class GoogleCalendarAuthClient(
    context: Context,
    private val store: CalendarConnectionStore,
) : CalendarAuthClient {

    private val authorizationClient = Identity.getAuthorizationClient(context.applicationContext)

    private val request = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(CALENDAR_EVENTS_SCOPE), Scope(CALENDAR_LIST_SCOPE)))
        .build()

    override val connection: Flow<CalendarConnection> = store.connection

    override suspend fun peekAccessToken(): String? {
        // Desconectado localmente: nao sincroniza mesmo que a concessao ainda
        // exista no Play Services.
        if (connection.first() is CalendarConnection.Disconnected) return null
        val result = runCatching { authorize() }.getOrElse { if (it is CancellationException) throw it else return null }
        return if (result.hasResolution()) null else result.accessToken
    }

    override suspend fun beginAuthorization(): AuthorizationStep {
        val result = try {
            authorize()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return AuthorizationStep.Failed(e)
        }
        return if (result.hasResolution()) {
            AuthorizationStep.ConsentRequired(requireNotNull(result.pendingIntent))
        } else {
            store.setConnected(email = null)
            AuthorizationStep.Authorized
        }
    }

    override suspend fun completeAuthorization(resultData: Intent?): Result<Unit> =
        try {
            authorizationClient.getAuthorizationResultFromIntent(resultData)
            store.setConnected(email = null)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }

    override suspend fun disconnect() {
        // Limpar o estado local ja basta para o app parar de sincronizar; a
        // revogacao da concessao no Google e tratada junto com o cliente REST.
        store.setDisconnected()
    }

    private suspend fun authorize(): AuthorizationResult = suspendCancellableCoroutine { cont ->
        authorizationClient.authorize(request)
            .addOnSuccessListener { cont.resume(it) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }

    private companion object {
        const val CALENDAR_EVENTS_SCOPE = "https://www.googleapis.com/auth/calendar.events"
        // So leitura da lista de calendarios (calendarList.list); nao da acesso a
        // eventos. Minimo necessario para o seletor multi-calendario.
        const val CALENDAR_LIST_SCOPE = "https://www.googleapis.com/auth/calendar.calendarlist.readonly"
    }
}
