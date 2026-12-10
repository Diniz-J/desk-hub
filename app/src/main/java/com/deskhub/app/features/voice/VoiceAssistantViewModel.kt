package com.deskhub.app.features.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.features.voice.llm.ConfirmationGate
import com.deskhub.app.features.voice.llm.ConfirmationRequest
import com.deskhub.app.features.voice.llm.ConversationTurn
import com.deskhub.app.features.voice.llm.LlmRole
import com.deskhub.app.features.voice.llm.VoiceBrain
import com.deskhub.app.features.voice.wakeword.NoopWakeWordDetector
import com.deskhub.app.features.voice.wakeword.WakeWordDetector
import com.deskhub.app.features.voice.wakeword.WakeWordStatus
import com.deskhub.app.domain.model.CalendarEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Duration
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** Estado do botao de voz, dirige o visual (parado, pulsando, etc.). */
enum class VoiceState { IDLE, LISTENING, THINKING, SPEAKING }

/**
 * Orquestra um ciclo de voz tap-to-talk: escuta -> interpreta -> executa ->
 * fala. Mantem [SpeechInput]/[SpeechOutput] atras de interfaces e usa o
 * [IntentParser]/[IntentExecutor] puros, entao o fluxo todo e testavel em JVM.
 */
class VoiceAssistantViewModel(
    private val speechInput: SpeechInput,
    private val speechOutput: SpeechOutput,
    private val parser: IntentParser,
    private val executor: IntentExecutor,
    // Cerebro LLM (Tier 1). Default no-op: quando nao ha config BYOK, ou em testes
    // do Tier 0, o fluxo cai no "nao entendi" da Fase 1 sem tocar na rede.
    private val brain: VoiceBrain = VoiceBrain { _, _, _ -> null },
    // Detector de palavra-gatilho. Default no-op: sem engine real (ou em testes) a
    // escuta por wake word simplesmente nao dispara nada.
    private val wakeDetector: WakeWordDetector = NoopWakeWordDetector,
    // Blip de confirmacao ao reconhecer a frase-gatilho. Default no-op (testes/sem audio).
    private val earcon: Earcon = Earcon {},
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
    // Eventos futuros observados pelo lembrete falado; vazio desliga na pratica.
    private val upcomingEvents: Flow<List<CalendarEvent>> = emptyFlow(),
    // Se o lembrete falado esta ligado (preferencia do board). Default desligado.
    private val remindersEnabled: Flow<Boolean> = flowOf(false),
) : ViewModel() {

    // Se a escuta por wake word esta ligada (para retomar o detector apos cada ciclo).
    private var wakeListening = false

    // Garante que o lembrete falado so e iniciado uma vez.
    private var remindersStarted = false

    /** Estado da escuta por wake word (preparando/ouvindo/erro), para o board mostrar. */
    val wakeWordStatus: StateFlow<WakeWordStatus> = wakeDetector.status

    // Historico multi-turno (so turnos de texto). Expira apos um tempo de silencio,
    // para "e amanha?" encadear mas uma nova conversa comecar limpa.
    private val history = mutableListOf<ConversationTurn>()
    private var lastTurnAt: LocalDateTime? = null

    private val _state = MutableStateFlow(VoiceState.IDLE)
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private val _lastMessage = MutableStateFlow<String?>(null)
    val lastMessage: StateFlow<String?> = _lastMessage.asStateFlow()

    // Ultimo pedido reconhecido (o transcript), para o board do assistente mostrar.
    private val _lastCommand = MutableStateFlow<String?>(null)
    val lastCommand: StateFlow<String?> = _lastCommand.asStateFlow()

    // Pedido de confirmacao em aberto (acao destrutiva aguardando o usuario). A Home
    // observa isto e mostra o ConfirmDialog; a resposta volta por [onConfirmationResult].
    private val _pendingConfirmation = MutableStateFlow<ConfirmationRequest?>(null)
    val pendingConfirmation: StateFlow<ConfirmationRequest?> = _pendingConfirmation.asStateFlow()

    private var confirmationDeferred: CompletableDeferred<Boolean>? = null

    // Ponte do loop de tool-calling para o dialog: publica o pedido e suspende ate a
    // decisao do usuario. Um ciclo por vez (onMicTap ignora toques enquanto ocupado),
    // entao um unico deferred basta. Em paralelo ao dialog, escuta um "sim/nao"
    // falado (hands-free); o que vier primeiro — voz ou toque — resolve.
    private val confirmationGate = ConfirmationGate { request ->
        val deferred = CompletableDeferred<Boolean>()
        confirmationDeferred = deferred
        _pendingConfirmation.value = request
        val spoken = viewModelScope.launch { listenForSpokenConfirmation(request, deferred) }
        try {
            deferred.await()
        } finally {
            spoken.cancel()
            _pendingConfirmation.value = null
            confirmationDeferred = null
        }
    }

    // Fala a pergunta de confirmacao e escuta uma resposta curta "sim/nao". Resolve o
    // [deferred] so quando entende claramente; caso contrario para e deixa o dialog
    // (toque) decidir. Falha de STT/TTS e silenciosa — nunca prende a confirmacao.
    private suspend fun listenForSpokenConfirmation(
        request: ConfirmationRequest,
        deferred: CompletableDeferred<Boolean>,
    ) {
        runCatching {
            speechOutput.speak(request.message)
            repeat(MAX_CONFIRM_LISTENS) {
                val answer = speechInput.listen()?.let { parseYesNo(it) }
                if (answer != null) {
                    deferred.complete(answer)
                    return
                }
            }
        }
    }

    /** Chamado pela UI quando o usuario confirma (true) ou cancela (false) o dialog. */
    fun onConfirmationResult(confirmed: Boolean) {
        confirmationDeferred?.complete(confirmed)
    }

    // Historico ativo, ja descartado se o ultimo turno foi ha muito tempo.
    private fun currentHistory(): List<ConversationTurn> {
        val last = lastTurnAt
        if (last != null && Duration.between(last, now()).seconds > HISTORY_TIMEOUT_S) {
            history.clear()
        }
        return history.toList()
    }

    private fun recordTurn(userText: String, assistantText: String) {
        history += ConversationTurn(LlmRole.USER, userText)
        history += ConversationTurn(LlmRole.ASSISTANT, assistantText)
        while (history.size > MAX_HISTORY_TURNS) history.removeAt(0)
        lastTurnAt = now()
    }

    /** Liga a escuta por wake word (frase-gatilho). Idempotente. */
    fun startWakeWord() {
        if (wakeListening) return
        wakeListening = true
        wakeDetector.start(::onWakeWord)
    }

    /** Desliga a escuta por wake word e solta o microfone. */
    fun stopWakeWord() {
        wakeListening = false
        wakeDetector.stop()
    }

    // Disparado pelo detector ao ouvir a frase-gatilho: roda um ciclo completo, igual ao
    // toque. Solta o microfone da deteccao durante o ciclo (o STT precisa dele) e retoma
    // a escuta ao fim. Ignora se ja ha um ciclo em curso.
    private fun onWakeWord() {
        if (_state.value != VoiceState.IDLE) return
        earcon.play() // blip: confirma que ouviu a Sofia, antes de comecar a escutar
        _state.value = VoiceState.LISTENING
        viewModelScope.launch {
            wakeDetector.stop()
            try {
                runCycle()
            } finally {
                if (wakeListening) wakeDetector.start(::onWakeWord)
            }
        }
    }

    /** Um toque inicia o ciclo; ignora toques enquanto um ciclo esta em curso. */
    fun onMicTap() {
        if (_state.value != VoiceState.IDLE) return
        // Trava sincrona: marca ocupado antes de lancar, para um segundo toque
        // (ou o teste) ver o estado imediatamente e nao disparar outro ciclo.
        _state.value = VoiceState.LISTENING
        viewModelScope.launch { runCycle() }
    }

    private suspend fun runCycle() {
        try {
            val transcript = speechInput.listen()
            if (transcript.isNullOrBlank()) {
                _state.value = VoiceState.IDLE
                return
            }
            _lastCommand.value = transcript
            _state.value = VoiceState.THINKING
            // Cascata: Tier 0 (parser por regra) resolve o que reconhece — barato e
            // offline. So escala pro cerebro LLM quando cai em Unknown; se o cerebro
            // estiver indisponivel (sem config/rede), volta ao "nao entendi" da Fase 1.
            val intent = parser.parse(transcript, now())
            val message = if (intent is VoiceIntent.Unknown) {
                val reply = brain.handle(transcript, currentHistory(), confirmationGate)
                if (reply != null) {
                    recordTurn(transcript, reply)
                    reply
                } else {
                    // Fallback "nao entendi": nao entra no historico (nao foi um turno util).
                    executor.execute(intent)
                }
            } else {
                // Tier 0 reconheceu: grava tambem, para um follow-up ("e amanha?") depois
                // de uma resposta por regra encadear com contexto no cerebro.
                val reply = executor.execute(intent)
                recordTurn(transcript, reply)
                reply
            }
            _lastMessage.value = message
            _state.value = VoiceState.SPEAKING
            speechOutput.speak(message)
        } catch (e: Throwable) {
            // Falha de STT/TTS/execucao nunca trava o botao: so volta ao repouso.
            _lastMessage.value = null
        } finally {
            _state.value = VoiceState.IDLE
        }
    }

    /**
     * Inicia o lembrete falado por iniciativa (fala um evento proximo quando
     * ocioso, fora do silencio noturno). Idempotente. Chamado pela UI, nao pelo
     * [init]: o ticker e um loop continuo que, no construtor, travaria os testes
     * do ViewModel — e so o app real precisa dele.
     */
    fun startProactiveReminders() {
        if (remindersStarted) return
        remindersStarted = true
        viewModelScope.launch {
            ProactiveReminder(
                upcomingEvents = upcomingEvents,
                enabled = remindersEnabled,
                speak = ::speakProactively,
                isIdle = { _state.value == VoiceState.IDLE },
            ).run()
        }
    }

    // Fala um lembrete por iniciativa propria. So quando ocioso (dupla checagem
    // contra corrida com um toque); marca SPEAKING para o toque nao interromper.
    private suspend fun speakProactively(text: String) {
        if (_state.value != VoiceState.IDLE) return
        _state.value = VoiceState.SPEAKING
        _lastMessage.value = text
        try {
            speechOutput.speak(text)
        } finally {
            _state.value = VoiceState.IDLE
        }
    }

    class Factory(
        private val speechInput: SpeechInput,
        private val speechOutput: SpeechOutput,
        private val parser: IntentParser,
        private val executor: IntentExecutor,
        private val brain: VoiceBrain,
        private val wakeDetector: WakeWordDetector = NoopWakeWordDetector,
        private val earcon: Earcon = Earcon {},
        private val upcomingEvents: Flow<List<CalendarEvent>> = emptyFlow(),
        private val remindersEnabled: Flow<Boolean> = flowOf(false),
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            VoiceAssistantViewModel(
                speechInput,
                speechOutput,
                parser,
                executor,
                brain,
                wakeDetector,
                earcon = earcon,
                upcomingEvents = upcomingEvents,
                remindersEnabled = remindersEnabled,
            ) as T
    }

    private companion object {
        // Silencio que encerra a conversa: depois disso o proximo pedido comeca limpo.
        const val HISTORY_TIMEOUT_S = 90L
        // Teto do historico (turnos de texto): ~4 trocas usuario/assistente.
        const val MAX_HISTORY_TURNS = 8
        // Tentativas de ouvir o "sim/nao" falado antes de deixar so o dialog decidir.
        const val MAX_CONFIRM_LISTENS = 2
    }
}
