package com.deskhub.app.features.voice.llm

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Gera o embedding (vetor denso) de um texto, para comparar textos por significado
 * em vez de string exata — base da busca semantica (RAG) sobre as notas. Pura (sem
 * Android) para a logica de busca e os testes nao dependerem da impl real on-device.
 *
 * A impl real ([com.deskhub.app.data.voice.MediaPipeEmbedder]) roda um modelo
 * pequeno no proprio tablet (baixado sob demanda, como o modelo da wake word).
 * Enquanto o modelo nao esta pronto — ou se a inferencia falha — [embed] devolve
 * null: quem usa trata como ausencia de resultado, sem travar (nunca lanca).
 */
interface Embedder {
    /** Vetor do [text], ou null se o modelo nao esta pronto ou a inferencia falhou. Nunca lanca. */
    suspend fun embed(text: String): FloatArray?
}

/**
 * Similaridade de cosseno entre dois vetores: 1.0 = mesma direcao, 0.0 =
 * ortogonais. Devolve 0.0 quando os tamanhos divergem ou algum vetor e nulo
 * (norma zero), para nunca dividir por zero nem casar vetores incompativeis.
 */
fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
    if (a.size != b.size || a.isEmpty()) return 0f
    var dot = 0.0
    var normA = 0.0
    var normB = 0.0
    for (i in a.indices) {
        dot += a[i].toDouble() * b[i]
        normA += a[i].toDouble() * a[i]
        normB += b[i].toDouble() * b[i]
    }
    if (normA == 0.0 || normB == 0.0) return 0f
    return (dot / (Math.sqrt(normA) * Math.sqrt(normB))).toFloat()
}

/** Serializa um vetor para BLOB (floats em little-endian) para guardar no Room. */
fun floatsToBytes(v: FloatArray): ByteArray {
    val buffer = ByteBuffer.allocate(v.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    v.forEach { buffer.putFloat(it) }
    return buffer.array()
}

/** Le de volta o vetor serializado por [floatsToBytes]. */
fun bytesToFloats(bytes: ByteArray): FloatArray {
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    return FloatArray(bytes.size / Float.SIZE_BYTES) { buffer.float }
}
