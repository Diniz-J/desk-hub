package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.local.dao.NoteEmbeddingDao
import com.deskhub.app.data.local.entity.NoteEmbeddingEntity

/** Embedder de teste: delega a [fn], que pode devolver null para simular "nao pronto". */
class FakeEmbedder(private val fn: (String) -> FloatArray?) : Embedder {
    override suspend fun embed(text: String): FloatArray? = fn(text)
}

/** DAO de embeddings em memoria. [deleteOrphans] e no-op: o fake nao ve a tabela de notas. */
class InMemoryNoteEmbeddingDao : NoteEmbeddingDao {
    val store = linkedMapOf<Long, NoteEmbeddingEntity>()

    override suspend fun upsert(embedding: NoteEmbeddingEntity) {
        store[embedding.noteId] = embedding
    }

    override suspend fun getAll(): List<NoteEmbeddingEntity> = store.values.toList()

    override suspend fun getIndexState(): List<NoteEmbeddingDao.IndexedNote> =
        store.values.map { NoteEmbeddingDao.IndexedNote(it.noteId, it.noteUpdatedAt) }

    override suspend fun deleteByNoteId(noteId: Long) {
        store.remove(noteId)
    }

    override suspend fun deleteOrphans() = Unit
}
