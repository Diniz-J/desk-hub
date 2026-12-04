package com.deskhub.app.domain.model

import java.time.Instant

data class Task(
    val id: Long = 0L,
    val title: String,
    val description: String? = null,
    val dueDate: Instant? = null,
    val isCompleted: Boolean = false,
    val createdAt: Instant,
    val updatedAt: Instant,
)
