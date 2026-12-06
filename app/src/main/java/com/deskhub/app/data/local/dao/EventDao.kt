package com.deskhub.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.deskhub.app.data.local.entity.EventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    // A UI nunca ve eventos em PENDING_DELETE: a linha e preservada ate o Google
    // confirmar a exclusao, mas ja some da agenda.
    @Query("SELECT * FROM events WHERE syncState != 'PENDING_DELETE' ORDER BY startAt ASC")
    fun observeAll(): Flow<List<EventEntity>>

    @Query(
        "SELECT * FROM events WHERE syncState != 'PENDING_DELETE' AND endAt >= :from " +
            "ORDER BY startAt ASC",
    )
    fun observeUpcoming(from: Long): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun getById(id: Long): EventEntity?

    @Upsert
    suspend fun upsert(event: EventEntity): Long

    @Query("UPDATE events SET syncState = :syncState WHERE id = :id")
    suspend fun markSyncState(id: Long, syncState: String)

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun hardDelete(id: Long)
}
