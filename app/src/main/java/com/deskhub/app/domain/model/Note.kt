package com.deskhub.app.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * A quick note. Title is optional so this can stay a frictionless post-it.
 * [associatedDate] is set when the user ties a note to a particular day.
 */
data class Note(
    val id: Long = 0L,
    val title: String? = null,
    val content: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val associatedDate: LocalDate? = null,
)
