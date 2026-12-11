package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.local.dao.IntentCacheDao
import com.deskhub.app.data.local.entity.IntentCacheEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Cobre o cache persistente com um [IntentCacheDao] fake em memoria: carga no
 * init, write-through na escrita e o teto LRU sendo podado no banco.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PersistentIntentCacheTest {

    private class FakeDao : IntentCacheDao {
        val rows = linkedMapOf<String, IntentCacheEntity>()
        override suspend fun loadAll(): List<IntentCacheEntity> = rows.values.toList()
        override suspend fun upsert(entity: IntentCacheEntity) { rows[entity.transcript] = entity }
        override suspend fun trim(maxEntries: Int) {
            val keep = rows.values.sortedByDescending { it.updatedAt }
                .take(maxEntries).map { it.transcript }.toSet()
            rows.keys.retainAll(keep)
        }
    }

    @Test
    fun `carrega o que ja estava salvo ao ser criado`() = runTest {
        val dao = FakeDao().apply {
            rows["marca dentista"] = IntentCacheEntity("marca dentista", "query_agenda", "{}", 1L)
        }
        val cache = PersistentIntentCache(dao, scope = CoroutineScope(StandardTestDispatcher(testScheduler)))
        advanceUntilIdle()

        // get normaliza o transcript de entrada e bate na chave ja normalizada.
        assertEquals(CachedPlan("query_agenda", "{}"), cache.get("Marca Dentista!"))
    }

    @Test
    fun `put grava no banco via write-through e fica acessivel`() = runTest {
        val dao = FakeDao()
        val cache = PersistentIntentCache(dao, scope = CoroutineScope(StandardTestDispatcher(testScheduler)))
        advanceUntilIdle()

        cache.put("o tempo hoje", CachedPlan("query_weather", """{"scope":"today"}"""))
        advanceUntilIdle()

        assertEquals(CachedPlan("query_weather", """{"scope":"today"}"""), cache.get("o tempo hoje"))
        val row = dao.rows["o tempo hoje"]
        assertEquals("query_weather", row?.toolName)
        assertEquals("""{"scope":"today"}""", row?.argumentsJson)
    }

    @Test
    fun `respeita o teto podando as entradas mais antigas no banco`() = runTest {
        val dao = FakeDao()
        var tick = 0L
        val cache = PersistentIntentCache(dao, scope = CoroutineScope(StandardTestDispatcher(testScheduler)), maxEntries = 2, now = { ++tick })
        advanceUntilIdle()

        cache.put("um", CachedPlan("query_tasks", "{}"))
        cache.put("dois", CachedPlan("query_tasks", "{}"))
        cache.put("tres", CachedPlan("query_tasks", "{}"))
        advanceUntilIdle()

        assertEquals(2, dao.rows.size)
        // A mais antiga ("um") foi podada; as duas recentes sobrevivem.
        assertNull(dao.rows["um"])
        assertEquals("dois", dao.rows["dois"]?.transcript)
        assertEquals("tres", dao.rows["tres"]?.transcript)
    }
}
