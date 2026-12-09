package com.deskhub.app.features.voice

/**
 * Entrada de voz (STT). Interface para o ViewModel nao depender do
 * SpeechRecognizer do Android e rodar em teste. A impl real e
 * [com.deskhub.app.data.voice.AndroidSpeechInput].
 */
interface SpeechInput {
    /** Escuta uma fala e devolve o transcript, ou null se nada foi reconhecido. */
    suspend fun listen(): String?
}

/**
 * Saida de voz (TTS). Mesma motivacao do [SpeechInput]; a impl real e
 * [com.deskhub.app.data.voice.AndroidSpeechOutput].
 */
interface SpeechOutput {
    /** Fala o texto e suspende ate terminar (ou falhar silenciosamente). */
    suspend fun speak(text: String)
}
