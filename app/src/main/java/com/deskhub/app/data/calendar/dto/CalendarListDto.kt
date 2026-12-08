package com.deskhub.app.data.calendar.dto

import kotlinx.serialization.Serializable

/**
 * Resposta de calendarList.list (Google Calendar API v3): os calendarios na
 * lista do usuario autorizado. So os campos usados estao mapeados; o resto e
 * tolerado por ignoreUnknownKeys. [nextPageToken] pagina resultados grandes.
 */
@Serializable
data class CalendarListResponseDto(
    val items: List<CalendarListEntryDto> = emptyList(),
    val nextPageToken: String? = null,
)

/**
 * Uma entrada da lista de calendarios. [summaryOverride] e o nome dado pelo
 * usuario (tem precedencia sobre [summary]). [accessRole] diz se a conta pode
 * escrever: "owner"/"writer" sim, "reader"/"freeBusyReader" nao.
 * [backgroundColor] e a cor hex do calendario. [deleted] marca entradas
 * removidas num pull incremental.
 */
@Serializable
data class CalendarListEntryDto(
    val id: String? = null,
    val summary: String? = null,
    val summaryOverride: String? = null,
    val backgroundColor: String? = null,
    val accessRole: String? = null,
    val primary: Boolean? = null,
    val deleted: Boolean? = null,
)
