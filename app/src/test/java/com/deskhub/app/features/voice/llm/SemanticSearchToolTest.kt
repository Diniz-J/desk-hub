package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.local.entity.NoteEmbeddingEntity
import com.deskhub.app.domain.model.Note
import com.deskhub.app.domain.repository.NoteRepository
import com.deskhub.app.features.voice.FakeEventRepository
import com.deskhub.app.features.voice.FakeTaskRepository
import com.deskhub.app.features.voice.FakeWeatherRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class SemanticSearchToolTest {

    @Test
    fun `devolve a nota mais proxima por significado, mais similar primeiro`() = runTest {
        val dao = InMemoryNoteEmbeddingDao().apply {
            put(1, floatArrayOf(1f, 0f)) // identica a query
            put(2, floatArrayOf(0.8f, 0.6f)) // proxima (cos 0.8)
            put(3, floatArrayOf(0f, 1f)) // ortogonal (cos 0 < piso)
        }
        val tool = tool(dao, query = floatArrayOf(1f, 0f), note(1), note(2), note(3))
        val result = tool.execute("""{"query":"qualquer"}""")
        assertTrue(result.contains("id=1"))
        assertTrue(result.contains("id=2"))
        assertFalse(result.contains("id=3")) // abaixo do piso
        assertTrue(result.indexOf("id=1") < result.indexOf("id=2"))
    }

    @Test
    fun `modelo nao pronto avisa para usar a busca por palavra`() = runTest {
        val dao = InMemoryNoteEmbeddingDao().apply { put(1, floatArrayOf(1f, 0f)) }
        val tool = tool(dao, query = null, note(1))
        assertTrue(tool.execute("""{"query":"x"}""").contains("nao esta pronta"))
    }

    @Test
    fun `sem indice avisa que nao ha notas indexadas`() = runTest {
        val tool = tool(InMemoryNoteEmbeddingDao(), query = floatArrayOf(1f, 0f), note(1))
        assertTrue(tool.execute("""{"query":"x"}""").contains("Ainda nao ha notas indexadas"))
    }

    @Test
    fun `nada acima do piso avisa que nao achou parecida`() = runTest {
        val dao = InMemoryNoteEmbeddingDao().apply { put(1, floatArrayOf(0f, 1f)) }
        val tool = tool(dao, query = floatArrayOf(1f, 0f), note(1)) // ortogonal
        assertTrue(tool.execute("""{"query":"x"}""").contains("Nenhuma nota parecida"))
    }

    @Test
    fun `query vazia pede o assunto`() = runTest {
        val tool = tool(InMemoryNoteEmbeddingDao(), query = floatArrayOf(1f, 0f), note(1))
        assertTrue(tool.execute("""{"query":"  "}""").contains("Diga o que procurar"))
    }

    @Test
    fun `sem embedder a tool nem entra na lista`() {
        val names = defaultVoiceTools(
            FakeEventRepository(), FakeTaskRepository(), StubNoteRepository(emptyList()), FakeWeatherRepository(),
        ).map { it.spec.name }
        assertFalse(names.contains("semantic_search_notes"))
    }

    private fun InMemoryNoteEmbeddingDao.put(id: Long, vec: FloatArray) {
        store[id] = NoteEmbeddingEntity(id, floatsToBytes(vec), noteUpdatedAt = 0)
    }

    private fun tool(dao: InMemoryNoteEmbeddingDao, query: FloatArray?, vararg notes: Note): VoiceTool =
        defaultVoiceTools(
            eventRepository = FakeEventRepository(),
            taskRepository = FakeTaskRepository(),
            noteRepository = StubNoteRepository(notes.toList()),
            weatherRepository = FakeWeatherRepository(),
            embedder = FakeEmbedder { query },
            noteEmbeddingDao = dao,
        ).first { it.spec.name == "semantic_search_notes" }

    private fun note(id: Long) = Note(
        id = id,
        title = "nota $id",
        content = "conteudo $id",
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    private class StubNoteRepository(private val items: List<Note>) : NoteRepository {
        override fun observeAll(): Flow<List<Note>> = flowOf(items)
        override fun observeForDate(date: LocalDate): Flow<List<Note>> = flowOf(emptyList())
        override suspend fun upsert(note: Note): Long = 0L
        override suspend fun delete(id: Long) {}
    }
}
