package com.deskhub.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.deskhub.app.domain.model.Calendar

/**
 * Calendario do Google conhecido pela conta. A linha guarda a escolha do usuario
 * ([selected]) de sincronizar ou nao, persistida entre sessoes.
 */
@Entity(tableName = "calendars")
data class CalendarEntity(
    @PrimaryKey val id: String,
    val summary: String,
    val colorHex: String?,
    val accessRole: String,
    val selected: Boolean,
) {
    fun toDomain(): Calendar = Calendar(
        id = id,
        summary = summary,
        colorHex = colorHex,
        accessRole = accessRole,
        selected = selected,
    )

    companion object {
        fun fromDomain(calendar: Calendar): CalendarEntity = CalendarEntity(
            id = calendar.id,
            summary = calendar.summary,
            colorHex = calendar.colorHex,
            accessRole = calendar.accessRole,
            selected = calendar.selected,
        )
    }
}
