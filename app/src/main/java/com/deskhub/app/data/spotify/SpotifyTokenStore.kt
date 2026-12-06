package com.deskhub.app.data.spotify

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Implementacao de [SpotifyTokenStorage] que cifra os valores em repouso com
 * EncryptedSharedPreferences (chave no Android Keystore). O refresh token e a
 * credencial sensivel do fluxo PKCE - nao ha Client Secret - entao fica cifrado
 * e nunca e exposto a UI.
 */
class SpotifyTokenStore(context: Context) : SpotifyTokenStorage {

    private val prefs: SharedPreferences = run {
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

    override var accessToken: String?
        get() = prefs.getString(KEY_ACCESS, null)
        set(value) = prefs.edit().putStringOrRemove(KEY_ACCESS, value).apply()

    override var refreshToken: String?
        get() = prefs.getString(KEY_REFRESH, null)
        set(value) = prefs.edit().putStringOrRemove(KEY_REFRESH, value).apply()

    override var expiresAtEpochMs: Long
        get() = prefs.getLong(KEY_EXPIRES_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_EXPIRES_AT, value).apply()

    override var pendingState: String?
        get() = prefs.getString(KEY_STATE, null)
        set(value) = prefs.edit().putStringOrRemove(KEY_STATE, value).apply()

    override var pendingCodeVerifier: String?
        get() = prefs.getString(KEY_VERIFIER, null)
        set(value) = prefs.edit().putStringOrRemove(KEY_VERIFIER, value).apply()

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private fun SharedPreferences.Editor.putStringOrRemove(
        key: String,
        value: String?,
    ): SharedPreferences.Editor = if (value == null) remove(key) else putString(key, value)

    private companion object {
        // Excluido do backup em res/xml/backup_rules.xml e
        // res/xml/data_extraction_rules.xml: a chave fica no Keystore local.
        const val PREFS_NAME = "spotify_tokens"
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
        const val KEY_STATE = "pending_state"
        const val KEY_VERIFIER = "pending_code_verifier"
    }
}
