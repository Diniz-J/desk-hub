package com.deskhub.app.data.calendar

import com.deskhub.app.data.calendar.dto.EventListResponseDto
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.SyncState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Tolerancia dos DTOs a uma resposta real de events.list: campos desconhecidos
 * ignorados, evento com hora e de dia inteiro, item cancelado (pull incremental)
 * e o nextSyncToken. Usa o mesmo Json do app (ignoreUnknownKeys).
 */
class CalendarPayloadToleranceTest {

    private val json = Json { ignoreUnknownKeys = true }

    // Payload com o formato real da API (com campos que os DTOs nao mapeiam) e
    // tres itens: com hora, dia inteiro e cancelado.
    private val payload = """
        {
          "kind": "calendar#events",
          "etag": "\"list-etag\"",
          "summary": "diniz@example.com",
          "updated": "2026-12-06T12:00:00.000Z",
          "timeZone": "America/Sao_Paulo",
          "accessRole": "owner",
          "defaultReminders": [],
          "nextSyncToken": "SYNC_TOKEN_123",
          "items": [
            {
              "kind": "calendar#event",
              "etag": "\"e-timed\"",
              "id": "evt_timed",
              "status": "confirmed",
              "htmlLink": "https://www.google.com/calendar/event?eid=abc",
              "created": "2026-12-01T10:00:00.000Z",
              "updated": "2026-12-05T10:00:00.000Z",
              "summary": "Reuniao de equipe",
              "description": "Alinhamento semanal",
              "location": "Sala 2",
              "creator": { "email": "diniz@example.com", "self": true },
              "organizer": { "email": "diniz@example.com", "self": true },
              "start": { "dateTime": "2026-12-10T09:00:00-03:00", "timeZone": "America/Sao_Paulo" },
              "end": { "dateTime": "2026-12-10T10:00:00-03:00", "timeZone": "America/Sao_Paulo" },
              "iCalUID": "evt_timed@google.com",
              "sequence": 0,
              "reminders": { "useDefault": true }
            },
            {
              "kind": "calendar#event",
              "etag": "\"e-allday\"",
              "id": "evt_allday",
              "status": "confirmed",
              "summary": "Feriado",
              "start": { "date": "2026-12-25" },
              "end": { "date": "2026-12-26" },
              "transparency": "transparent"
            },
            {
              "kind": "calendar#event",
              "etag": "\"e-cancel\"",
              "id": "evt_cancelled",
              "status": "cancelled"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `desserializa a resposta completa ignorando campos desconhecidos`() {
        val response = json.decodeFromString<EventListResponseDto>(payload)

        assertEquals("SYNC_TOKEN_123", response.nextSyncToken)
        assertNull(response.nextPageToken)
        assertEquals(3, response.items.size)
    }

    @Test
    fun `evento com hora mapeia para o dominio com o instante correto`() {
        val response = json.decodeFromString<EventListResponseDto>(payload)
        val timed = response.items.first { it.id == "evt_timed" }

        val event = timed.toDomain()

        assertEquals("Reuniao de equipe", event.title)
        assertEquals("Sala 2", event.location)
        assertFalse(event.isAllDay)
        assertEquals(CalendarEvent.SOURCE_GOOGLE, event.source)
        assertEquals(SyncState.SYNCED, event.syncState)
        // 09:00 -03:00 == 12:00 UTC
        assertEquals(Instant.parse("2026-12-10T12:00:00Z"), event.startAt)
    }

    @Test
    fun `evento de dia inteiro e detectado`() {
        val response = json.decodeFromString<EventListResponseDto>(payload)
        val allDay = response.items.first { it.id == "evt_allday" }

        assertTrue(allDay.toDomain().isAllDay)
    }

    @Test
    fun `item cancelado e sinalizado para exclusao no pull`() {
        val response = json.decodeFromString<EventListResponseDto>(payload)
        val cancelled = response.items.first { it.id == "evt_cancelled" }

        assertTrue(cancelled.isCancelled)
    }
}
