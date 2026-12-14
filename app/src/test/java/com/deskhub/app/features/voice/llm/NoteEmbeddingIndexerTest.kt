package com.deskhub.app.features.voice.llm

import com.deskhub.app.domain.model.Note
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class NoteEmbeddingIndexerTest {

    @Test
    fun `indexa nota nova`() = runTest {
        val dao = InMemoryNoteEmbeddingDao()
        val indexer = indexer(dao) { floatArrayOf(1f, 0f) }
        val pending = indexer.reconcile(listOf(note(1, "oi", updated = 10)))
        assertEquals(0, pending)
        assertEquals(setOf(1L), dao.store.keys)
        assertEquals(10L, dao.store[1]!!.noteUpdatedAt)
    }

    @Test
    fun `nao reembute nota ja indexada e inalterada`() = runTest {
        val dao = InMemoryNoteEmbeddingDao()
        var calls = 0
        val indexer = indexer(dao) { calls++; floatArrayOf(1f, 0f) }
        val notes = listOf(note(1, "oi", updated = 10))
        indexer.reconcile(notes)
        indexer.reconcile(notes) // mesma nota, mesmo updatedAt
        assertEquals(1, calls)
    }

    @Test
    fun `reembute quando a nota muda`() = runTest {
        val dao = InMemoryNoteEmbeddingDao()
        var calls = 0
        val indexer = indexer(dao) { calls++; floatArrayOf(1f, 0f) }
        indexer.reconcile(listOf(note(1, "oi", updated = 10)))
        indexer.reconcile(listOf(note(1, "oi editada", updated = 20)))
        assertEquals(2, calls)
        assertEquals(20L, dao.store[1]!!.noteUpdatedAt)
    }

    @Test
    fun `modelo nao pronto deixa pendente e nao grava`() = runTest {
        val dao = InMemoryNoteEmbeddingDao()
        val indexer = indexer(dao) { null } // embedder nao pronto
        val pending = indexer.reconcile(listOf(note(1, "oi", updated = 10)))
        assertEquals(1, pending)
        assertTrue(dao.store.isEmpty())
    }

    @Test
    fun `nota sem texto nao conta como pendente`() = runTest {
        val dao = InMemoryNoteEmbeddingDao()
        val indexer = indexer(dao) { null }
        val pending = indexer.reconcile(listOf(note(1, title = null, content = "   ", updated = 10)))
        assertEquals(0, pending)
        assertTrue(dao.store.isEmpty())
    }

    private fun indexer(dao: InMemoryNoteEmbeddingDao, fn: (String) -> FloatArray?) =
        NoteEmbeddingIndexer(
            notes = emptyFlow(), // reconcile e chamado direto; o Flow nao e exercitado aqui
            dao = dao,
            embedder = FakeEmbedder(fn),
            scope = CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
        )

    private fun note(id: Long, content: String, updated: Long, title: String? = null) = Note(
        id = id,
        title = title,
        content = content,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.ofEpochMilli(updated),
    )
}
