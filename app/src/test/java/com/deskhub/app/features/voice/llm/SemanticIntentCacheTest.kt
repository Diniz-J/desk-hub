package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.local.dao.SemanticIntentCacheDao
import com.deskhub.app.data.local.entity.SemanticIntentCacheEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Cobre o cache semantico com um embedder e um DAO fakes: parafrase acima do
 * limiar casa, pedido distante nao casa, embedder nao-pronto degrada para miss, e
 * a carga/escrita persistente funciona.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SemanticIntentCacheTest {

    // Embedder fake: mapa frase -> vetor. Frase desconhecida (ou [ready] false)
    // devolve null, simulando o modelo ainda nao disponivel.
    private class FakeEmbedder(
        private val vectors: Map<String, FloatArray> = emptyMap(),
        private val ready: Boolean = true,
    ) : Embedder {
        override suspend fun embed(text: String): FloatArray? =
            if (ready) vectors[text] else null
    }

    private class FakeDao : SemanticIntentCacheDao {
        val rows = linkedMapOf<String, SemanticIntentCacheEntity>()
        override suspend fun loadAll(): List<SemanticIntentCacheEntity> = rows.values.toList()
        override suspend fun upsert(entity: SemanticIntentCacheEntity) { rows[entity.transcript] = entity }
        override suspend fun trim(maxEntries: Int) {
            val keep = rows.values.sortedByDescending { it.updatedAt }
                .take(maxEntries).map { it.transcript }.toSet()
            rows.keys.retainAll(keep)
        }
    }

    @Test
    fun `parafrase proxima casa no mesmo plano`() = runTest {
        val embedder = FakeEmbedder(
            mapOf(
                "o tempo hoje" to floatArrayOf(1f, 0f),
                "como esta o clima agora" to floatArrayOf(0.98f, 0.2f),
            ),
        )
        val cache = SemanticIntentCache(embedder, FakeDao(), CoroutineScope(StandardTestDispatcher(testScheduler)))
        advanceUntilIdle()

        cache.remember("o tempo hoje", CachedPlan("query_weather", """{"scope":"today"}"""))
        advanceUntilIdle()

        assertEquals(
            CachedPlan("query_weather", """{"scope":"today"}"""),
            cache.find("como esta o clima agora"),
        )
    }

    @Test
    fun `pedido distante fica abaixo do limiar e da miss`() = runTest {
        val embedder = FakeEmbedder(
            mapOf(
                "o tempo hoje" to floatArrayOf(1f, 0f),
                "marca dentista amanha" to floatArrayOf(0f, 1f),
            ),
        )
        val cache = SemanticIntentCache(embedder, FakeDao(), CoroutineScope(StandardTestDispatcher(testScheduler)))
        advanceUntilIdle()

        cache.remember("o tempo hoje", CachedPlan("query_weather", "{}"))
        advanceUntilIdle()

        assertNull(cache.find("marca dentista amanha"))
    }

    @Test
    fun `embedder nao-pronto degrada para miss e nao grava`() = runTest {
        val dao = FakeDao()
        val cache = SemanticIntentCache(
            FakeEmbedder(ready = false),
            dao,
            CoroutineScope(StandardTestDispatcher(testScheduler)),
        )
        advanceUntilIdle()

        cache.remember("o tempo hoje", CachedPlan("query_weather", "{}"))
        advanceUntilIdle()

        assertNull(cache.find("o tempo hoje"))
        assertEquals(0, dao.rows.size)
    }

    @Test
    fun `carrega o que ja estava salvo ao ser criado`() = runTest {
        val embedder = FakeEmbedder(mapOf("o tempo hoje" to floatArrayOf(1f, 0f)))
        val dao = FakeDao().apply {
            rows["o tempo hoje"] = SemanticIntentCacheEntity(
                "o tempo hoje",
                "query_weather",
                "{}",
                floatsToBytes(floatArrayOf(1f, 0f)),
                1L,
            )
        }
        val cache = SemanticIntentCache(embedder, dao, CoroutineScope(StandardTestDispatcher(testScheduler)))
        advanceUntilIdle()

        assertEquals(CachedPlan("query_weather", "{}"), cache.find("o tempo hoje"))
    }

    @Test
    fun `respeita o teto podando as entradas mais antigas no banco`() = runTest {
        val embedder = FakeEmbedder(
            mapOf(
                "um" to floatArrayOf(1f, 0f, 0f),
                "dois" to floatArrayOf(0f, 1f, 0f),
                "tres" to floatArrayOf(0f, 0f, 1f),
            ),
        )
        val dao = FakeDao()
        var tick = 0L
        val cache = SemanticIntentCache(
            embedder,
            dao,
            CoroutineScope(StandardTestDispatcher(testScheduler)),
            maxEntries = 2,
            now = { ++tick },
        )
        advanceUntilIdle()

        cache.remember("um", CachedPlan("query_tasks", "{}"))
        cache.remember("dois", CachedPlan("query_tasks", "{}"))
        cache.remember("tres", CachedPlan("query_tasks", "{}"))
        advanceUntilIdle()

        assertEquals(2, dao.rows.size)
        assertNull(dao.rows["um"])
        assertEquals("dois", dao.rows["dois"]?.transcript)
        assertEquals("tres", dao.rows["tres"]?.transcript)
    }
}
