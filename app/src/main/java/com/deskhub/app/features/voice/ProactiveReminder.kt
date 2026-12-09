package com.deskhub.app.features.voice

import com.deskhub.app.domain.model.CalendarEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Lembrete falado: quando um evento proximo entra na janela de antecedencia
 * ([LEAD]), fala uma vez por evento. E iniciativa de fala — nao responde a
 * comandos.
 *
 * Guardas: so com [enabled] ligado, so quando o assistente esta ocioso
 * ([isIdle]) para nao atropelar uma conversa, e nunca na janela de silencio
 * noturno ([QUIET_START]-[QUIET_END]). Eventos de dia inteiro sao ignorados
 * (nao ha "15 min antes" util). Cada evento e anunciado uma unica vez.
 *
 * Tudo que depende de ambiente (relogio, fuso, ticker e a propria fala) e
 * injetado, entao o fluxo roda e se testa em JVM, sem Android.
 */
class ProactiveReminder(
    private val upcomingEvents: Flow<List<CalendarEvent>>,
    private val enabled: Flow<Boolean>,
    private val speak: suspend (String) -> Unit,
    private val isIdle: () -> Boolean,
    private val clock: () -> Instant = { Instant.now() },
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val ticker: Flow<Unit> = minuteTicker(),
) {
    // Eventos ja anunciados, para nao repetir a cada passada.
    private val announced = mutableSetOf<Long>()

    suspend fun run() {
        combine(enabled, upcomingEvents, ticker) { on, events, _ -> on to events }
            .collect { (on, events) ->
                val now = clock()
                // Esquece o que ja passou, para o conjunto nao crescer sem limite.
                announced.retainAll(events.mapNotNull { e -> e.id.takeIf { e.startAt.isAfter(now) } }.toSet())
                if (!on || !isIdle() || inQuietHours(now)) return@collect
                val due = events.firstOrNull { it.isDue(now) } ?: return@collect
                announced += due.id
                // Falha de TTS nunca derruba o loop: proximo evento segue normal.
                runCatching { speak(reminderText(due, now)) }
            }
    }

    private fun CalendarEvent.isDue(now: Instant): Boolean {
        if (isAllDay || id in announced) return false
        val delta = Duration.between(now, startAt)
        return !delta.isNegative && !delta.isZero && delta <= LEAD
    }

    // Janela de silencio que cruza a meia-noite: hora >= inicio OU < fim.
    private fun inQuietHours(now: Instant): Boolean {
        val t = now.atZone(zone).toLocalTime()
        return t >= QUIET_START || t < QUIET_END
    }

    private fun reminderText(event: CalendarEvent, now: Instant): String {
        val minutes = Duration.between(now, event.startAt).toMinutes().coerceAtLeast(1)
        val unit = if (minutes == 1L) "minuto" else "minutos"
        return "Lembrete: ${event.title} comeca em $minutes $unit."
    }

    companion object {
        /** Antecedencia com que o lembrete e falado. */
        val LEAD: Duration = Duration.ofMinutes(15)
        /** Inicio do silencio noturno (sem iniciativa de fala). */
        val QUIET_START: LocalTime = LocalTime.of(21, 0)
        /** Fim do silencio noturno. */
        val QUIET_END: LocalTime = LocalTime.of(6, 0)
    }
}

// Emite uma vez ja e depois a cada minuto, para o lembrete reavaliar a janela
// sem depender de o usuario mexer em nada.
private fun minuteTicker(): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(60_000L)
    }
}
