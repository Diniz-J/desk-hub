package com.deskhub.app.core.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class ThemeScheduleTest {

    @Test fun `midday is day`() {
        assertFalse(ThemeSchedule.isNight(now = LocalTime.of(12, 0)))
    }

    @Test fun `evening is night at default schedule`() {
        assertTrue(ThemeSchedule.isNight(now = LocalTime.of(22, 0)))
    }

    @Test fun `wee hours are night at default schedule`() {
        assertTrue(ThemeSchedule.isNight(now = LocalTime.of(2, 30)))
    }

    @Test fun `six AM flips to day`() {
        assertFalse(ThemeSchedule.isNight(now = LocalTime.of(6, 0)))
    }

    @Test fun `eighteen hundred flips to night`() {
        assertTrue(ThemeSchedule.isNight(now = LocalTime.of(18, 0)))
    }

    @Test fun `custom schedule honours the configured hours`() {
        val now = LocalTime.of(20, 0)
        assertFalse(ThemeSchedule.isNight(now = now, nightStartHour = 21, dayStartHour = 7))
        assertTrue(ThemeSchedule.isNight(now = now, nightStartHour = 19, dayStartHour = 7))
    }
}
