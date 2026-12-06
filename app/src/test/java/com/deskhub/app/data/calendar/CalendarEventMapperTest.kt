package com.deskhub.app.data.calendar

import com.deskhub.app.data.calendar.dto.EventDateTimeDto
import com.deskhub.app.data.calendar.dto.GoogleEventDto
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.SyncState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Round-trip e casos de borda do mapeamento Google <-> CalendarEvent: evento
 * com hora (dateTime + offset) e de dia inteiro (date exclusivo), preservando
 * fuso, etag e flags.
 */
class CalendarEventMapperTest {

    @Test
    fun `evento com hora vira dominio preservando instante, fuso e metadados`() {
        val dto = GoogleEventDto(
            id = "abc123",
            etag = "\"etag-1\"",
            summary = "Reuniao",
            description = "pauta",
            location = "sala 2",
            start = EventDateTimeDto(dateTime = "2026-12-06T10:00:00-03:00", timeZone = "America/Sao_Paulo"),
            end = EventDateTimeDto(dateTime = "2026-12-06T11:00:00-03:00", timeZone = "America/Sao_Paulo"),
        )

        val event = dto.toDomain()

        assertEquals("abc123", event.externalId)
        assertEquals("\"etag-1\"", event.etag)
        assertEquals("Reuniao", event.title)
        assertEquals(CalendarEvent.SOURCE_GOOGLE, event.source)
        assertEquals(SyncState.SYNCED, event.syncState)
        assertEquals("America/Sao_Paulo", event.timeZone)
        assertFalse(event.isAllDay)
        // 10:00 -03:00 == 13:00 UTC
        assertEquals(Instant.parse("2026-12-06T13:00:00Z"), event.startAt)
        assertEquals(Instant.parse("2026-12-06T14:00:00Z"), event.endAt)
    }

    @Test
    fun `evento de dia inteiro usa date e marca isAllDay`() {
        val dto = GoogleEventDto(
            id = "allday1",
            summary = "Feriado",
            start = EventDateTimeDto(date = "2026-12-25", timeZone = "America/Sao_Paulo"),
            end = EventDateTimeDto(date = "2026-12-26", timeZone = "America/Sao_Paulo"),
        )

        val event = dto.toDomain()

        assertTrue(event.isAllDay)
        val zone = ZoneId.of("America/Sao_Paulo")
        assertEquals(LocalDate.of(2026, 12, 25).atStartOfDay(zone).toInstant(), event.startAt)
        assertEquals(LocalDate.of(2026, 12, 26).atStartOfDay(zone).toInstant(), event.endAt)
    }

    @Test
    fun `round-trip com hora reconstroi o corpo do Google equivalente`() {
        val original = GoogleEventDto(
            id = "x",
            summary = "Call",
            start = EventDateTimeDto(dateTime = "2026-12-06T10:00:00-03:00", timeZone = "America/Sao_Paulo"),
            end = EventDateTimeDto(dateTime = "2026-12-06T11:30:00-03:00", timeZone = "America/Sao_Paulo"),
        )

        val body = original.toDomain().toGoogleBody()

        assertEquals("Call", body.summary)
        assertEquals("America/Sao_Paulo", body.start?.timeZone)
        assertNull(body.start?.date)
        // Mesmo instante, reescrito no offset do fuso (-03:00).
        assertEquals("2026-12-06T10:00:00-03:00", body.start?.dateTime)
        assertEquals("2026-12-06T11:30:00-03:00", body.end?.dateTime)
    }

    @Test
    fun `round-trip de dia inteiro preserva as datas`() {
        val original = GoogleEventDto(
            id = "y",
            summary = "Viagem",
            start = EventDateTimeDto(date = "2026-12-20", timeZone = "America/Sao_Paulo"),
            end = EventDateTimeDto(date = "2026-12-23", timeZone = "America/Sao_Paulo"),
        )

        val body = original.toDomain().toGoogleBody()

        assertEquals("2026-12-20", body.start?.date)
        assertEquals("2026-12-23", body.end?.date)
        assertNull(body.start?.dateTime)
    }

    @Test
    fun `status cancelled e detectado`() {
        val dto = GoogleEventDto(id = "z", status = "cancelled")
        assertTrue(dto.isCancelled)
        assertFalse(GoogleEventDto(id = "z", status = "confirmed").isCancelled)
    }

    @Test
    fun `dateTime em UTC (Z) e interpretado corretamente`() {
        val dto = GoogleEventDto(
            id = "utc",
            start = EventDateTimeDto(dateTime = "2026-12-06T13:00:00Z"),
            end = EventDateTimeDto(dateTime = "2026-12-06T14:00:00Z"),
        )

        val event = dto.toDomain()

        assertEquals(Instant.parse("2026-12-06T13:00:00Z"), event.startAt)
    }

    @Test
    fun `fuso invalido ou ausente cai para o fuso do sistema`() {
        val dto = GoogleEventDto(
            id = "noTz",
            start = EventDateTimeDto(dateTime = "2026-12-06T10:00:00-03:00"),
            end = EventDateTimeDto(dateTime = "2026-12-06T11:00:00-03:00"),
        )

        val event = dto.toDomain()

        // Sem timeZone no DTO, o dominio usa o fuso do sistema (id valido),
        // mas o instante permanece o do offset recebido.
        assertEquals(ZoneId.systemDefault().id, event.timeZone)
        assertEquals(Instant.parse("2026-12-06T13:00:00Z"), event.startAt)
    }

    @Test
    fun `summary ausente vira titulo vazio`() {
        val dto = GoogleEventDto(
            id = "noTitle",
            start = EventDateTimeDto(dateTime = "2026-12-06T10:00:00-03:00"),
            end = EventDateTimeDto(dateTime = "2026-12-06T11:00:00-03:00"),
        )

        assertEquals("", dto.toDomain().title)
    }
}
