package com.deskhub.app.features.voice

import java.time.LocalDateTime

/**
 * Traduz o transcript da fala em uma [VoiceIntent]. Interface para a Fase 1
 * usar um parser por regra ([RuleIntentParser]) e a Fase 2 trocar por um parser
 * baseado em LLM sem tocar no resto da camada de voz.
 */
interface IntentParser {
    /** [now] e injetado para datas relativas ("amanha") e para testar sem relogio real. */
    fun parse(transcript: String, now: LocalDateTime): VoiceIntent
}
