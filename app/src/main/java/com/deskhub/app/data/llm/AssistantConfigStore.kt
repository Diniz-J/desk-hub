package com.deskhub.app.data.llm

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.deskhub.app.features.voice.llm.AssistantConfig

/**
 * Guarda a config BYOK do assistente (base URL, chave, modelo) cifrada em repouso
 * com EncryptedSharedPreferences (chave no Android Keystore). A API key e a
 * credencial sensivel — fica cifrada, nunca em log/crash. Espelha o
 * [com.deskhub.app.data.spotify.SpotifyTokenStore].
 *
 * O arquivo e excluido do backup (ver res/xml/backup_rules.xml e
 * data_extraction_rules.xml): restaurar o blob em outro device so entrega dado
 * indecifravel, entao a pessoa reconfigura a chave.
 */
class AssistantConfigStore(context: Context) {

    // Preguicoso: EncryptedSharedPreferences.create abre o Keystore (trabalho de
    // verdade) e nao precisa acontecer no cold start.
    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    /** Config salva, ou null quando nunca foi configurada (ou esta incompleta). */
    fun load(): AssistantConfig? {
        val base = prefs.getString(KEY_BASE_URL, null) ?: return null
        val key = prefs.getString(KEY_API_KEY, null) ?: return null
        val model = prefs.getString(KEY_MODEL, null) ?: return null
        val config = AssistantConfig(base, key, model)
        return config.takeIf { it.isUsable }
    }

    fun save(config: AssistantConfig) {
        prefs.edit()
            .putString(KEY_BASE_URL, config.baseUrl)
            .putString(KEY_API_KEY, config.apiKey)
            .putString(KEY_MODEL, config.model)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    val isConfigured: Boolean get() = load() != null

    private companion object {
        const val PREFS_NAME = "assistant_config"
        const val KEY_BASE_URL = "base_url"
        const val KEY_API_KEY = "api_key"
        const val KEY_MODEL = "model"
    }
}
