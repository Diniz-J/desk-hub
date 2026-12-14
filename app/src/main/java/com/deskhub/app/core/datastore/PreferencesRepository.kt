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

/**
 * Preferencias do assistente de voz, nao sensiveis (a chave BYOK e sensivel e fica
 * cifrada no AssistantConfigStore). [tapToTalkEnabled] desliga o toque-para-falar
 * quando a wake word assumir. [userName] e como o assistente trata a pessoa;
 * [assistantName] e a identidade dele. [wakeWord]/[wakeWordEnabled] guardam o
 * gatilho (a deteccao em si vem numa fatia futura).
 */
data class AssistantPreferences(
    val tapToTalkEnabled: Boolean = true,
    val userName: String = "",
    val assistantName: String = "",
    val wakeWord: String = "",
    val wakeWordEnabled: Boolean = false,
    // Lembrete falado antes de um evento (iniciativa de fala). Desligado por
    // padrao: voz nao solicitada e intrusiva, a pessoa liga quando quiser.
    val spokenRemindersEnabled: Boolean = false,
    // Voz neural (TTS via modelo de audio BYOK). Ligada por padrao; desligar faz
    // o assistente usar o TTS do Android, que nao consome credito.
    val neuralVoiceEnabled: Boolean = true,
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

    val assistantPreferences: Flow<AssistantPreferences> = context.dataStore.data.map { prefs ->
        AssistantPreferences(
            tapToTalkEnabled = prefs[Keys.TAP_TO_TALK] ?: true,
            userName = prefs[Keys.USER_NAME].orEmpty(),
            assistantName = prefs[Keys.ASSISTANT_NAME].orEmpty(),
            wakeWord = prefs[Keys.WAKE_WORD].orEmpty(),
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            spokenRemindersEnabled = prefs[Keys.SPOKEN_REMINDERS] ?: false,
            neuralVoiceEnabled = prefs[Keys.NEURAL_VOICE] ?: true,
        )
    }

    suspend fun setTapToTalkEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TAP_TO_TALK] = enabled }
    }

    suspend fun setUserName(name: String) {
        context.dataStore.edit { it[Keys.USER_NAME] = name.trim() }
    }

    suspend fun setAssistantName(name: String) {
        context.dataStore.edit { it[Keys.ASSISTANT_NAME] = name.trim() }
    }

    suspend fun setWakeWord(phrase: String) {
        context.dataStore.edit { it[Keys.WAKE_WORD] = phrase.trim() }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun setSpokenRemindersEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPOKEN_REMINDERS] = enabled }
    }

    suspend fun setNeuralVoiceEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NEURAL_VOICE] = enabled }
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

    /** Cursor da ultima sincronizacao incremental do calendario, ou null para full sync. */
    override suspend fun getSyncToken(calendarId: String): String? =
        context.dataStore.data.first()[Keys.syncToken(calendarId)]

    override suspend fun setSyncToken(calendarId: String, token: String) {
        context.dataStore.edit { it[Keys.syncToken(calendarId)] = token }
    }

    /** Invalida o cursor do calendario, forcando full sync na proxima vez. */
    override suspend fun clearSyncToken(calendarId: String) {
        context.dataStore.edit { it.remove(Keys.syncToken(calendarId)) }
    }

    /** Marca temporal do ultimo full sync do calendario, para re-ancorar a janela 1x/dia. */
    override suspend fun getLastFullSyncAt(calendarId: String): Long? =
        context.dataStore.data.first()[Keys.lastFullSyncAt(calendarId)]

    override suspend fun setLastFullSyncAt(calendarId: String, epochMillis: Long) {
        context.dataStore.edit { it[Keys.lastFullSyncAt(calendarId)] = epochMillis }
    }

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val PALETTE = stringPreferencesKey("color_palette")
        val DAWN_START_HOUR = intPreferencesKey("dawn_start_hour")
        val DAY_START_HOUR = intPreferencesKey("day_start_hour")
        val DUSK_START_HOUR = intPreferencesKey("dusk_start_hour")
        val NIGHT_START_HOUR = intPreferencesKey("night_start_hour")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")

        // Assistente de voz (preferencias nao sensiveis).
        val TAP_TO_TALK = booleanPreferencesKey("assistant_tap_to_talk_enabled")
        val USER_NAME = stringPreferencesKey("assistant_user_name")
        val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        val WAKE_WORD = stringPreferencesKey("assistant_wake_word")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("assistant_wake_word_enabled")
        val SPOKEN_REMINDERS = booleanPreferencesKey("assistant_spoken_reminders_enabled")
        val NEURAL_VOICE = booleanPreferencesKey("assistant_neural_voice_enabled")

        // Cursor e marca de full sync por calendario: a chave inclui o calendarId.
        fun syncToken(calendarId: String) =
            stringPreferencesKey("google_calendar_sync_token_$calendarId")

        fun lastFullSyncAt(calendarId: String) =
            longPreferencesKey("google_calendar_last_full_sync_at_$calendarId")
    }
}
