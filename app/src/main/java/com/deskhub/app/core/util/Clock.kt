package com.deskhub.app.core.util

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Offline-first clock. Uses only the Android system clock — the home screen
 * never has to wait on a network response to render the time.
 */
object DeskHubClock {
    fun now(): ZonedDateTime = ZonedDateTime.ofInstant(Instant.now(), ZoneId.systemDefault())

    fun localNow(): LocalDateTime = LocalDateTime.now()

    /** Emits a fresh [ZonedDateTime] once per second, aligned to the next wall-clock second. */
    fun tick(): Flow<ZonedDateTime> = flow {
        while (true) {
            val now = now()
            emit(now)
            val millisUntilNextSecond = 1000 - (System.currentTimeMillis() % 1000)
            delay(millisUntilNextSecond)
        }
    }
}
