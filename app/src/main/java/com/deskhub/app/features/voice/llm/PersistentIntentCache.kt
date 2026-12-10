package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.local.dao.IntentCacheDao
import com.deskhub.app.data.local.entity.IntentCacheEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * [IntentCache] que sobrevive a reinicios: um LRU em memoria (fonte de leitura,
 * rapido e sincrono) com write-through para o Room. Ao ser criado — na ativacao
 * do assistente, nao no cold start — carrega o que ja estava salvo; enquanto a
 * carga nao termina, [get] so devolve miss e o pedido cai no Tier 1, sem dano
 * (o cache e so uma otimizacao).
 *
 * Mantem a interface sincrona de proposito: o [AssistantBrain] nao precisa saber
 * que agora ha I/O. A escrita (upsert + poda LRU) roda em [scope] em background.
 */
class PersistentIntentCache(
    private val dao: IntentCacheDao,
    private val scope: CoroutineScope,
    private val maxEntries: Int = 200,
    private val now: () -> Long = System::currentTimeMillis,
) : IntentCache {

    // Reusa o LRU em memoria; a chave normalizada e a mesma usada na tabela.
    private val memory = InMemoryIntentCache(maxEntries)

    init {
        scope.launch {
            dao.loadAll().forEach { memory.put(it.transcript, CachedPlan(it.toolName, it.argumentsJson)) }
        }
    }

    override fun get(transcript: String): CachedPlan? = memory.get(transcript)

    override fun put(transcript: String, plan: CachedPlan) {
        memory.put(transcript, plan)
        val key = normalizeTranscript(transcript)
        scope.launch {
            dao.upsert(IntentCacheEntity(key, plan.toolName, plan.argumentsJson, now()))
            dao.trim(maxEntries)
        }
    }
}
