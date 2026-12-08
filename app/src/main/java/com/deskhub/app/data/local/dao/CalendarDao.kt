package com.deskhub.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.deskhub.app.data.local.entity.CalendarEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CalendarDao {
    @Query("SELECT * FROM calendars ORDER BY summary ASC")
    fun observeAll(): Flow<List<CalendarEntity>>

    @Query("SELECT * FROM calendars")
    suspend fun getAll(): List<CalendarEntity>

    // Calendarios que o usuario escolheu sincronizar: a base do pull multi-calendario.
    @Query("SELECT * FROM calendars WHERE selected = 1")
    suspend fun getSelected(): List<CalendarEntity>

    @Query("SELECT * FROM calendars WHERE id = :id")
    suspend fun getById(id: String): CalendarEntity?

    @Upsert
    suspend fun upsert(calendar: CalendarEntity)

    @Upsert
    suspend fun upsertAll(calendars: List<CalendarEntity>)

    @Query("UPDATE calendars SET selected = :selected WHERE id = :id")
    suspend fun setSelected(id: String, selected: Boolean)

    // Remove calendarios que sumiram da conta (nao vieram no ultimo calendarList).
    @Query("DELETE FROM calendars WHERE id NOT IN (:ids)")
    suspend fun deleteNotIn(ids: List<String>)
}
