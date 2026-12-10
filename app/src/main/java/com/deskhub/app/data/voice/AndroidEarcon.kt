package com.deskhub.app.data.voice

import android.media.AudioManager
import android.media.ToneGenerator
import com.deskhub.app.features.voice.Earcon

/**
 * Blip de confirmacao via [ToneGenerator] — um tom curto, sem precisar de asset de
 * audio. Toca no stream de musica para acompanhar o mesmo volume da voz do assistente
 * (que o usuario ja regula). Um unico gerador vive pela vida do app (uso tipo kiosk),
 * evitando recriar/soltar recurso de audio a cada toque; `runCatching` porque audio e
 * melhor falhar em silencio do que derrubar a escuta.
 */
class AndroidEarcon(
    // BEEP2 e um blip duplo (duas notas curtas), mais facil de reconhecer que um
    // beep unico; volume no maximo para nao passar despercebido.
    private val toneType: Int = ToneGenerator.TONE_PROP_BEEP2,
    private val durationMs: Int = 350,
    private val volume: Int = 100, // 0..100
) : Earcon {

    private val generator by lazy {
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, volume) }.getOrNull()
    }

    override fun play() {
        runCatching { generator?.startTone(toneType, durationMs) }
    }
}
