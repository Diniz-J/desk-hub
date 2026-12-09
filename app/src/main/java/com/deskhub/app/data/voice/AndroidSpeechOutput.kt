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
        // O engine padrao de alguns aparelhos (ex.: Samsung TTS) nao tem pt-BR, e
        // falar vira silencio. Preferimos o engine do Google, que costuma ter;
        // se nao der, usamos o padrao do sistema.
        val tts = createEngine(GOOGLE_TTS) ?: createEngine(null) ?: return null
        val result = tts.setLanguage(Locale("pt", "BR"))
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Sem pt-BR: cai pro locale padrao (fala menos natural, mas audivel).
            tts.setLanguage(Locale.getDefault())
        }
        engine = tts
        return tts
    }

    // Cria um engine TTS (pacote especifico ou o padrao) e espera o init.
    // Devolve null se o init falhar, para o chamador tentar o proximo.
    private suspend fun createEngine(packageName: String?): TextToSpeech? {
        val ready = CompletableDeferred<Boolean>()
        val listener = TextToSpeech.OnInitListener { status -> ready.complete(status == TextToSpeech.SUCCESS) }
        val tts = if (packageName != null) {
            TextToSpeech(appContext, listener, packageName)
        } else {
            TextToSpeech(appContext, listener)
        }
        return if (ready.await()) tts else { tts.shutdown(); null }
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

    private companion object {
        const val GOOGLE_TTS = "com.google.android.tts"
    }
}
