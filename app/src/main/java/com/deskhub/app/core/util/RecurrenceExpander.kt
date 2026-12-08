package com.deskhub.app.core.util

import com.deskhub.app.domain.model.RecurrenceFrequency
import com.deskhub.app.domain.model.RecurrenceRule
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Expande uma [RecurrenceRule] nas datas de inicio de cada ocorrencia, da
 * ancora [start] ate [RecurrenceRule.until] (inclusiva). Puro e deterministico,
 * entao testavel em JVM. [MAX_OCCURRENCES] limita o resultado como rede de
 * seguranca contra uma janela grande demais (o Scope A materializa uma linha
 * por ocorrencia). A ancora esta sempre presente, mesmo que seu dia nao case
 * com [RecurrenceRule.weekdays].
 */
object RecurrenceExpander {
    const val MAX_OCCURRENCES = 366

    private val WEEKDAY_SET = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    )

    fun expand(start: LocalDate, rule: RecurrenceRule): List<LocalDate> {
        // Fim invalido (antes da ancora): a serie degenera para o unico evento.
        if (rule.until.isBefore(start)) return listOf(start)
        return when (rule.frequency) {
            RecurrenceFrequency.DAILY -> daily(start, rule.until)
            RecurrenceFrequency.WEEKDAYS -> weekly(start, rule.until, WEEKDAY_SET)
            RecurrenceFrequency.WEEKLY -> weekly(start, rule.until, rule.weekdays.ifEmpty { setOf(start.dayOfWeek) })
            RecurrenceFrequency.MONTHLY -> monthly(start, rule.until)
        }
    }

    private fun daily(start: LocalDate, until: LocalDate): List<LocalDate> {
        val out = ArrayList<LocalDate>()
        var d = start
        while (!d.isAfter(until) && out.size < MAX_OCCURRENCES) {
            out += d
            d = d.plusDays(1)
        }
        return out
    }

    // Toda data em [start, until] cujo dia da semana esta em [days], com a ancora
    // sempre incluida. sortedSetOf garante ordem e unicidade.
    private fun weekly(start: LocalDate, until: LocalDate, days: Set<DayOfWeek>): List<LocalDate> {
        val out = sortedSetOf(start)
        var d = start
        while (!d.isAfter(until) && out.size < MAX_OCCURRENCES) {
            if (d.dayOfWeek in days) out += d
            d = d.plusDays(1)
        }
        return out.toList()
    }

    // Mesmo dia do mes da ancora, mes a mes. Meses sem o dia (ex.: dia 31 em
    // fevereiro) sao pulados, nao deslocados.
    private fun monthly(start: LocalDate, until: LocalDate): List<LocalDate> {
        val out = ArrayList<LocalDate>()
        val dayOfMonth = start.dayOfMonth
        var month = start.withDayOfMonth(1)
        while (!month.isAfter(until) && out.size < MAX_OCCURRENCES) {
            if (dayOfMonth <= month.lengthOfMonth()) {
                val occurrence = month.withDayOfMonth(dayOfMonth)
                if (!occurrence.isBefore(start) && !occurrence.isAfter(until)) out += occurrence
            }
            month = month.plusMonths(1)
        }
        return out
    }
}
