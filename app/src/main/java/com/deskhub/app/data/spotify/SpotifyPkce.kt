package com.deskhub.app.data.spotify

import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Helpers do PKCE (RFC 7636) e montagem da URL de autorizacao. Funcoes puras,
 * testaveis na JVM. Usa java.util.Base64 URL-safe sem padding (disponivel no
 * minSdk 26), como exige o Spotify.
 */
object SpotifyPkce {

    private val encoder = Base64.getUrlEncoder().withoutPadding()

    /** code_verifier: 64 bytes aleatorios em base64url (dentro de 43..128 chars). */
    fun generateCodeVerifier(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(64)
        random.nextBytes(bytes)
        return encoder.encodeToString(bytes)
    }

    /** code_challenge = base64url(SHA-256(code_verifier)). */
    fun codeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return encoder.encodeToString(digest)
    }

    /** state anti-CSRF: 32 bytes aleatorios em base64url. */
    fun generateState(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return encoder.encodeToString(bytes)
    }

    /** Monta a URL da pagina oficial de autorizacao do Spotify. */
    fun authorizationUrl(
        clientId: String,
        redirectUri: String,
        scopes: List<String>,
        codeChallenge: String,
        state: String,
    ): String {
        val params = linkedMapOf(
            "client_id" to clientId,
            "response_type" to "code",
            "redirect_uri" to redirectUri,
            "code_challenge_method" to "S256",
            "code_challenge" to codeChallenge,
            "state" to state,
            "scope" to scopes.joinToString(" "),
        )
        val query = params.entries.joinToString("&") { (k, v) ->
            "$k=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "${SpotifyAuthApi.AUTHORIZE_URL}?$query"
    }
}
