package com.deskhub.app.features.voice.llm

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Cobre a similaridade de cosseno e a conversao embedding <-> BLOB usadas pelo
 * cache semantico.
 */
class EmbedderTest {

    @Test
    fun `vetores iguais tem cosseno 1`() {
        val v = floatArrayOf(0.3f, 0.7f, 0.1f)
        assertEquals(1f, cosineSimilarity(v, v), 1e-5f)
    }

    @Test
    fun `vetores ortogonais tem cosseno 0`() {
        assertEquals(0f, cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), 1e-5f)
    }

    @Test
    fun `direcao oposta tem cosseno negativo`() {
        assertEquals(-1f, cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(-1f, 0f)), 1e-5f)
    }

    @Test
    fun `tamanhos diferentes devolvem 0 sem lancar`() {
        assertEquals(0f, cosineSimilarity(floatArrayOf(1f, 0f), floatArrayOf(1f)), 0f)
    }

    @Test
    fun `vetor nulo devolve 0 sem dividir por zero`() {
        assertEquals(0f, cosineSimilarity(floatArrayOf(0f, 0f), floatArrayOf(1f, 1f)), 0f)
    }

    @Test
    fun `embedding sobrevive ao round-trip de BLOB`() {
        val original = floatArrayOf(0.1f, -0.2f, 3.5f, 0f, 42.25f)
        val restored = bytesToFloats(floatsToBytes(original))
        assertEquals(original.size, restored.size)
        original.indices.forEach { assertEquals(original[it], restored[it], 0f) }
    }
}
