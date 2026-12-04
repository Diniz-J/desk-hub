package com.deskhub.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.deskhub.app.domain.model.CalendarEvent
import java.time.Instant

@Entity(
    tableName = "events",
    indices = [Index("startAt"), Index(value = ["source", "externalId"], unique = true)],
)
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val description: String?,
    val startAt: Long,
    val endAt: Long,
    val location: String?,
    val source: String,
    val externalId: String?,
    val lastSyncedAt: Long?,
) {
    fun toDomain(): CalendarEvent = CalendarEvent(
        id = id,
        title = title,
        description = description,
        startAt = Instant.ofEpochMilli(startAt),
        endAt = Instant.ofEpochMilli(endAt),
        location = location,
        source = source,
        externalId = externalId,
        lastSyncedAt = lastSyncedAt?.let(Instant::ofEpochMilli),
    )

    companion object {
        fun fromDomain(event: CalendarEvent): EventEntity = EventEntity(
            id = event.id,
            title = event.title,
            description = event.description,
            startAt = event.startAt.toEpochMilli(),
            endAt = event.endAt.toEpochMilli(),
            location = event.location,
            source = event.source,
            externalId = event.externalId,
            lastSyncedAt = event.lastSyncedAt?.toEpochMilli(),
        )
    }
}
