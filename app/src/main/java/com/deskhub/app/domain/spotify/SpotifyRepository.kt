package com.deskhub.app.domain.spotify

import kotlinx.coroutines.flow.StateFlow

/**
 * Contrato da integracao Spotify. A implementacao fala com a Web API via OAuth
 * 2.0 (Authorization Code + PKCE, sem Client Secret) e centraliza autenticacao,
 * renovacao de token e mapeamento dos dados. Metodos de leitura e controle
 * retornam [Result] para o chamador decidir o fallback sem lidar com excecoes.
 *
 * A integracao e tolerante a falhas: erros de rede/token nao lancam, viram
 * failure, e nunca derrubam o resto do DeskHub.
 */
interface SpotifyRepository {

    /**
     * false quando o build saiu sem SPOTIFY_CLIENT_ID (ausente no
     * local.properties e no ambiente). Sem ele nao ha fluxo de OAuth possivel,
     * e a UI avisa em vez de abrir uma pagina de erro do Spotify.
     */
    val isConfigured: Boolean

    /** true enquanto ha refresh token valido armazenado. Reage a conexao/logout. */
    val connected: StateFlow<Boolean>

    /**
     * Motivo da ultima autorizacao que nao deu certo, ou null. Zerado quando o
     * usuario comeca uma nova tentativa ([createAuthorizationUrl]) e quando uma
     * autorizacao conclui.
     */
    val authError: StateFlow<SpotifyAuthError?>

    /**
     * Monta a URL de autorizacao do Spotify (pagina oficial) e guarda o
     * code_verifier e o state do PKCE para validar o retorno. O chamador abre
     * essa URL no navegador.
     */
    suspend fun createAuthorizationUrl(): String

    /**
     * Processa o redirect do OAuth (deskhub://spotify-callback?...), valida o
     * state e troca o code por tokens. Em sucesso, [connected] passa a true.
     */
    suspend fun completeAuthorization(callbackUri: String): Result<Unit>

    /** Descarta tokens e desconecta a conta. */
    suspend fun disconnect()

    /** Reproducao atual, ou null quando nao ha nada tocando (HTTP 204). */
    suspend fun getPlaybackState(): Result<PlaybackState?>

    /** Busca faixas por texto (nome e/ou artista). Lista vazia = nada encontrado. */
    suspend fun search(query: String, limit: Int = 5): Result<List<TrackInfo>>

    /** Toca a faixa do [uri] (formato spotify:track:...). */
    suspend fun playTrack(uri: String): Result<Unit>

    /** Dispositivos disponiveis no Spotify Connect. */
    suspend fun getDevices(): Result<List<PlaybackDevice>>

    /** Fila atual (faixa em reproducao + proximas). */
    suspend fun getQueue(): Result<PlaybackQueue>

    suspend fun play(): Result<Unit>
    suspend fun pause(): Result<Unit>
    suspend fun next(): Result<Unit>
    suspend fun previous(): Result<Unit>

    /** Ajusta o volume (0..100) quando o dispositivo suporta. */
    suspend fun setVolume(percent: Int): Result<Unit>

    /** Transfere a reproducao para outro dispositivo do Spotify Connect. */
    suspend fun transferPlayback(deviceId: String): Result<Unit>
}
