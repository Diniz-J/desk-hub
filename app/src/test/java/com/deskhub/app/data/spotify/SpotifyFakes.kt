package com.deskhub.app.data.spotify

import com.deskhub.app.data.spotify.dto.DevicesResponseDto
import com.deskhub.app.data.spotify.dto.PlaybackDto
import com.deskhub.app.data.spotify.dto.PlayUrisBody
import com.deskhub.app.data.spotify.dto.QueueResponseDto
import com.deskhub.app.data.spotify.dto.SearchResponseDto
import com.deskhub.app.data.spotify.dto.TokenResponseDto
import com.deskhub.app.data.spotify.dto.TransferPlaybackBody
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response

/** Armazenamento de tokens em memoria para testes JVM. */
class FakeSpotifyTokenStorage(
    override var accessToken: String? = null,
    override var refreshToken: String? = null,
    override var expiresAtEpochMs: Long = 0L,
    override var pendingState: String? = null,
    override var pendingCodeVerifier: String? = null,
) : SpotifyTokenStorage {
    var cleared = false
    override fun clear() {
        accessToken = null
        refreshToken = null
        expiresAtEpochMs = 0L
        pendingState = null
        pendingCodeVerifier = null
        cleared = true
    }
}

/** Auth API falsa: devolve um token configuravel ou falha com um codigo HTTP. */
class FakeSpotifyAuthApi(
    private var token: TokenResponseDto = TokenResponseDto(
        accessToken = "access-new",
        expiresIn = 3600,
        refreshToken = "refresh-new",
    ),
    private var failCode: Int? = null,
) : SpotifyAuthApi {
    var refreshCount = 0
    var exchangeCount = 0
    var lastCode: String? = null

    fun setToken(token: TokenResponseDto) { this.token = token }
    fun setFailure(code: Int?) { this.failCode = code }

    override suspend fun exchangeCode(
        grantType: String,
        code: String,
        redirectUri: String,
        clientId: String,
        codeVerifier: String,
    ): TokenResponseDto {
        exchangeCount++
        lastCode = code
        failCode?.let { throw httpException(it) }
        return token
    }

    override suspend fun refreshToken(
        grantType: String,
        refreshToken: String,
        clientId: String,
    ): TokenResponseDto {
        refreshCount++
        failCode?.let { throw httpException(it) }
        return token
    }
}

/** Web API falsa com respostas configuraveis por chamada. */
class FakeSpotifyApi(
    var playback: Response<PlaybackDto> = success(PlaybackDto()),
    var devices: DevicesResponseDto = DevicesResponseDto(),
    var queue: QueueResponseDto = QueueResponseDto(),
    var playbackThrows: Throwable? = null,
    var devicesThrows: Throwable? = null,
    var queueThrows: Throwable? = null,
    /** Codigo devolvido pelos comandos de controle. 2xx = sucesso. */
    var commandCode: Int = 204,
) : SpotifyApi {
    var lastTransfer: TransferPlaybackBody? = null
    var lastVolume: Int? = null
    var search: SearchResponseDto = SearchResponseDto()
    var searchThrows: Throwable? = null
    var lastSearchQuery: String? = null
    var lastPlayUris: PlayUrisBody? = null

    override suspend fun getPlayback(): Response<PlaybackDto> {
        playbackThrows?.let { throw it }
        return playback
    }

    override suspend fun getDevices(): DevicesResponseDto {
        devicesThrows?.let { throw it }
        return devices
    }

    override suspend fun getQueue(): QueueResponseDto {
        queueThrows?.let { throw it }
        return queue
    }

    override suspend fun search(query: String, type: String, limit: Int): SearchResponseDto {
        lastSearchQuery = query
        searchThrows?.let { throw it }
        return search
    }

    override suspend fun playUris(body: PlayUrisBody): Response<Unit> {
        lastPlayUris = body
        return commandResponse()
    }

    override suspend fun play(): Response<Unit> = commandResponse()
    override suspend fun pause(): Response<Unit> = commandResponse()
    override suspend fun next(): Response<Unit> = commandResponse()
    override suspend fun previous(): Response<Unit> = commandResponse()

    override suspend fun setVolume(volumePercent: Int): Response<Unit> {
        lastVolume = volumePercent
        return commandResponse()
    }

    override suspend fun transferPlayback(body: TransferPlaybackBody): Response<Unit> {
        lastTransfer = body
        return commandResponse()
    }

    private fun commandResponse(): Response<Unit> =
        if (commandCode in 200..299) {
            Response.success(commandCode, Unit)
        } else {
            Response.error(commandCode, "".toResponseBody(null))
        }
}

fun httpException(code: Int): HttpException =
    HttpException(Response.error<Unit>(code, "".toResponseBody(null)))

/** Resposta 200 com corpo. */
fun <T> success(body: T): Response<T> = Response.success(body)

/** Resposta 204 (sem corpo). */
fun noContent(): Response<PlaybackDto> {
    val raw = okhttp3.Response.Builder()
        .code(204)
        .message("No Content")
        .protocol(Protocol.HTTP_1_1)
        .request(Request.Builder().url("https://api.spotify.com/v1/me/player").build())
        .build()
    return Response.success(null, raw)
}
