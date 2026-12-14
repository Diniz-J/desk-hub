package com.deskhub.app.features.voice.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbedderTest {

    @Test
    fun `cosseno de vetores iguais e 1`() {
        assertEquals(1f, cosineSimilarity(floatArrayOf(1f, 2f, 3f), floatArrayOf(1f, 2f, 3f)), 1e-4f)
    }

    @Test
    fun `cosseno de vetores ortogonais e 0`() {
        assertEquals(0f, cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 1e-4f)
    }

    @Test
    fun `cosseno e 0 quando os tamanhos divergem`() {
        assertEquals(0f, cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(1f, 0f, 0f)), 0f)
    }

    @Test
    fun `cosseno e 0 com vetor de norma zero`() {
        assertEquals(0f, cosineSimilarity(floatArrayOf(0f, 0f), floatArrayOf(1f, 1f)), 0f)
    }

    @Test
    fun `serializa e le de volta o vetor sem perda`() {
        val original = floatArrayOf(-1.5f, 0f, 3.25f, 42f)
        val roundtrip = bytesToFloats(floatsToBytes(original))
        assertTrue(original.contentEquals(roundtrip))
    }
}
