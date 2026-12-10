package com.deskhub.app.data.llm

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Guarda a chave BYOK da busca na web (Tavily) cifrada em repouso com
 * EncryptedSharedPreferences (chave no Android Keystore). Espelha o
 * [AssistantConfigStore]; aqui so ha uma credencial (a URL da Tavily e fixa).
 *
 * O arquivo e excluido do backup (ver res/xml/backup_rules.xml e
 * data_extraction_rules.xml): restaurar o blob em outro device so entrega dado
 * indecifravel, entao a pessoa reconfigura a chave.
 */
class WebSearchConfigStore(context: Context) {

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

    /** Chave salva, ou null quando nunca foi configurada (ou esta em branco). */
    fun load(): String? = prefs.getString(KEY_API_KEY, null)?.takeIf { it.isNotBlank() }

    fun save(apiKey: String) {
        prefs.edit().putString(KEY_API_KEY, apiKey).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    val isConfigured: Boolean get() = load() != null

    private companion object {
        const val PREFS_NAME = "web_search_config"
        const val KEY_API_KEY = "api_key"
    }
}
