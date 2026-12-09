package com.deskhub.app.features.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.deskhub.app.features.voice.llm.ConfirmationGate
import com.deskhub.app.features.voice.llm.ConfirmationRequest
import com.deskhub.app.features.voice.llm.VoiceBrain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val brain: VoiceBrain = VoiceBrain { _, _ -> null },
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
) : ViewModel() {

    private val _state = MutableStateFlow(VoiceState.IDLE)
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private val _lastMessage = MutableStateFlow<String?>(null)
    val lastMessage: StateFlow<String?> = _lastMessage.asStateFlow()

    // Pedido de confirmacao em aberto (acao destrutiva aguardando o usuario). A Home
    // observa isto e mostra o ConfirmDialog; a resposta volta por [onConfirmationResult].
    private val _pendingConfirmation = MutableStateFlow<ConfirmationRequest?>(null)
    val pendingConfirmation: StateFlow<ConfirmationRequest?> = _pendingConfirmation.asStateFlow()

    private var confirmationDeferred: CompletableDeferred<Boolean>? = null

    // Ponte do loop de tool-calling para o dialog: publica o pedido e suspende ate o
    // toque do usuario. Um ciclo por vez (onMicTap ignora toques enquanto ocupado),
    // entao um unico deferred basta.
    private val confirmationGate = ConfirmationGate { request ->
        val deferred = CompletableDeferred<Boolean>()
        confirmationDeferred = deferred
        _pendingConfirmation.value = request
        try {
            deferred.await()
        } finally {
            _pendingConfirmation.value = null
            confirmationDeferred = null
        }
    }

    /** Chamado pela UI quando o usuario confirma (true) ou cancela (false) o dialog. */
    fun onConfirmationResult(confirmed: Boolean) {
        confirmationDeferred?.complete(confirmed)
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
            _state.value = VoiceState.THINKING
            // Cascata: Tier 0 (parser por regra) resolve o que reconhece — barato e
            // offline. So escala pro cerebro LLM quando cai em Unknown; se o cerebro
            // estiver indisponivel (sem config/rede), volta ao "nao entendi" da Fase 1.
            val intent = parser.parse(transcript, now())
            val message = if (intent is VoiceIntent.Unknown) {
                brain.handle(transcript, confirmationGate) ?: executor.execute(intent)
            } else {
                executor.execute(intent)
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

    class Factory(
        private val speechInput: SpeechInput,
        private val speechOutput: SpeechOutput,
        private val parser: IntentParser,
        private val executor: IntentExecutor,
        private val brain: VoiceBrain,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            VoiceAssistantViewModel(speechInput, speechOutput, parser, executor, brain) as T
    }
}
