package com.deskhub.app.domain.model

import java.time.Instant

/**
 * [source] identifies where the event came from: "local" for user-created events
 * and, in the future, "google" / "ics" etc. for synchronized ones. Keeping
 * [externalId] and [lastSyncedAt] on the model up front avoids a migration
 * when a real sync engine is introduced.
 */
data class CalendarEvent(
    val id: Long = 0L,
    val title: String,
    val description: String? = null,
    val startAt: Instant,
    val endAt: Instant,
    val location: String? = null,
    val source: String = "local",
    val externalId: String? = null,
    val lastSyncedAt: Instant? = null,
)
