package com.deskhub.app.features.voice.wakeword

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Estado da escuta por wake word, para o board mostrar ao usuario. */
enum class WakeWordStatus {
    /** Desligado / parado. */
    OFF,

    /** Preparando (ex. baixando/carregando o modelo de voz no 1o uso). */
    PREPARING,

    /** Pronto e ouvindo a frase-gatilho. */
    LISTENING,

    /** Falhou ao preparar (ex. sem internet no 1o download). */
    ERROR,
}

/**
 * Detector de palavra-gatilho ("wake word"). Fica escutando o microfone em busca de
 * UMA frase (ex. "ei Jarvis") e chama [onWake] a cada deteccao, sem transcrever mais
 * nada. O contrato aqui e agnostico de engine. O orquestrador solta o detector durante
 * o ciclo de voz (o STT precisa do mesmo microfone) e o retoma ao fim.
 */
interface WakeWordDetector {
    /** Estado atual da escuta, para a UI refletir (preparando/ouvindo/erro). */
    val status: StateFlow<WakeWordStatus>

    /**
     * Comeca a escutar e segura o microfone. Idempotente: chamar de novo com a escuta
     * ja ativa nao deve ter efeito. [onWake] e invocado a cada deteccao da frase.
     */
    fun start(onWake: () -> Unit)

    /** Para de escutar e solta o microfone. Idempotente. */
    fun stop()
}

/**
 * Detector que nao faz nada — nunca dispara [onWake]. E o default enquanto nao ha engine
 * real plugado, e em testes: a fiacao compila e roda sem microfone.
 */
object NoopWakeWordDetector : WakeWordDetector {
    override val status: StateFlow<WakeWordStatus> = MutableStateFlow(WakeWordStatus.OFF)
    override fun start(onWake: () -> Unit) {}
    override fun stop() {}
}
