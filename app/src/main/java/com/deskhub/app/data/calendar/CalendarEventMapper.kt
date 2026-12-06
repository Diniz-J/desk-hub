package com.deskhub.app.data.calendar

import com.deskhub.app.data.calendar.dto.EventDateTimeDto
import com.deskhub.app.data.calendar.dto.GoogleEventDto
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.SyncState
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Conversao entre o recurso Events do Google e o [CalendarEvent] do dominio.
 *
 * A Calendar API representa o tempo de duas formas mutuamente exclusivas:
 * [EventDateTimeDto.dateTime] (RFC3339 com offset) para eventos com hora, ou
 * [EventDateTimeDto.date] (yyyy-MM-dd) para dia inteiro. No dominio tudo vira
 * [Instant] + [CalendarEvent.timeZone] (id IANA) + [CalendarEvent.isAllDay],
 * preservando o fuso para reescrever corretamente no push.
 *
 * Para dia inteiro, o Google usa data de fim exclusiva; guardamos o Instant do
 * inicio do dia (no fuso do evento) sem alterar essa semantica.
 */

private val rfc3339 = DateTimeFormatter.ISO_OFFSET_DATE_TIME

/**
 * Status "cancelled" que a Calendar API devolve para itens removidos em um pull
 * incremental (syncToken). Util para o sync decidir excluir o par local.
 */
const val GOOGLE_STATUS_CANCELLED = "cancelled"

val GoogleEventDto.isCancelled: Boolean
    get() = status == GOOGLE_STATUS_CANCELLED

/**
 * Mapeia o evento do Google para o dominio. Resultado marcado como
 * [SyncState.SYNCED] (local e Google iguais neste ponto). [localId] preserva o
 * id da linha local quando ja existe o par; 0 cria uma nova.
 */
fun GoogleEventDto.toDomain(localId: Long = 0L): CalendarEvent {
    val allDay = start?.date != null
    val zone = resolveZone(start?.timeZone ?: end?.timeZone)
    return CalendarEvent(
        id = localId,
        title = summary.orEmpty(),
        description = description,
        startAt = start?.toInstant(zone, startOfDay = true) ?: Instant.EPOCH,
        endAt = end?.toInstant(zone, startOfDay = true) ?: Instant.EPOCH,
        timeZone = zone.id,
        isAllDay = allDay,
        location = location,
        source = CalendarEvent.SOURCE_GOOGLE,
        externalId = id,
        etag = etag,
        syncState = SyncState.SYNCED,
        lastSyncedAt = Instant.now(),
    )
}

/**
 * Mapeia o evento local para o corpo de insert/patch. Nao envia id nem etag no
 * corpo: o insert gera o id, e o patch usa o id na URL e o etag em If-Match.
 */
fun CalendarEvent.toGoogleBody(): GoogleEventDto = GoogleEventDto(
    summary = title,
    description = description,
    location = location,
    start = startAt.toEventDateTime(timeZone, isAllDay),
    end = endAt.toEventDateTime(timeZone, isAllDay),
)

private fun EventDateTimeDto.toInstant(zone: ZoneId, startOfDay: Boolean): Instant = when {
    dateTime != null -> OffsetDateTime.parse(dateTime, rfc3339).toInstant()
    date != null && startOfDay -> LocalDate.parse(date).atStartOfDay(zone).toInstant()
    else -> Instant.EPOCH
}

private fun Instant.toEventDateTime(timeZone: String, isAllDay: Boolean): EventDateTimeDto {
    val zone = resolveZone(timeZone)
    return if (isAllDay) {
        EventDateTimeDto(date = atZone(zone).toLocalDate().toString())
    } else {
        EventDateTimeDto(
            dateTime = atZone(zone).toOffsetDateTime().format(rfc3339),
            timeZone = zone.id,
        )
    }
}

/** Resolve um id IANA valido, caindo para o fuso do sistema quando ausente ou invalido. */
private fun resolveZone(timeZone: String?): ZoneId =
    timeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
