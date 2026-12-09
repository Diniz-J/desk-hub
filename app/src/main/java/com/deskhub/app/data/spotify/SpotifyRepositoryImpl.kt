package com.deskhub.app.data.spotify

import com.deskhub.app.data.spotify.dto.DeviceDto
import com.deskhub.app.data.spotify.dto.PlaybackDto
import com.deskhub.app.data.spotify.dto.PlayUrisBody
import com.deskhub.app.data.spotify.dto.TrackDto
import com.deskhub.app.data.spotify.dto.TransferPlaybackBody
import com.deskhub.app.domain.spotify.PlaybackContent
import com.deskhub.app.domain.spotify.PlaybackDevice
import com.deskhub.app.domain.spotify.PlaybackQueue
import com.deskhub.app.domain.spotify.PlaybackState
import com.deskhub.app.domain.spotify.PlaybackStatus
import com.deskhub.app.domain.spotify.QueueTrack
import com.deskhub.app.domain.spotify.SpotifyAuthError
import com.deskhub.app.domain.spotify.SpotifyError
import com.deskhub.app.domain.spotify.SpotifyRepository
import com.deskhub.app.domain.spotify.TrackInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import retrofit2.Response
import java.net.URLDecoder
import kotlin.coroutines.cancellation.CancellationException

/**
 * Implementacao da integracao Spotify sobre a Web API. Centraliza OAuth (PKCE),
 * renovacao de token (via [SpotifyTokenManager]) e mapeamento DTO -> dominio.
 * Toda leitura/comando volta como [Result] e nunca lanca para o chamador.
 */
class SpotifyRepositoryImpl(
    private val api: SpotifyApi,
    private val authApi: SpotifyAuthApi,
    private val tokenManager: SpotifyTokenManager,
    private val storage: SpotifyTokenStorage,
    private val clientId: String,
    private val redirectUri: String,
) : SpotifyRepository {

    override val isConfigured: Boolean = clientId.isNotBlank()

    override val connected: StateFlow<Boolean> = tokenManager.connected

    private val _authError = MutableStateFlow<SpotifyAuthError?>(null)
    override val authError: StateFlow<SpotifyAuthError?> = _authError.asStateFlow()

    override suspend fun createAuthorizationUrl(): String {
        // Tentativa nova: o motivo da anterior deixa de interessar.
        _authError.value = null
        val verifier = SpotifyPkce.generateCodeVerifier()
        val state = SpotifyPkce.generateState()
        storage.pendingCodeVerifier = verifier
        storage.pendingState = state
        return SpotifyPkce.authorizationUrl(
            clientId = clientId,
            redirectUri = redirectUri,
            scopes = SpotifyAuthApi.SCOPES,
            codeChallenge = SpotifyPkce.codeChallenge(verifier),
            state = state,
        )
    }

    override suspend fun completeAuthorization(callbackUri: String): Result<Unit> =
        runCatchingSpotify { authorize(callbackUri) }
            .onFailure { failure ->
                // Callback de outra origem (AuthFailure ausente) nao vira recado
                // na tela: nao e o fluxo do usuario.
                (failure as? AuthFailure)?.let { _authError.value = it.reason }
            }
            .onSuccess { _authError.value = null }

    private suspend fun authorize(callbackUri: String) {
        val params = parseQuery(callbackUri)

        // O state vem primeiro, inclusive antes de olhar "error": a Activity de
        // redirect e exported, e um callback de outra origem nao pode encerrar o
        // fluxo que o usuario tem em andamento.
        val expectedState = storage.pendingState
        if (expectedState == null || params["state"] != expectedState) {
            error("State do OAuth nao confere")
        }

        // Daqui em diante o callback e nosso. state e code_verifier sao de uso
        // unico: saem do disco qualquer que seja o desfecho.
        try {
            params["error"]?.let {
                throw AuthFailure(SpotifyAuthError.Denied, "Autorizacao negada: $it")
            }
            val code = params["code"]?.takeIf { it.isNotBlank() }
                ?: throw AuthFailure(SpotifyAuthError.ExchangeFailed, "Callback sem code")
            val verifier = storage.pendingCodeVerifier
                ?: throw AuthFailure(SpotifyAuthError.ExchangeFailed, "code_verifier ausente")

            val response = authApi.exchangeCode(
                code = code,
                redirectUri = redirectUri,
                clientId = clientId,
                codeVerifier = verifier,
            )
            tokenManager.saveTokens(response)
        } catch (e: AuthFailure) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Rede fora, client id invalido, code expirado: para o usuario e a
            // mesma coisa - a troca nao aconteceu.
            throw AuthFailure(SpotifyAuthError.ExchangeFailed, "Troca do code falhou", e)
        } finally {
            storage.pendingState = null
            storage.pendingCodeVerifier = null
        }
    }

    override suspend fun disconnect() {
        tokenManager.clear()
    }

    override suspend fun getPlaybackState(): Result<PlaybackState?> = runCatchingSpotify {
        val response = api.getPlayback()
        // Erro de verdade vira failure: a UI precisa distinguir "nada tocando"
        // de "nao consegui falar com o Spotify".
        if (!response.isSuccessful) throw httpError(response)
        // 204 = nada tocando / nenhum dispositivo ativo.
        val body = response.body() ?: return@runCatchingSpotify null
        body.toDomain()
    }

    override suspend fun search(query: String, limit: Int): Result<List<TrackInfo>> = runCatchingSpotify {
        api.search(query = query, type = "track", limit = limit.coerceIn(1, 20))
            .tracks.items.map { it.toTrackInfo() }
    }

    override suspend fun playTrack(uri: String): Result<Unit> =
        command { api.playUris(PlayUrisBody(uris = listOf(uri))) }

    override suspend fun getDevices(): Result<List<PlaybackDevice>> = runCatchingSpotify {
        api.getDevices().devices.map { it.toDomain() }
    }

    override suspend fun getQueue(): Result<PlaybackQueue> = runCatchingSpotify {
        val dto = api.getQueue()
        PlaybackQueue(
            current = dto.currentlyPlaying?.toQueueTrack(),
            upcoming = dto.queue.map { it.toQueueTrack() },
        )
    }

    override suspend fun play(): Result<Unit> = command { api.play() }
    override suspend fun pause(): Result<Unit> = command { api.pause() }
    override suspend fun next(): Result<Unit> = command { api.next() }
    override suspend fun previous(): Result<Unit> = command { api.previous() }

    override suspend fun setVolume(percent: Int): Result<Unit> =
        command { api.setVolume(percent.coerceIn(0, 100)) }

    override suspend fun transferPlayback(deviceId: String): Result<Unit> =
        command { api.transferPlayback(TransferPlaybackBody(deviceIds = listOf(deviceId))) }

    private inline fun command(block: () -> Response<Unit>): Result<Unit> = runCatchingSpotify {
        val response = block()
        if (!response.isSuccessful) throw httpError(response)
    }

    private fun httpError(response: Response<*>): SpotifyError =
        SpotifyError.fromHttpCode(response.code())

    /** Falha dentro do fluxo de autorizacao do proprio usuario. */
    private class AuthFailure(
        val reason: SpotifyAuthError,
        message: String,
        cause: Throwable? = null,
    ) : Exception(message, cause)
}

