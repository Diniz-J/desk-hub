package com.deskhub.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.deskhub.app.data.local.entity.SemanticIntentCacheEntity

/**
 * Acesso ao cache semantico persistente. Espelha o [IntentCacheDao]: upsert com
 * REPLACE renova a entrada e [trim] aplica o teto LRU por updatedAt.
 */
@Dao
interface SemanticIntentCacheDao {
    @Query("SELECT * FROM semantic_intent_cache")
    suspend fun loadAll(): List<SemanticIntentCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SemanticIntentCacheEntity)

    @Query(
        "DELETE FROM semantic_intent_cache WHERE transcript NOT IN (" +
            "SELECT transcript FROM semantic_intent_cache ORDER BY updatedAt DESC LIMIT :maxEntries)",
    )
    suspend fun trim(maxEntries: Int)
}
