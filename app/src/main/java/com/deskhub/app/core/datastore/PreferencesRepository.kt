package com.deskhub.app.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.deskhub.app.core.design.ColorPalette
import com.deskhub.app.core.design.ThemePhase
import com.deskhub.app.core.util.ThemeSchedule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { AUTO, LIGHT, DARK }

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val palette: ColorPalette = ColorPalette.DEFAULT,
    val dawnStartHour: Int = ThemeSchedule.DEFAULT_DAWN_START_HOUR,
    val dayStartHour: Int = ThemeSchedule.DEFAULT_DAY_START_HOUR,
    val duskStartHour: Int = ThemeSchedule.DEFAULT_DUSK_START_HOUR,
    val nightStartHour: Int = ThemeSchedule.DEFAULT_NIGHT_START_HOUR,
    val keepScreenOn: Boolean = true,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "desk_hub_prefs")

class PreferencesRepository(private val context: Context) : SyncTokenStore {

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            themeMode = prefs[Keys.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.AUTO,
            palette = ColorPalette.fromName(prefs[Keys.PALETTE]),
            dawnStartHour = prefs[Keys.DAWN_START_HOUR] ?: ThemeSchedule.DEFAULT_DAWN_START_HOUR,
            dayStartHour = prefs[Keys.DAY_START_HOUR] ?: ThemeSchedule.DEFAULT_DAY_START_HOUR,
            duskStartHour = prefs[Keys.DUSK_START_HOUR] ?: ThemeSchedule.DEFAULT_DUSK_START_HOUR,
            nightStartHour = prefs[Keys.NIGHT_START_HOUR] ?: ThemeSchedule.DEFAULT_NIGHT_START_HOUR,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME] = mode.name }
    }

    suspend fun setPalette(palette: ColorPalette) {
        context.dataStore.edit { it[Keys.PALETTE] = palette.name }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    /** Grava o horario de inicio de uma fase do dia. A ordem crescente entre as
     * fases e responsabilidade da UI; aqui so limitamos a 0..23. */
    suspend fun setPhaseStartHour(phase: ThemePhase, hour: Int) {
        val key = when (phase) {
            ThemePhase.DAWN -> Keys.DAWN_START_HOUR
            ThemePhase.DAY -> Keys.DAY_START_HOUR
            ThemePhase.DUSK -> Keys.DUSK_START_HOUR
            ThemePhase.NIGHT -> Keys.NIGHT_START_HOUR
        }
        context.dataStore.edit { it[key] = hour.coerceIn(0, 23) }
    }

    // --- Sincronizacao incremental do Google Calendar ---
    // O syncToken nao e segredo (apenas um cursor da API). Fica aqui no
    // DataStore; os tokens de OAuth, esses sim sensiveis, serao guardados
    // cifrados em outra camada.

    /** Cursor da ultima sincronizacao incremental de eventos, ou null para full sync. */
    override suspend fun getSyncToken(): String? =
        context.dataStore.data.first()[Keys.GOOGLE_SYNC_TOKEN]

    override suspend fun setSyncToken(token: String) {
        context.dataStore.edit { it[Keys.GOOGLE_SYNC_TOKEN] = token }
    }

    /** Invalida o cursor, forcando uma sincronizacao completa na proxima vez. */
    override suspend fun clearSyncToken() {
        context.dataStore.edit { it.remove(Keys.GOOGLE_SYNC_TOKEN) }
    }

    /** Marca temporal do ultimo full sync, para re-ancorar a janela 1x/dia. */
    override suspend fun getLastFullSyncAt(): Long? =
        context.dataStore.data.first()[Keys.LAST_FULL_SYNC_AT]

    override suspend fun setLastFullSyncAt(epochMillis: Long) {
        context.dataStore.edit { it[Keys.LAST_FULL_SYNC_AT] = epochMillis }
    }

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val PALETTE = stringPreferencesKey("color_palette")
        val DAWN_START_HOUR = intPreferencesKey("dawn_start_hour")
        val DAY_START_HOUR = intPreferencesKey("day_start_hour")
        val DUSK_START_HOUR = intPreferencesKey("dusk_start_hour")
        val NIGHT_START_HOUR = intPreferencesKey("night_start_hour")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val GOOGLE_SYNC_TOKEN = stringPreferencesKey("google_calendar_sync_token")
        val LAST_FULL_SYNC_AT = longPreferencesKey("google_calendar_last_full_sync_at")
    }
}