// Como no clima: re-lanca CancellationException para nao quebrar o cancelamento
// estruturado; o resto vira Result.failure.
private inline fun <T> runCatchingSpotify(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

/** Parse manual da query do callback (sem android.net.Uri, para ser testavel). */
private fun parseQuery(uri: String): Map<String, String> {
    val query = uri.substringAfter('?', "").substringBefore('#')
    if (query.isEmpty()) return emptyMap()
    return query.split('&').mapNotNull { pair ->
        val idx = pair.indexOf('=')
        if (idx <= 0) return@mapNotNull null
        val key = pair.substring(0, idx)
        val value = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
        key to value
    }.toMap()
}

// --- Mapeamento DTO -> dominio ---

private fun PlaybackDto.toDomain(): PlaybackState? {
    val item = item ?: return null
    return PlaybackState(
        track = item.toTrackInfo(),
        status = if (isPlaying) PlaybackStatus.Playing else PlaybackStatus.Paused,
        progressMs = progressMs ?: 0L,
        device = device?.toDomain(),
        content = currentlyPlayingType.toContent(),
    )
}

private fun String?.toContent(): PlaybackContent = when (this) {
    "track" -> PlaybackContent.Track
    "episode" -> PlaybackContent.Episode
    "ad" -> PlaybackContent.Ad
    // null/"unknown": o Spotify nem sempre preenche o campo. Tratar como faixa
    // mostraria metadados que podem nao existir, dai o estado proprio.
    else -> PlaybackContent.Unknown
}

private fun TrackDto.toTrackInfo(): TrackInfo = TrackInfo(
    id = id,
    title = name,
    // Sem fallback inventado: podcast e anuncio nao tem artista, e a UI sabe
    // omitir a linha vazia.
    artists = artists.joinToString(", ") { it.name },
    album = album?.name.orEmpty(),
    // O Spotify devolve as imagens da maior para a menor; a primeira e a capa cheia.
    albumArtUrl = album?.images?.firstOrNull()?.url,
    durationMs = durationMs,
)

private fun TrackDto.toQueueTrack(): QueueTrack = QueueTrack(
    id = id,
    title = name,
    artists = artists.joinToString(", ") { it.name },
    albumArtUrl = album?.images?.firstOrNull()?.url,
)

private fun DeviceDto.toDomain(): PlaybackDevice = PlaybackDevice(
    id = id,
    name = name,
    type = type,
    volumePercent = volumePercent,
    isActive = isActive,
    isRestricted = isRestricted,
)
