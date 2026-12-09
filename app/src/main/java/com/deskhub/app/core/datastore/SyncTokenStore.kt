package com.deskhub.app.core.datastore

/**
 * Armazena o cursor (syncToken) da sincronizacao incremental do Google Calendar,
 * por calendario — cada calendario selecionado tem seu proprio cursor e sua
 * propria marca de full sync. Extraido em interface para o CalendarSyncEngine
 * nao depender do DataStore (ligado ao Context) e seguir testavel em JVM. A
 * implementacao real e o [PreferencesRepository].
 */
interface SyncTokenStore {
    /** Cursor da ultima sincronizacao do calendario, ou null para forcar full sync. */
    suspend fun getSyncToken(calendarId: String): String?

    suspend fun setSyncToken(calendarId: String, token: String)

    /** Invalida o cursor do calendario, forcando full sync na proxima passada. */
    suspend fun clearSyncToken(calendarId: String)

    /** Epoch millis do ultimo full sync concluido do calendario, ou null se nunca houve. */
    suspend fun getLastFullSyncAt(calendarId: String): Long?

    suspend fun setLastFullSyncAt(calendarId: String, epochMillis: Long)
}
