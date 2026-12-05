package com.deskhub.app.data.spotify

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException
import retrofit2.HttpException

/**
 * Centraliza o ciclo de vida dos tokens do Spotify: guarda o estado de conexao,
 * renova o access token com o refresh token (PKCE, sem secret) e detecta
 * revogacao. E a unica porta para obter um access token valido - o interceptor
 * e o authenticator do OkHttp chamam aqui.
 */
class SpotifyTokenManager(
    private val storage: SpotifyTokenStorage,
    private val authApi: SpotifyAuthApi,
    private val clientId: String,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val refreshMutex = Mutex()

    private val _connected = MutableStateFlow(storage.refreshToken != null)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    fun isConnected(): Boolean = storage.refreshToken != null

    /** Persiste os tokens recebidos; mantem o refresh anterior se nao vier novo. */
    fun saveTokens(response: com.deskhub.app.data.spotify.dto.TokenResponseDto) {
        storage.accessToken = response.accessToken
        response.refreshToken?.let { storage.refreshToken = it }
        storage.expiresAtEpochMs = now() + response.expiresIn * 1000L
        _connected.value = storage.refreshToken != null
    }

    fun clear() {
        storage.clear()
        _connected.value = false
    }

    /**
     * Retorna um access token valido, renovando se estiver proximo de expirar.
     * null quando nao ha conexao ou o refresh falhou de forma definitiva.
     */
    suspend fun validAccessToken(): String? {
        val current = storage.accessToken
        if (current != null && now() < storage.expiresAtEpochMs - EXPIRY_SKEW_MS) {
            return current
        }
        return refresh()
    }

    /** Forca a renovacao do access token. Serializada por mutex. */
    suspend fun refresh(): String? = refreshMutex.withLock {
        // Outra corrotina pode ter renovado enquanto esperavamos o lock.
        val fresh = storage.accessToken
        if (fresh != null && now() < storage.expiresAtEpochMs - EXPIRY_SKEW_MS) {
            return fresh
        }
        val refreshToken = storage.refreshToken ?: return null
        try {
            val response = authApi.refreshToken(refreshToken = refreshToken, clientId = clientId)
            saveTokens(response)
            storage.accessToken
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            // 400/401 no refresh = autorizacao revogada ou refresh token invalido:
            // desconecta para a UI pedir nova autorizacao.
            if (e.code() == 400 || e.code() == 401) clear()
            null
        } catch (e: Throwable) {
            // Falha transitoria (rede): mantem a conexao para tentar depois.
            null
        }
    }

    private companion object {
        // Renova com folga para evitar usar um token que expira no meio da chamada.
        const val EXPIRY_SKEW_MS = 60_000L
    }
}
