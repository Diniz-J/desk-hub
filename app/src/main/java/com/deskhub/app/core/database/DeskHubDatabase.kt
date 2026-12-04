package com.deskhub.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.deskhub.app.data.local.dao.EventDao
import com.deskhub.app.data.local.dao.NoteDao
import com.deskhub.app.data.local.dao.TaskDao
import com.deskhub.app.data.local.entity.EventEntity
import com.deskhub.app.data.local.entity.NoteEntity
import com.deskhub.app.data.local.entity.TaskEntity

@Database(
    entities = [NoteEntity::class, TaskEntity::class, EventEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class DeskHubDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
    abstract fun eventDao(): EventDao

    companion object {
        private const val DB_NAME = "desk_hub.db"

        fun build(context: Context): DeskHubDatabase = Room
            .databaseBuilder(context.applicationContext, DeskHubDatabase::class.java, DB_NAME)
            .fallbackToDestructiveMigration()
            .build()
    }
}
