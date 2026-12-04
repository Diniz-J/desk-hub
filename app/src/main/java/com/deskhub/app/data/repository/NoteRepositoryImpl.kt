package com.deskhub.app.data.repository

import com.deskhub.app.data.local.dao.NoteDao
import com.deskhub.app.data.local.entity.NoteEntity
import com.deskhub.app.domain.model.Note
import com.deskhub.app.domain.repository.NoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

class NoteRepositoryImpl(private val dao: NoteDao) : NoteRepository {
    override fun observeAll(): Flow<List<Note>> =
        dao.observeAll().map { rows -> rows.map(NoteEntity::toDomain) }

    override fun observeForDate(date: LocalDate): Flow<List<Note>> =
        dao.observeForDate(date.toString()).map { rows -> rows.map(NoteEntity::toDomain) }

    override suspend fun upsert(note: Note): Long =
        dao.upsert(NoteEntity.fromDomain(note))

    override suspend fun delete(id: Long) = dao.delete(id)
}
