package com.deskhub.app.features.voice.llm

/**
 * Sintese de voz (TTS) via modelo de audio OpenAI-compativel. Pura (sem Android),
 * para a saida de voz e os testes nao dependerem de uma impl concreta. A impl real
 * e [com.deskhub.app.data.llm.OpenAiCompatSpeechSynthesizer].
 *
 * Reaproveita a config BYOK (base URL + chave) do cerebro — uma credencial so para
 * cerebro e voz.
 */
interface SpeechSynthesizer {
    /**
     * Gera o audio falado do [text] a partir da config BYOK. Nunca lanca: falha de
     * rede/HTTP/parse vira [Result.failure] para o chamador cair no TTS do Android.
     * Devolve os bytes do audio (mp3).
     */
    suspend fun synthesize(config: AssistantConfig, text: String): Result<ByteArray>
}
