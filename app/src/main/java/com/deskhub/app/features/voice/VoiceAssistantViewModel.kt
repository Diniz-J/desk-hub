package com.deskhub.app.features.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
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
    private val now: () -> LocalDateTime = { LocalDateTime.now() },
) : ViewModel() {

    private val _state = MutableStateFlow(VoiceState.IDLE)
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private val _lastMessage = MutableStateFlow<String?>(null)
    val lastMessage: StateFlow<String?> = _lastMessage.asStateFlow()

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
            val intent = parser.parse(transcript, now())
            val message = executor.execute(intent)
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
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            VoiceAssistantViewModel(speechInput, speechOutput, parser, executor) as T
    }
}
