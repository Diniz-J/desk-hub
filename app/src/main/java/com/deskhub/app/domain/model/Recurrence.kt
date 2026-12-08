package com.deskhub.app.domain.model

import java.time.DayOfWeek
import java.time.LocalDate

/** Padrao de repeticao escolhido no compositor para um evento recorrente. */
enum class RecurrenceFrequency { DAILY, WEEKDAYS, WEEKLY, MONTHLY }

/**
 * Regra de recorrencia do MVP: uma [frequency] mais um fim obrigatorio [until]
 * (data-ate, inclusiva). [WEEKLY] usa [weekdays] (vazio = o dia da semana da
 * ancora). No Scope A as ocorrencias sao materializadas na criacao, entao a
 * regra so orienta a expansao local; nao viaja para o Google.
 */
data class RecurrenceRule(
    val frequency: RecurrenceFrequency,
    val weekdays: Set<DayOfWeek> = emptySet(),
    val until: LocalDate,
)
