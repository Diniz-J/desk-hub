package com.deskhub.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.deskhub.app.data.local.dao.EventDao
import com.deskhub.app.data.local.dao.NoteDao
import com.deskhub.app.data.local.dao.PendingOperationDao
import com.deskhub.app.data.local.dao.TaskDao
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.NoteEntity
import com.deskhub.app.data.local.entity.PendingOperationEntity
import com.deskhub.app.data.local.entity.TaskEntity
import com.deskhub.app.data.weather.local.SelectedLocationEntity
import com.deskhub.app.data.weather.local.WeatherCacheEntity
import com.deskhub.app.data.weather.local.WeatherDao

@Database(
    entities = [
        NoteEntity::class,
        TaskEntity::class,
        EventEntity::class,
        PendingOperationEntity::class,
        SelectedLocationEntity::class,
        WeatherCacheEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class DeskHubDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
    abstract fun eventDao(): EventDao
    abstract fun pendingOperationDao(): PendingOperationDao
    abstract fun weatherDao(): WeatherDao

    companion object {
        private const val DB_NAME = "desk_hub.db"

        fun build(context: Context): DeskHubDatabase = Room
            .databaseBuilder(context.applicationContext, DeskHubDatabase::class.java, DB_NAME)
            // Caminho de upgrade versionado preserva os dados do usuario. O
            // fallback destrutivo fica so como rede de seguranca para esquemas
            // antigos sem migracao conhecida (ex.: v1 pre-weather).
            .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
            .fallbackToDestructiveMigration()
            .build()
    }
}
