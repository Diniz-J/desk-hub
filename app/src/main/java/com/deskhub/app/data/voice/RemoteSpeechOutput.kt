package com.deskhub.app.data.voice

import android.media.MediaDataSource
import android.media.MediaPlayer
import com.deskhub.app.features.voice.SpeechOutput
import com.deskhub.app.features.voice.llm.AssistantConfig
import com.deskhub.app.features.voice.llm.SpeechSynthesizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.min

/**
 * Saida de voz neural: sintetiza a fala com o [SpeechSynthesizer] (modelo de audio
 * BYOK) e toca o mp3. Cai no [fallback] (TTS do Android) quando a voz neural esta
 * desligada, o assistente nao esta configurado, a sintese falha ou a reproducao
 * falha — a voz nunca some. [neuralEnabled] e lido a cada fala para refletir o
 * toggle das Settings sem recriar a saida.
 */
class RemoteSpeechOutput(
    private val neuralEnabled: suspend () -> Boolean,
    private val loadConfig: () -> AssistantConfig?,
    private val synthesizer: SpeechSynthesizer,
    private val fallback: SpeechOutput,
) : SpeechOutput {

    override suspend fun speak(text: String) {
        if (text.isBlank()) return
        if (!neuralEnabled()) return fallback.speak(text)
        val config = loadConfig()?.takeIf { it.isUsable } ?: return fallback.speak(text)
        val audio = synthesizer.synthesize(config, text).getOrNull()?.takeIf { it.isNotEmpty() }
            ?: return fallback.speak(text)
        if (!playMp3(audio)) fallback.speak(text)
    }

    // Toca os bytes do mp3 da memoria (MediaDataSource, sem arquivo temporario) e
    // suspende ate terminar. Devolve false em erro, para o chamador cair no fallback.
    private suspend fun playMp3(bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            val player = MediaPlayer()
            fun finish(ok: Boolean) {
                runCatching { player.release() }
                if (cont.isActive) cont.resume(ok)
            }
            player.setOnCompletionListener { finish(true) }
            player.setOnErrorListener { _, _, _ -> finish(false); true }
            player.setOnPreparedListener { it.start() }
            cont.invokeOnCancellation { runCatching { player.release() } }
            runCatching {
                player.setDataSource(InMemorySource(bytes))
                player.prepareAsync()
            }.onFailure { finish(false) }
        }
    }

    // Fonte de dados em memoria para o MediaPlayer ler os bytes sem tocar o disco.
    private class InMemorySource(private val bytes: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= bytes.size) return -1
            val read = (min(bytes.size.toLong(), position + size) - position).toInt()
            System.arraycopy(bytes, position.toInt(), buffer, offset, read)
            return read
        }

        override fun getSize(): Long = bytes.size.toLong()

        override fun close() {}
    }
}
