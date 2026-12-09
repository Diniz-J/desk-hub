package com.deskhub.app.features.voice.wakeword

/**
 * Detector de palavra-gatilho ("wake word"). Fica escutando o microfone em busca de
 * UMA frase (ex. "ei Jarvis") e chama [onWake] a cada deteccao, sem transcrever mais
 * nada. O contrato aqui e agnostico de engine; a implementacao real (Vosk) entra numa
 * fatia seguinte. O orquestrador solta o detector durante o ciclo de voz (o STT precisa
 * do mesmo microfone) e o retoma ao fim.
 */
interface WakeWordDetector {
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
 * real plugado, para a fiacao (fatia 1) compilar e ser testada sem microfone.
 */
object NoopWakeWordDetector : WakeWordDetector {
    override fun start(onWake: () -> Unit) {}
    override fun stop() {}
}
