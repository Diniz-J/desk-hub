package com.deskhub.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.deskhub.app.data.local.entity.NoteEmbeddingEntity

@Dao
interface NoteEmbeddingDao {
    @Upsert
    suspend fun upsert(embedding: NoteEmbeddingEntity)

    /** Todos os embeddings, para a busca semantica comparar a query com cada um. */
    @Query("SELECT * FROM note_embedding")
    suspend fun getAll(): List<NoteEmbeddingEntity>

    /** noteId -> updatedAt do embedding ja gravado, para o indexador detectar o que falta ou defasou. */
    @Query("SELECT noteId, noteUpdatedAt FROM note_embedding")
    suspend fun getIndexState(): List<IndexedNote>

    @Query("DELETE FROM note_embedding WHERE noteId = :noteId")
    suspend fun deleteByNoteId(noteId: Long)

    /** Remove embeddings orfaos (notas que nao existem mais). */
    @Query("DELETE FROM note_embedding WHERE noteId NOT IN (SELECT id FROM notes)")
    suspend fun deleteOrphans()

    data class IndexedNote(val noteId: Long, val noteUpdatedAt: Long)
}
