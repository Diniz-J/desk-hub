package com.deskhub.app.core.util

import com.deskhub.app.domain.model.RecurrenceFrequency
import com.deskhub.app.domain.model.RecurrenceRule
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class RecurrenceExpanderTest {

    // 2026-12-07 e uma segunda-feira (ancora das series semanais abaixo).
    private val monday = LocalDate.of(2026, 12, 7)

    @Test
    fun daily_includes_every_day_in_range() {
        val rule = RecurrenceRule(RecurrenceFrequency.DAILY, until = LocalDate.of(2026, 12, 11))
        assertEquals(
            (7..11).map { LocalDate.of(2026, 12, it) },
            RecurrenceExpander.expand(monday, rule),
        )
    }

    @Test
    fun weekdays_skips_the_weekend() {
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)
        val rule = RecurrenceRule(RecurrenceFrequency.WEEKDAYS, until = LocalDate.of(2026, 12, 13))
        // seg..sex (7..11); sab 12 e dom 13 ficam de fora.
        assertEquals(
            (7..11).map { LocalDate.of(2026, 12, it) },
            RecurrenceExpander.expand(monday, rule),
        )
    }

    @Test
    fun weekly_uses_selected_weekdays() {
        val rule = RecurrenceRule(
            RecurrenceFrequency.WEEKLY,
            weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
            until = LocalDate.of(2026, 12, 18),
        )
        assertEquals(
            listOf(7, 9, 11, 14, 16, 18).map { LocalDate.of(2026, 12, it) },
            RecurrenceExpander.expand(monday, rule),
        )
    }

    @Test
    fun weekly_without_days_falls_back_to_anchor_weekday() {
        val rule = RecurrenceRule(RecurrenceFrequency.WEEKLY, until = LocalDate.of(2026, 12, 28))
        assertEquals(
            listOf(7, 14, 21, 28).map { LocalDate.of(2026, 12, it) },
            RecurrenceExpander.expand(monday, rule),
        )
    }

    @Test
    fun weekly_always_includes_the_anchor_even_if_not_in_days() {
        val rule = RecurrenceRule(
            RecurrenceFrequency.WEEKLY,
            weekdays = setOf(DayOfWeek.TUESDAY),
            until = LocalDate.of(2026, 12, 15),
        )
        // ancora seg 7 + tercas 8 e 15.
        assertEquals(
            listOf(7, 8, 15).map { LocalDate.of(2026, 12, it) },
            RecurrenceExpander.expand(monday, rule),
        )
    }

    @Test
    fun monthly_skips_months_without_the_day() {
        val start = LocalDate.of(2027, 1, 31)
        val rule = RecurrenceRule(RecurrenceFrequency.MONTHLY, until = LocalDate.of(2027, 4, 30))
        // jan 31; fev sem 31 (pula); mar 31; abr sem 31 (pula).
        assertEquals(
            listOf(LocalDate.of(2027, 1, 31), LocalDate.of(2027, 3, 31)),
            RecurrenceExpander.expand(start, rule),
        )
    }

    @Test
    fun until_before_start_yields_only_the_anchor() {
        val rule = RecurrenceRule(RecurrenceFrequency.DAILY, until = LocalDate.of(2026, 12, 1))
        assertEquals(listOf(monday), RecurrenceExpander.expand(monday, rule))
    }

    @Test
    fun caps_at_max_occurrences() {
        val start = LocalDate.of(2026, 1, 1)
        val rule = RecurrenceRule(RecurrenceFrequency.DAILY, until = start.plusYears(5))
        assertEquals(RecurrenceExpander.MAX_OCCURRENCES, RecurrenceExpander.expand(start, rule).size)
    }
}
