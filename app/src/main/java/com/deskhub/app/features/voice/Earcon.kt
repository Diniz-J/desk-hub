package com.deskhub.app.features.voice

/**
 * Som curto de confirmacao (um "blip") tocado ao reconhecer a frase-gatilho, para a
 * pessoa saber que a Sofia esta ouvindo. E uma interface para o ViewModel seguir
 * testavel em JVM; o default e no-op e a impl real (ToneGenerator) vive em data/voice.
 */
fun interface Earcon {
    fun play()
}
