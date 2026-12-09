package com.deskhub.app.features.voice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceAssistantViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val zone: ZoneId = ZoneId.systemDefault()
    private val now = LocalDateTime.of(2026, 12, 8, 10, 0)

    private val events = FakeEventRepository()
    private val tasks = FakeTaskRepository()
    private val notes = FakeNoteRepository()
    private val weather = FakeWeatherRepository()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(speechInput: SpeechInput, speechOutput: SpeechOutput): VoiceAssistantViewModel {
        val executor = IntentExecutor(events, tasks, notes, weather, zone) { now.atZone(zone).toInstant() }
        return VoiceAssistantViewModel(speechInput, speechOutput, RuleIntentParser(), executor) { now }
    }

    @Test
    fun `fala reconhecida executa a acao e fala a confirmacao`() = runTest(dispatcher) {
        val out = FakeSpeechOutput()
        val model = vm(FakeSpeechInput("criar evento amanhã às 15h reunião"), out)

        model.onMicTap()
        runCurrent()

        assertEquals("Reunião", events.saved?.title)
        assertTrue(out.spoken.orEmpty().contains("Reunião"))
        assertEquals(VoiceState.IDLE, model.state.value)
    }

    @Test
    fun `fala vazia nao executa nada e volta ao repouso`() = runTest(dispatcher) {
        val out = FakeSpeechOutput()
        val model = vm(FakeSpeechInput(null), out)

        model.onMicTap()
        runCurrent()

        assertNull(events.saved)
        assertNull(out.spoken)
        assertEquals(VoiceState.IDLE, model.state.value)
    }

    @Test
    fun `toque e ignorado enquanto um ciclo esta em curso`() = runTest(dispatcher) {
        val out = FakeSpeechOutput()
        val model = vm(FakeSpeechInput("anota comprar café"), out)

        model.onMicTap()
        // Segundo toque antes do primeiro ciclo terminar: deve ser ignorado.
        model.onMicTap()
        runCurrent()

        assertEquals(1, notes.upsertCount)
    }
}

private class FakeSpeechInput(private val transcript: String?) : SpeechInput {
    override suspend fun listen(): String? = transcript
}

private class FakeSpeechOutput : SpeechOutput {
    var spoken: String? = null
    override suspend fun speak(text: String) { spoken = text }
}
