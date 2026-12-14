package com.deskhub.app.data.voice

import com.deskhub.app.features.voice.SpeechOutput
import com.deskhub.app.features.voice.llm.AssistantConfig
import com.deskhub.app.features.voice.llm.SpeechSynthesizer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Cobre o gate da voz neural: com o toggle desligado a fala vai direto pro TTS do
 * Android (fallback) sem tocar o sintetizador BYOK, e com ele ligado mas sem config
 * usavel tambem cai no fallback.
 */
class RemoteSpeechOutputTest {

    private val usableConfig = AssistantConfig(baseUrl = "http://x/v1", apiKey = "k", model = "m")

    // Fallback que so registra o que foi falado, para verificar o roteamento.
    private class RecordingOutput : SpeechOutput {
        val spoken = mutableListOf<String>()
        override suspend fun speak(text: String) { spoken.add(text) }
    }

    // Sintetizador que marca se foi chamado; nunca deve rodar quando a voz neural
    // esta desligada.
    private class SpySynthesizer : SpeechSynthesizer {
        var called = false
        override suspend fun synthesize(config: AssistantConfig, text: String): Result<ByteArray> {
            called = true
            return Result.success(ByteArray(0))
        }
    }

    @Test
    fun `voz neural desligada fala pelo fallback sem sintetizar`() = runBlocking {
        val fallback = RecordingOutput()
        val synth = SpySynthesizer()
        val output = RemoteSpeechOutput(
            neuralEnabled = { false },
            loadConfig = { usableConfig },
            synthesizer = synth,
            fallback = fallback,
        )

        output.speak("ola")

        assertEquals(listOf("ola"), fallback.spoken)
        assertFalse("o sintetizador BYOK nao deve ser chamado com a voz neural off", synth.called)
    }

    @Test
    fun `voz neural ligada sem config usavel cai no fallback`() = runBlocking {
        val fallback = RecordingOutput()
        val synth = SpySynthesizer()
        val output = RemoteSpeechOutput(
            neuralEnabled = { true },
            loadConfig = { null },
            synthesizer = synth,
            fallback = fallback,
        )

        output.speak("ola")

        assertEquals(listOf("ola"), fallback.spoken)
        assertFalse(synth.called)
    }

    @Test
    fun `texto em branco nao fala nada`() = runBlocking {
        val fallback = RecordingOutput()
        val output = RemoteSpeechOutput(
            neuralEnabled = { false },
            loadConfig = { usableConfig },
            synthesizer = SpySynthesizer(),
            fallback = fallback,
        )

        output.speak("   ")

        assertEquals(emptyList<String>(), fallback.spoken)
    }
}
