package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.local.dao.SemanticIntentCacheDao
import com.deskhub.app.data.local.entity.SemanticIntentCacheEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Cache de aprendizado por SIGNIFICADO (fatia 2 do "Tier 1 alimenta o Tier 0"):
 * complementa o cache exato ([IntentCache]) casando pedidos PARECIDOS pela
 * similaridade dos embeddings, nao so o texto identico. "marca dentista amanha" e
 * "agenda uma consulta no dentista pra amanha" caem no mesmo plano.
 *
 * Mesma seguranca do cache exato: so planos de uma unica tool cacheavel entram, e
 * no hit o plano e RE-EXECUTADO (dado sempre fresco), nunca uma resposta velha. O
 * limiar [threshold] e conservador de proposito — um match frouxo generalizaria
 * errado em silencio (acoes com data/id ou destrutivas nunca sao cacheadas, entao
 * o estrago de um falso-positivo fica num read errado, nao numa escrita).
 *
 * Roda SO no miss do cache exato (ver [AssistantBrain]), entao o custo do embedding
 * e limitado. Degrada para miss quando o [Embedder] nao esta pronto.
 */
class SemanticIntentCache(
    private val embedder: Embedder,
    private val dao: SemanticIntentCacheDao,
    private val scope: CoroutineScope,
    private val threshold: Float = DEFAULT_THRESHOLD,
    private val maxEntries: Int = 200,
    private val now: () -> Long = System::currentTimeMillis,
) {

    private data class Entry(val embedding: FloatArray, val plan: CachedPlan)

    private val mutex = Mutex()

    // Chave normalizada -> (embedding, plano). LinkedHashMap em ordem de acesso com
    // teto: as menos usadas saem primeiro, igual ao cache exato em memoria.
    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
            size > maxEntries
    }

    init {
        scope.launch {
            dao.loadAll().forEach { row ->
                val emb = bytesToFloats(row.embedding)
                val plan = CachedPlan(row.toolName, row.argumentsJson)
                mutex.withLock { entries[row.transcript] = Entry(emb, plan) }
            }
        }
    }

    /**
     * Plano mais parecido com [transcript], se a similaridade passar do [threshold];
     * null em miss ou quando o embedder nao esta pronto. O embedding da consulta roda
     * fora do lock; so a leitura das entradas e sincronizada.
     */
    suspend fun find(transcript: String): CachedPlan? {
        val query = embedder.embed(transcript) ?: return null
        return mutex.withLock {
            var best: CachedPlan? = null
            var bestScore = threshold
            for (entry in entries.values) {
                val score = cosineSimilarity(query, entry.embedding)
                if (score >= bestScore) {
                    bestScore = score
                    best = entry.plan
                }
            }
            best
        }
    }

    /**
     * Embute [transcript] e guarda o [plan] em memoria e no Room. Fire-and-forget em
     * [scope] para nao atrasar a resposta; se o embedder nao estiver pronto, nao grava.
     */
    fun remember(transcript: String, plan: CachedPlan) {
        scope.launch {
            val emb = embedder.embed(transcript) ?: return@launch
            val key = normalizeTranscript(transcript)
            mutex.withLock { entries[key] = Entry(emb, plan) }
            dao.upsert(SemanticIntentCacheEntity(key, plan.toolName, plan.argumentsJson, floatsToBytes(emb), now()))
            dao.trim(maxEntries)
        }
    }

    companion object {
        // Limiar de cosseno para considerar dois pedidos o mesmo. Conservador: melhor
        // perder um hit (cai no Tier 1) do que casar errado.
        const val DEFAULT_THRESHOLD = 0.85f
    }
}

// Conversao embedding <-> BLOB: little-endian, 4 bytes por float. Simetrica com
// [bytesToFloats]; e o formato guardado em [SemanticIntentCacheEntity.embedding].
internal fun floatsToBytes(values: FloatArray): ByteArray {
    val buffer = ByteBuffer.allocate(values.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    values.forEach { buffer.putFloat(it) }
    return buffer.array()
}

internal fun bytesToFloats(bytes: ByteArray): FloatArray {
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    return FloatArray(bytes.size / Float.SIZE_BYTES) { buffer.float }
}
