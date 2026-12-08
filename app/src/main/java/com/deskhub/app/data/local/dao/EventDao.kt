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

    // Janela fechada [from, to): eventos que ainda nao terminaram (endAt >= from)
    // e que comecam antes do teto (startAt < to). Usada pela agenda, que mostra
    // apenas os proximos dias.
    @Query(
        "SELECT * FROM events WHERE syncState != 'PENDING_DELETE' " +
            "AND endAt >= :from AND startAt < :to ORDER BY startAt ASC",
    )
    fun observeInRange(from: Long, to: Long): Flow<List<EventEntity>>

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun getById(id: Long): EventEntity?

    // Casa um evento vindo do Google (pull) com a linha local pelo id do Google,
    // independentemente da origem (um evento criado localmente e ja sincronizado
    // tambem carrega externalId).
    @Query("SELECT * FROM events WHERE externalId = :externalId LIMIT 1")
    suspend fun getByExternalId(externalId: String): EventEntity?

    // Todas as ocorrencias materializadas de uma serie, para excluir a serie
    // inteira de uma vez.
    @Query("SELECT * FROM events WHERE seriesId = :seriesId")
    suspend fun getBySeriesId(seriesId: String): List<EventEntity>

    @Upsert
    suspend fun upsert(event: EventEntity): Long

    @Query("UPDATE events SET syncState = :syncState WHERE id = :id")
    suspend fun markSyncState(id: Long, syncState: String)

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun hardDelete(id: Long)

    // Retencao: remove do disco eventos ja sincronizados que estao fora da janela
    // [from, to) (comecam em/depois de :to, ou terminaram antes de :from). Nao
    // toca em alteracoes locais pendentes, conflitos nem eventos criados
    // localmente ainda nao sincronizados — esses so saem pelos fluxos proprios.
    // Ocorrencias de uma serie (seriesId != null) tambem sao preservadas: senao
    // as de fora da janela seriam podadas e voltariam no re-pull sem o seriesId,
    // quebrando o "excluir a serie inteira".
    @Query(
        "DELETE FROM events WHERE syncState = 'SYNCED' AND seriesId IS NULL " +
            "AND (startAt >= :to OR endAt < :from)",
    )
    suspend fun purgeSyncedOutsideWindow(from: Long, to: Long)

    @Query("SELECT COUNT(*) FROM events WHERE syncState = 'CONFLICT'")
    fun observeConflictCount(): Flow<Int>

    @Query("SELECT * FROM events WHERE syncState = 'CONFLICT' ORDER BY startAt ASC")
    fun observeConflicts(): Flow<List<EventEntity>>
}
