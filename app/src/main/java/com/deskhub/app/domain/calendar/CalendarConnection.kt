package com.deskhub.app.domain.calendar

/**
 * Estado da conexao da conta Google para a sincronizacao do Calendar, exposto
 * a UI. Independente do mecanismo de autorizacao.
 */
sealed interface CalendarConnection {
    data object Disconnected : CalendarConnection

    /**
     * Conta conectada e com o escopo concedido. [email] pode ser null ate ser
     * resolvido (o AuthorizationClient autoriza escopos, nao expoe a identidade;
     * o e-mail e preenchido depois a partir do calendario primario).
     */
    data class Connected(val email: String?) : CalendarConnection
}
