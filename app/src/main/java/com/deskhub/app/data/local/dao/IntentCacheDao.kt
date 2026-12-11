package com.deskhub.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.deskhub.app.data.local.entity.IntentCacheEntity

/**
 * Acesso ao cache de aprendizado persistente. O upsert com REPLACE renova a
 * entrada (e o [IntentCacheEntity.updatedAt]) quando o mesmo transcript resolve
 * de novo; [trim] aplica o teto LRU apagando as mais antigas.
 */
@Dao
interface IntentCacheDao {
    @Query("SELECT * FROM intent_cache")
    suspend fun loadAll(): List<IntentCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: IntentCacheEntity)

    // Mantem so as [maxEntries] mais recentes por updatedAt; apaga o resto.
    @Query(
        "DELETE FROM intent_cache WHERE transcript NOT IN (" +
            "SELECT transcript FROM intent_cache ORDER BY updatedAt DESC LIMIT :maxEntries)",
    )
    suspend fun trim(maxEntries: Int)
}
