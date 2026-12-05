package com.deskhub.app.data.spotify

/**
 * Armazenamento dos dados de OAuth do Spotify. Abstraido como interface para
 * ser testavel na JVM: a implementacao de producao cifra em repouso via
 * Android Keystore, enquanto os testes usam um fake em memoria.
 *
 * Alem dos tokens, guarda o code_verifier e o state do PKCE enquanto o fluxo
 * de autorizacao acontece no navegador - eles precisam sobreviver a uma
 * eventual morte do processo durante o round-trip.
 */
interface SpotifyTokenStorage {
    var accessToken: String?
    var refreshToken: String?
    /** Epoch em ms em que o access token expira. 0 quando ausente. */
    var expiresAtEpochMs: Long

    var pendingState: String?
    var pendingCodeVerifier: String?

    /** Apaga tokens e dados pendentes (logout/revogacao). */
    fun clear()
}
