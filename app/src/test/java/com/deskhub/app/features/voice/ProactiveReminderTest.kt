package com.deskhub.app.features.voice

import com.deskhub.app.domain.model.CalendarEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class ProactiveReminderTest {

    // 12:00 UTC: fora do silencio noturno (21h-6h).
    private val now = Instant.parse("2026-12-09T12:00:00Z")
    private val zone = ZoneOffset.UTC

    private fun event(id: Long, startAt: Instant, allDay: Boolean = false) = CalendarEvent(
        id = id,
        title = "Reuniao",
        startAt = startAt,
        endAt = startAt.plusSeconds(3600),
        isAllDay = allDay,
    )

    private suspend fun collectSpoken(
        events: List<CalendarEvent>,
        enabled: Boolean = true,
        idle: Boolean = true,
        clock: Instant = now,
        ticker: Flow<Unit> = flowOf(Unit),
    ): List<String> {
        val spoken = mutableListOf<String>()
        ProactiveReminder(
            upcomingEvents = flowOf(events),
            enabled = flowOf(enabled),
            speak = { spoken += it },
            isIdle = { idle },
            clock = { clock },
            zone = zone,
            ticker = ticker,
        ).run()
        return spoken
    }

    @Test fun `fala um lembrete para evento dentro da janela`() = runTest {
        val spoken = collectSpoken(listOf(event(1, now.plusSeconds(10 * 60))))
        assertEquals(1, spoken.size)
        assertTrue(spoken.first().contains("10 minutos"))
    }

    @Test fun `nao fala quando o lembrete esta desligado`() = runTest {
        assertTrue(collectSpoken(listOf(event(1, now.plusSeconds(10 * 60))), enabled = false).isEmpty())
    }

    @Test fun `nao fala quando o assistente nao esta ocioso`() = runTest {
        assertTrue(collectSpoken(listOf(event(1, now.plusSeconds(10 * 60))), idle = false).isEmpty())
    }

    @Test fun `nao fala na janela de silencio noturno`() = runTest {
        // 22:30 UTC cai no silencio (>= 21h).
        val night = Instant.parse("2026-12-09T22:30:00Z")
        assertTrue(collectSpoken(listOf(event(1, night.plusSeconds(10 * 60))), clock = night).isEmpty())
    }

    @Test fun `ignora evento de dia inteiro`() = runTest {
        assertTrue(collectSpoken(listOf(event(1, now.plusSeconds(10 * 60), allDay = true))).isEmpty())
    }

    @Test fun `ignora evento fora da janela de antecedencia`() = runTest {
        // 40 min > janela de 15 min.
        assertTrue(collectSpoken(listOf(event(1, now.plusSeconds(40 * 60)))).isEmpty())
    }

    @Test fun `fala cada evento uma unica vez`() = runTest {
        // Dois ticks sobre o mesmo evento: so o primeiro fala.
        val spoken = collectSpoken(
            listOf(event(1, now.plusSeconds(10 * 60))),
            ticker = flowOf(Unit, Unit),
        )
        assertEquals(1, spoken.size)
    }
}
