package com.deskhub.app.core.util

import java.time.LocalTime

/**
 * Centralizes the day/night schedule logic so screens and ViewModels do not
 * duplicate the rule. Keeping this standalone leaves room for a future
 * sunset-based schedule or a manual override without churning the UI layer.
 */
object ThemeSchedule {
    const val DEFAULT_NIGHT_START_HOUR = 18
    const val DEFAULT_DAY_START_HOUR = 6

    /**
     * @param nightStartHour the hour (0-23) at which night theme takes over
     * @param dayStartHour the hour (0-23) at which day theme resumes
     */
    fun isNight(
        now: LocalTime = LocalTime.now(),
        nightStartHour: Int = DEFAULT_NIGHT_START_HOUR,
        dayStartHour: Int = DEFAULT_DAY_START_HOUR,
    ): Boolean {
        val hour = now.hour
        return if (nightStartHour > dayStartHour) {
            hour >= nightStartHour || hour < dayStartHour
        } else {
            // Degenerate configuration: assume daytime always.
            false
        }
    }
}
