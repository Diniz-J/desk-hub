package com.deskhub.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.deskhub.app.domain.model.Note
import java.time.Instant
import java.time.LocalDate

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String?,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
    val associatedDate: String?,
) {
    fun toDomain(): Note = Note(
        id = id,
        title = title,
        content = content,
        createdAt = Instant.ofEpochMilli(createdAt),
        updatedAt = Instant.ofEpochMilli(updatedAt),
        associatedDate = associatedDate?.let { LocalDate.parse(it) },
    )

    companion object {
        fun fromDomain(note: Note): NoteEntity = NoteEntity(
            id = note.id,
            title = note.title,
            content = note.content,
            createdAt = note.createdAt.toEpochMilli(),
            updatedAt = note.updatedAt.toEpochMilli(),
            associatedDate = note.associatedDate?.toString(),
        )
    }
}
