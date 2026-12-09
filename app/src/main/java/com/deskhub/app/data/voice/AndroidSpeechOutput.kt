package com.deskhub.app.data.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.deskhub.app.features.voice.SpeechOutput
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * TTS sobre o [TextToSpeech] do Android, em PT-BR. Inicializa o motor na primeira
 * fala e suspende ate a locucao terminar. Falhas de init/sintese sao silenciosas
 * (apenas nao fala), para nunca travar o ciclo de voz.
 */
class AndroidSpeechOutput(context: Context) : SpeechOutput {

    private val appContext = context.applicationContext
    private var engine: TextToSpeech? = null

    private suspend fun ensureReady(): TextToSpeech? {
        engine?.let { return it }
        val ready = CompletableDeferred<Boolean>()
        val tts = TextToSpeech(appContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
        if (!ready.await()) {
            tts.shutdown()
            return null
        }
        tts.language = Locale("pt", "BR")
        engine = tts
        return tts
    }

    override suspend fun speak(text: String) {
        val tts = ensureReady() ?: return
        suspendCancellableCoroutine { cont ->
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (cont.isActive) cont.resume(Unit) }
                @Deprecated("deprecated base method", ReplaceWith(""))
                override fun onError(utteranceId: String?) { if (cont.isActive) cont.resume(Unit) }
                override fun onError(utteranceId: String?, errorCode: Int) { if (cont.isActive) cont.resume(Unit) }
            })
            cont.invokeOnCancellation { runCatching { tts.stop() } }
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }
}
