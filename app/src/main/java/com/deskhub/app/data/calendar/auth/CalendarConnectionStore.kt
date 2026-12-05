package com.deskhub.app.data.calendar.auth

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.deskhub.app.domain.calendar.CalendarConnection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Persiste apenas o estado de conexao (conectado + e-mail da conta). O token de
 * acesso nunca e guardado: o Google Play Services o gerencia e serve sob demanda.
 */
private val Context.calendarAuthDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "calendar_auth")

class CalendarConnectionStore(context: Context) {

    private val dataStore = context.applicationContext.calendarAuthDataStore

    val connection: Flow<CalendarConnection> = dataStore.data.map { prefs ->
        if (prefs[Keys.CONNECTED] == true) {
            CalendarConnection.Connected(email = prefs[Keys.EMAIL])
        } else {
            CalendarConnection.Disconnected
        }
    }

    suspend fun setConnected(email: String?) {
        dataStore.edit { prefs ->
            prefs[Keys.CONNECTED] = true
            if (email != null) prefs[Keys.EMAIL] = email
        }
    }

    suspend fun setDisconnected() {
        dataStore.edit { it.clear() }
    }

    private object Keys {
        val CONNECTED = booleanPreferencesKey("connected")
        val EMAIL = stringPreferencesKey("account_email")
    }
}
