package com.deskhub.app.data.weather.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Acesso ao cache de clima: localizacao selecionada e ultimo forecast. Ambos
 * sao linha unica (id fixo = 0), entao o upsert com REPLACE sobrescreve o
 * valor anterior.
 */
@Dao
interface WeatherDao {
    @Query("SELECT * FROM weather_selected_location WHERE id = 0")
    suspend fun getSelectedLocation(): SelectedLocationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSelectedLocation(entity: SelectedLocationEntity)

    @Query("SELECT * FROM weather_cache WHERE id = 0")
    suspend fun getCache(): WeatherCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCache(entity: WeatherCacheEntity)
}
