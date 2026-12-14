package com.deskhub.app.features.voice.llm

/**
 * Gera o embedding (vetor denso) de um texto, para o cache semantico comparar
 * pedidos por significado em vez de string exata. Pura (sem Android) para o cache
 * e os testes nao dependerem da impl real on-device.
 *
 * A impl real roda um modelo pequeno no proprio tablet (baixado sob demanda, como
 * o modelo da wake word) e entra numa fatia seguinte. Enquanto o modelo nao esta
 * pronto — ou se a inferencia falha — [embed] devolve null: o cache semantico
 * trata como miss e o pedido segue pro Tier 1, sem dano (o cache e so otimizacao).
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
