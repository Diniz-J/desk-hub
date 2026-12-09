package com.deskhub.app.features.voice.llm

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

class SearchNotesToolTest {

    @Test
    fun `casa ignorando acento e maiuscula`() = runTest {
        val tool = searchTool(
            note(1, "Lista de compras", "comprar racao pro cachorro"),
            note(2, "Reuniao", "falar do orcamento"),
        )
        val result = tool.execute("""{"query":"RAÇÃO"}""")
        assertTrue(result.contains("id=1"))
        assertFalse(result.contains("id=2"))
    }

    @Test
    fun `ranqueia a nota que casa mais termos primeiro`() = runTest {
        val tool = searchTool(
            note(1, "Pet", "racao"),
            note(2, "Pet shop", "comprar racao e areia pro pet"),
        )
        val result = tool.execute("""{"query":"comprar racao pet"}""")
        // A nota 2 casa 3 termos; a 1 casa 1 => a 2 vem antes.
        assertTrue(result.indexOf("id=2") < result.indexOf("id=1"))
    }

    @Test
    fun `avisa quando nada casa`() = runTest {
        val tool = searchTool(note(1, "x", "y"))
        val result = tool.execute("""{"query":"inexistente"}""")
        assertTrue(result.contains("Nenhuma nota"))
    }

    @Test
    fun `query vazia pede o assunto`() = runTest {
        val tool = searchTool(note(1, "x", "y"))
        assertTrue(tool.execute("""{"query":"  "}""").contains("Diga o que procurar"))
    }

    private fun searchTool(vararg notes: Note): VoiceTool =
        defaultVoiceTools(
            eventRepository = FakeEventRepository(),
            taskRepository = FakeTaskRepository(),
            noteRepository = StubNoteRepository(notes.toList()),
            weatherRepository = FakeWeatherRepository(),
        ).first { it.spec.name == "search_notes" }

    private fun note(id: Long, title: String, content: String) = Note(
        id = id,
        title = title,
        content = content,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        associatedDate = null,
    )

    private class StubNoteRepository(private val items: List<Note>) : NoteRepository {
        override fun observeAll(): Flow<List<Note>> = flowOf(items)
        override fun observeForDate(date: LocalDate): Flow<List<Note>> = flowOf(emptyList())
        override suspend fun upsert(note: Note): Long = 0L
        override suspend fun delete(id: Long) {}
    }
}
