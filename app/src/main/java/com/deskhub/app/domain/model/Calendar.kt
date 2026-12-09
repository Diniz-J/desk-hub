package com.deskhub.app.domain.model

/**
 * Um calendario da conta Google autorizada. O DeskHub lista os calendarios
 * disponiveis e o usuario escolhe quais sincronizar ([selected]).
 *
 * [accessRole] vem da Google Calendar API (calendarList): "owner" e "writer"
 * permitem escrita; "reader" e "freeBusyReader" sao somente leitura (ex.:
 * feriados, calendarios assinados). Eventos de um calendario somente leitura
 * nunca sobem alteracoes ao Google e tem edicao/exclusao bloqueadas na UI.
 */
data class Calendar(
    val id: String,
    val summary: String,
    val colorHex: String? = null,
    val accessRole: String = ACCESS_READER,
    val selected: Boolean = false,
) {
    /** Verdadeiro quando a conta pode criar/editar/excluir eventos neste calendario. */
    val writable: Boolean
        get() = accessRole == ACCESS_OWNER || accessRole == ACCESS_WRITER

    companion object {
        const val ACCESS_OWNER = "owner"
        const val ACCESS_WRITER = "writer"
        const val ACCESS_READER = "reader"
        const val ACCESS_FREE_BUSY = "freeBusyReader"
    }
}
