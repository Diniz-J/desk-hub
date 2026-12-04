package com.deskhub.app.domain.repository

import com.deskhub.app.domain.model.CalendarEvent
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface EventRepository {
    fun observeAll(): Flow<List<CalendarEvent>>
    fun observeUpcoming(from: Instant): Flow<List<CalendarEvent>>
    suspend fun upsert(event: CalendarEvent): Long
    suspend fun delete(id: Long)
}
