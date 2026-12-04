package com.deskhub.app.data.repository

import com.deskhub.app.data.local.dao.EventDao
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.repository.EventRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

class EventRepositoryImpl(private val dao: EventDao) : EventRepository {
    override fun observeAll(): Flow<List<CalendarEvent>> =
        dao.observeAll().map { rows -> rows.map(EventEntity::toDomain) }

    override fun observeUpcoming(from: Instant): Flow<List<CalendarEvent>> =
        dao.observeUpcoming(from.toEpochMilli()).map { rows -> rows.map(EventEntity::toDomain) }

    override suspend fun upsert(event: CalendarEvent): Long =
        dao.upsert(EventEntity.fromDomain(event))

    override suspend fun delete(id: Long) = dao.delete(id)
}
