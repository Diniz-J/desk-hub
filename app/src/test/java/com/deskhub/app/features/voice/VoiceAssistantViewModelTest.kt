package com.deskhub.app.features.voice

import com.deskhub.app.features.voice.llm.ConfirmationGate
import com.deskhub.app.features.voice.llm.ConversationTurn
import com.deskhub.app.features.voice.llm.LlmRole
import com.deskhub.app.features.voice.llm.VoiceBrain
import com.deskhub.app.features.voice.wakeword.WakeWordDetector
import com.deskhub.app.features.voice.wakeword.WakeWordStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    private fun vm(
        speechInput: SpeechInput,
        speechOutput: SpeechOutput,
        wakeDetector: WakeWordDetector = com.deskhub.app.features.voice.wakeword.NoopWakeWordDetector,
        earcon: Earcon = Earcon {},
        brain: VoiceBrain = VoiceBrain { _, _, _ -> null },
    ): VoiceAssistantViewModel {
        val executor = IntentExecutor(events, tasks, notes, weather, zone) { now.atZone(zone).toInstant() }
        return VoiceAssistantViewModel(
            speechInput,
            speechOutput,
            RuleIntentParser(),
            executor,
            brain = brain,
            wakeDetector = wakeDetector,
            earcon = earcon,
            now = { now },
        )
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
    fun `detectar a wake word dispara um ciclo e retoma a escuta`() = runTest(dispatcher) {
        val out = FakeSpeechOutput()
        val detector = FakeWakeWordDetector()
        val model = vm(FakeSpeechInput("criar evento amanhã às 15h reunião"), out, detector)

        model.startWakeWord()
        assertTrue(detector.listening)

        detector.fire() // o engine "ouviu" a frase-gatilho
        runCurrent()

        assertEquals("Reunião", events.saved?.title)
        assertEquals(VoiceState.IDLE, model.state.value)
        assertTrue("deve retomar a escuta apos o ciclo", detector.listening)
    }

    @Test
    fun `a wake word toca o blip de confirmacao`() = runTest(dispatcher) {
        val detector = FakeWakeWordDetector()
        val earcon = FakeEarcon()
        val model = vm(FakeSpeechInput("criar evento amanhã às 15h reunião"), FakeSpeechOutput(), detector, earcon)

        model.startWakeWord()
        detector.fire()
        runCurrent()

        assertEquals(1, earcon.plays)
    }

    @Test
    fun `o status da wake word reflete o detector`() = runTest(dispatcher) {
        val detector = FakeWakeWordDetector()
        val model = vm(FakeSpeechInput(null), FakeSpeechOutput(), detector)

        assertEquals(WakeWordStatus.OFF, model.wakeWordStatus.value)
        model.startWakeWord()
        assertEquals(WakeWordStatus.LISTENING, model.wakeWordStatus.value)
        model.stopWakeWord()
        assertEquals(WakeWordStatus.OFF, model.wakeWordStatus.value)
    }

    @Test
    fun `turno do tier 0 entra no historico e alimenta o cerebro no follow-up`() = runTest(dispatcher) {
        // Turno 1 ("anota...") resolve no Tier 0; turno 2 ("e amanha?") cai no cerebro.
        val brain = RecordingBrain("Amanha esta limpo.")
        val model = vm(QueueSpeechInput("anota comprar café", "e amanhã?"), FakeSpeechOutput(), brain = brain)

        model.onMicTap()
        runCurrent()
        model.onMicTap()
        runCurrent()

        // O cerebro recebeu o turno do Tier 0 (usuario + assistente) antes do pedido atual.
        val history = brain.lastHistory.orEmpty()
        assertEquals(2, history.size)
        assertEquals(LlmRole.USER, history[0].role)
        assertEquals("anota comprar café", history[0].text)
        assertEquals(LlmRole.ASSISTANT, history[1].role)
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

// Fila de transcricoes: um [listen] por ciclo, para simular turnos encadeados.
private class QueueSpeechInput(vararg transcripts: String?) : SpeechInput {
    private val queue = ArrayDeque(transcripts.toList())
    override suspend fun listen(): String? = if (queue.isEmpty()) null else queue.removeFirst()
}

// Cerebro de teste: guarda o historico recebido e devolve uma resposta fixa.
private class RecordingBrain(private val reply: String?) : VoiceBrain {
    var lastHistory: List<ConversationTurn>? = null
        private set
    override suspend fun handle(
        transcript: String,
        history: List<ConversationTurn>,
        gate: ConfirmationGate,
    ): String? {
        lastHistory = history
        return reply
    }
}

private class FakeEarcon : Earcon {
    var plays = 0
        private set
    override fun play() { plays++ }
}

private class FakeSpeechOutput : SpeechOutput {
    var spoken: String? = null
    override suspend fun speak(text: String) { spoken = text }
}

// Detector controlavel: guarda o callback e [fire] simula uma deteccao da frase.
private class FakeWakeWordDetector : WakeWordDetector {
    var listening = false
        private set
    private val _status = MutableStateFlow(WakeWordStatus.OFF)
    override val status: StateFlow<WakeWordStatus> = _status
    private var onWake: (() -> Unit)? = null
    override fun start(onWake: () -> Unit) {
        this.onWake = onWake
        listening = true
        _status.value = WakeWordStatus.LISTENING
    }
    override fun stop() {
        listening = false
        _status.value = WakeWordStatus.OFF
    }
    fun fire() = onWake?.invoke() ?: Unit
}
