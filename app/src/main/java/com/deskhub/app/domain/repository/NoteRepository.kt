package com.deskhub.app.domain.repository

import com.deskhub.app.domain.model.Note
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

interface NoteRepository {
    fun observeAll(): Flow<List<Note>>
    fun observeForDate(date: LocalDate): Flow<List<Note>>
    suspend fun upsert(note: Note): Long
    suspend fun delete(id: Long)
}
