package com.deskhub.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.deskhub.app.domain.model.CalendarEvent
import com.deskhub.app.domain.model.SyncState
import java.time.Instant

@Entity(
    tableName = "events",
    indices = [
        Index("startAt"),
        Index(value = ["source", "externalId"], unique = true),
        Index("syncState"),
        Index("seriesId"),
    ],
)
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val description: String?,
    val startAt: Long,
    val endAt: Long,
    val timeZone: String,
    val isAllDay: Boolean,
    val location: String?,
    val source: String,
    val externalId: String?,
    val etag: String?,
    // Persistido como o nome do enum (TEXT). Evita um TypeConverter e mantem o
    // schema legivel em inspecoes do banco.
    val syncState: String,
    val updatedAt: Long,
    val lastSyncedAt: Long?,
    val seriesId: String? = null,
    val calendarId: String? = null,
) {
    fun toDomain(): CalendarEvent = CalendarEvent(
        id = id,
        title = title,
        description = description,
        startAt = Instant.ofEpochMilli(startAt),
        endAt = Instant.ofEpochMilli(endAt),
        timeZone = timeZone,
        isAllDay = isAllDay,
        location = location,
        source = source,
        externalId = externalId,
        etag = etag,
        syncState = runCatching { SyncState.valueOf(syncState) }.getOrDefault(SyncState.SYNCED),
        updatedAt = Instant.ofEpochMilli(updatedAt),
        lastSyncedAt = lastSyncedAt?.let(Instant::ofEpochMilli),
        seriesId = seriesId,
        calendarId = calendarId,
    )

    companion object {
        fun fromDomain(event: CalendarEvent): EventEntity = EventEntity(
            id = event.id,
            title = event.title,
            description = event.description,
            startAt = event.startAt.toEpochMilli(),
            endAt = event.endAt.toEpochMilli(),
            timeZone = event.timeZone,
            isAllDay = event.isAllDay,
            location = event.location,
            source = event.source,
            externalId = event.externalId,
            etag = event.etag,
            syncState = event.syncState.name,
            updatedAt = event.updatedAt.toEpochMilli(),
            lastSyncedAt = event.lastSyncedAt?.toEpochMilli(),
            seriesId = event.seriesId,
            calendarId = event.calendarId,
        )
    }
}
