package com.deskhub.app.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v2 -> v3: habilita a sincronizacao de compromissos com o Google Calendar.
 *
 * Acrescenta a "events" os campos de fuso, dia inteiro, ETag, estado de
 * sincronizacao e hora da ultima alteracao local, e cria a fila persistente
 * "pending_operations". Migracao nao destrutiva: os eventos locais existentes
 * sao preservados e marcados como PENDING_CREATE, para subirem ao Google na
 * primeira sincronizacao apos a conta ser conectada.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN timeZone TEXT NOT NULL DEFAULT 'UTC'")
        db.execSQL("ALTER TABLE events ADD COLUMN isAllDay INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE events ADD COLUMN etag TEXT")
        db.execSQL("ALTER TABLE events ADD COLUMN syncState TEXT NOT NULL DEFAULT 'PENDING_CREATE'")
        db.execSQL("ALTER TABLE events ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        // Carimba os eventos ja existentes com o instante da migracao.
        db.execSQL("UPDATE events SET updatedAt = CAST(strftime('%s', 'now') AS INTEGER) * 1000")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_events_syncState ON events(syncState)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pending_operations (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                eventId INTEGER NOT NULL,
                type TEXT NOT NULL,
                externalId TEXT,
                attempts INTEGER NOT NULL DEFAULT 0,
                lastAttemptAt INTEGER,
                lastError TEXT,
                state TEXT NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_pending_operations_eventId " +
                "ON pending_operations(eventId)",
        )
    }
}
