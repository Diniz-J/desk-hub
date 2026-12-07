package com.deskhub.app.core.datastore

/**
 * Armazena o cursor (syncToken) da sincronizacao incremental do Google Calendar.
 * Extraido em interface para o CalendarSyncEngine nao depender do DataStore
 * (ligado ao Context) e seguir testavel em JVM. A implementacao real e o
 * [PreferencesRepository].
 */
interface SyncTokenStore {
    /** Cursor da ultima sincronizacao, ou null para forcar um full sync. */
    suspend fun getSyncToken(): String?

    suspend fun setSyncToken(token: String)

    /** Invalida o cursor, forcando full sync na proxima passada. */
    suspend fun clearSyncToken()

    /** Epoch millis do ultimo full sync concluido, ou null se nunca houve. */
    suspend fun getLastFullSyncAt(): Long?

    suspend fun setLastFullSyncAt(epochMillis: Long)
}
