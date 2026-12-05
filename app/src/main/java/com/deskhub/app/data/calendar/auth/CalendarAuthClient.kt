package com.deskhub.app.data.calendar.auth

import android.app.PendingIntent
import android.content.Intent
import com.deskhub.app.domain.calendar.CalendarConnection
import kotlinx.coroutines.flow.Flow

/**
 * Autorizacao da conta Google para o escopo do Calendar, on-device, via Google
 * Identity Services. Infraestrutura acoplada ao Android/GMS (por isso fica na
 * camada de dados, nao no dominio).
 *
 * Fluxo interativo (Settings): [beginAuthorization] -> se [AuthorizationStep.ConsentRequired],
 * a UI lanca o PendingIntent e, no retorno, chama [completeAuthorization].
 *
 * Fluxo silencioso (worker de sync): [peekAccessToken] devolve um token valido
 * sem interacao, ou null quando exigiria consentimento ou a conta esta desconectada.
 */
interface CalendarAuthClient {
    val connection: Flow<CalendarConnection>

    /** Token de acesso obtido silenciosamente; null se exige consentimento ou esta desconectado. */
    suspend fun peekAccessToken(): String?

    /** Tenta autorizar; pode concluir direto ou pedir consentimento do usuario. */
    suspend fun beginAuthorization(): AuthorizationStep

    /** Conclui a autorizacao a partir do resultado do consentimento lancado pela UI. */
    suspend fun completeAuthorization(resultData: Intent?): Result<Unit>

    /** Desconecta a conta localmente; o app para de sincronizar ate reconectar. */
    suspend fun disconnect()
}

sealed interface AuthorizationStep {
    /** Ja autorizado (concessao existente); nada a fazer na UI. */
    data object Authorized : AuthorizationStep

    /** Precisa do consentimento do usuario: a UI deve lancar [pendingIntent]. */
    data class ConsentRequired(val pendingIntent: PendingIntent) : AuthorizationStep

    data class Failed(val error: Throwable) : AuthorizationStep
}
