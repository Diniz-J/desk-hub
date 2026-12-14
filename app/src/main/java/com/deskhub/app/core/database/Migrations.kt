package com.deskhub.app.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v2 -> v3: habilita a sincronizacao de compromissos com o Google Calendar.
 *
 * Acrescenta a "events" os campos de fuso, dia inteiro, ETag, estado de
 * sincronizacao e hora da ultima alteracao local, e cria a fila persistente
 * "pending_operations". Migracao nao destrutiva: os eventos locais existentes
 * sao preservados e marcados como PENDING_CREATE, e para cada um e enfileirada
 * uma operacao CREATE — o push so drena "pending_operations", entao sem essa
 * fila os eventos antigos nunca subiriam ao Google. Eventos ja vinculados
 * (com externalId) ficam como SYNCED e nao sao reenfileirados.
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
        // Eventos ja vinculados ao Google (tem externalId) ja estao sincronizados.
        db.execSQL("UPDATE events SET syncState = 'SYNCED' WHERE externalId IS NOT NULL")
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
        // Enfileira um CREATE para cada evento local ainda nao enviado ao Google.
        // Cumpre a intencao da migracao: esses eventos sobem na primeira
        // sincronizacao apos a conta ser conectada.
        db.execSQL(
            """
            INSERT INTO pending_operations (eventId, type, externalId, state, createdAt)
            SELECT id, 'CREATE', NULL, 'PENDING', CAST(strftime('%s', 'now') AS INTEGER) * 1000
            FROM events WHERE externalId IS NULL
            """.trimIndent(),
        )
    }
}

/**
 * v3 -> v4: eventos recorrentes criados no app. Acrescenta a "events" a coluna
 * "seriesId", que agrupa as ocorrencias materializadas de uma mesma serie (null
 * nos eventos avulsos ja existentes). O indice espelha o gerado pela entidade
 * (index_events_seriesId) para o Room validar o schema na abertura. Migracao
 * nao destrutiva: nenhuma linha existente muda de valor.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN seriesId TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_events_seriesId ON events(seriesId)")
    }
}

/**
 * v4 -> v5: sincronizacao de varios calendarios. Acrescenta a "events" a coluna
 * "calendarId" (null nos eventos existentes, tratados como o primary) e cria a
 * tabela "calendars", que lista os calendarios da conta e guarda quais o usuario
 * escolheu sincronizar. Migracao nao destrutiva: nenhuma linha existente muda.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN calendarId TEXT")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS calendars (
                id TEXT NOT NULL,
                summary TEXT NOT NULL,
                colorHex TEXT,
                accessRole TEXT NOT NULL,
                selected INTEGER NOT NULL,
                PRIMARY KEY(id)
            )
            """.trimIndent(),
        )
    }
}

/**
 * v5 -> v6: cache de aprendizado persistente do assistente. Cria a tabela
 * "intent_cache", que guarda o plano de consultas cacheaveis ja resolvidas pelo
 * LLM para reusa-las local apos reiniciar. Migracao nao destrutiva: so cria a
 * tabela, nenhuma linha existente muda.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS intent_cache (
                transcript TEXT NOT NULL,
                toolName TEXT NOT NULL,
                argumentsJson TEXT NOT NULL,
                updatedAt INTEGER NOT NULL,
                PRIMARY KEY(transcript)
            )
            """.trimIndent(),
        )
    }
}

/**
 * v6 -> v7: cache SEMANTICO do assistente. Cria a tabela "semantic_intent_cache",
 * que guarda o plano de uma consulta cacheavel junto com o embedding do transcript
 * para reusar por similaridade, nao so no pedido identico. Tabela separada da
 * "intent_cache" (cache exato, caminho rapido). Migracao nao destrutiva: so cria a
 * tabela, nenhuma linha existente muda.
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS semantic_intent_cache (
                transcript TEXT NOT NULL,
                toolName TEXT NOT NULL,
                argumentsJson TEXT NOT NULL,
                embedding BLOB NOT NULL,
                updatedAt INTEGER NOT NULL,
                PRIMARY KEY(transcript)
            )
            """.trimIndent(),
        )
    }
}
