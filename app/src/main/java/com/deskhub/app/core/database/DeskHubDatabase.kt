package com.deskhub.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.deskhub.app.data.local.dao.CalendarDao
import com.deskhub.app.data.local.dao.EventDao
import com.deskhub.app.data.local.dao.IntentCacheDao
import com.deskhub.app.data.local.dao.NoteDao
import com.deskhub.app.data.local.dao.PendingOperationDao
import com.deskhub.app.data.local.dao.SemanticIntentCacheDao
import com.deskhub.app.data.local.dao.TaskDao
import com.deskhub.app.data.local.entity.CalendarEntity
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.IntentCacheEntity
import com.deskhub.app.data.local.entity.NoteEntity
import com.deskhub.app.data.local.entity.PendingOperationEntity
import com.deskhub.app.data.local.entity.SemanticIntentCacheEntity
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
        CalendarEntity::class,
        IntentCacheEntity::class,
        SemanticIntentCacheEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
abstract class DeskHubDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
    abstract fun eventDao(): EventDao
    abstract fun pendingOperationDao(): PendingOperationDao
    abstract fun weatherDao(): WeatherDao
    abstract fun calendarDao(): CalendarDao
    abstract fun intentCacheDao(): IntentCacheDao
    abstract fun semanticIntentCacheDao(): SemanticIntentCacheDao

    companion object {
        private const val DB_NAME = "desk_hub.db"

        fun build(context: Context): DeskHubDatabase = Room
            .databaseBuilder(context.applicationContext, DeskHubDatabase::class.java, DB_NAME)
            // Caminho de upgrade versionado preserva os dados do usuario.
            // O destrutivo fica restrito ao v1 (schema pre-weather, sem migracao
            // conhecida): so ali recriar o banco e aceitavel. Qualquer outra
            // divergencia — gap de migracao futuro, hash de schema divergente ou
            // downgrade — passa a falhar alto na abertura em vez de apagar os
            // dados em silencio. Tasks e notas sao locais (sem sync), entao um
            // wipe silencioso seria perda permanente.
            .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
            .fallbackToDestructiveMigrationFrom(1)
            .build()
    }
}
