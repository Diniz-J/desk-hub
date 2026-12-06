package com.deskhub.app.data.calendar.dto

import kotlinx.serialization.Serializable

/**
 * Evento do Google Calendar (recurso Events da Calendar API v3). So os campos
 * que o DeskHub usa estao mapeados; o restante e tolerado pelo Json com
 * ignoreUnknownKeys. Campos opcionais sao anulaveis para desserializar tanto a
 * resposta completa de um get quanto o corpo enxuto de um insert/patch.
 *
 * [etag] identifica a versao do recurso no servidor; viaja em If-Match para
 * deteccao de conflito. [status] vem "cancelled" para itens removidos em um
 * pull incremental (syncToken), tratado no mapeamento.
 */
@Serializable
data class GoogleEventDto(
    val id: String? = null,
    val etag: String? = null,
    val status: String? = null,
    val summary: String? = null,
    val description: String? = null,
    val location: String? = null,
    val start: EventDateTimeDto? = null,
    val end: EventDateTimeDto? = null,
)

/**
 * Instante de inicio/fim de um evento. A Calendar API usa campos mutuamente
 * exclusivos: [dateTime] (RFC3339 com offset) para eventos com hora, ou [date]
 * (yyyy-MM-dd) para eventos de dia inteiro. [timeZone] (id IANA) acompanha
 * [dateTime] quando presente.
 */
@Serializable
data class EventDateTimeDto(
    val date: String? = null,
    val dateTime: String? = null,
    val timeZone: String? = null,
)

/**
 * Resposta de events.list. [nextPageToken] pagina o resultado atual;
 * [nextSyncToken] (presente so na ultima pagina) e guardado para o proximo pull
 * incremental.
 */
@Serializable
data class EventListResponseDto(
    val items: List<GoogleEventDto> = emptyList(),
    val nextPageToken: String? = null,
    val nextSyncToken: String? = null,
)
