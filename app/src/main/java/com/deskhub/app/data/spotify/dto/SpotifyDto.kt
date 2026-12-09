package com.deskhub.app.data.spotify.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Resposta do endpoint de token (accounts.spotify.com/api/token), usada tanto
 * na troca do code quanto no refresh. [refreshToken] pode vir nulo no refresh;
 * nesse caso o anterior e mantido. No fluxo PKCE o Spotify pode rotacionar o
 * refresh token, entao sempre persistimos o que vier.
 */
@Serializable
data class TokenResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val scope: String? = null,
)

/** Resposta de GET /v1/me/player. Campos opcionais: a API varia por estado. */
@Serializable
data class PlaybackDto(
    @SerialName("is_playing") val isPlaying: Boolean = false,
    @SerialName("progress_ms") val progressMs: Long? = null,
    val device: DeviceDto? = null,
    val item: TrackDto? = null,
    @SerialName("currently_playing_type") val currentlyPlayingType: String? = null,
)

@Serializable
data class DeviceDto(
    val id: String? = null,
    @SerialName("is_active") val isActive: Boolean = false,
    @SerialName("is_restricted") val isRestricted: Boolean = false,
    val name: String = "",
    val type: String = "",
    @SerialName("volume_percent") val volumePercent: Int? = null,
)

@Serializable
data class TrackDto(
    val id: String? = null,
    val name: String = "",
    @SerialName("duration_ms") val durationMs: Long = 0,
    val artists: List<ArtistDto> = emptyList(),
    val album: AlbumDto? = null,
)

@Serializable
data class ArtistDto(val name: String = "")

@Serializable
data class AlbumDto(
    val name: String = "",
    val images: List<ImageDto> = emptyList(),
)

@Serializable
data class ImageDto(
    val url: String = "",
    val width: Int? = null,
    val height: Int? = null,
)

/** Resposta de GET /v1/me/player/devices. */
@Serializable
data class DevicesResponseDto(
    val devices: List<DeviceDto> = emptyList(),
)

/** Resposta de GET /v1/me/player/queue. */
@Serializable
data class QueueResponseDto(
    @SerialName("currently_playing") val currentlyPlaying: TrackDto? = null,
    val queue: List<TrackDto> = emptyList(),
)

/** Corpo de PUT /v1/me/player para transferir a reproducao. */
@Serializable
data class TransferPlaybackBody(
    @SerialName("device_ids") val deviceIds: List<String>,
    val play: Boolean = true,
)

/** Resposta de GET /v1/search?type=track. So a pagina de faixas interessa. */
@Serializable
data class SearchResponseDto(
    val tracks: TracksPageDto = TracksPageDto(),
)

@Serializable
data class TracksPageDto(
    val items: List<TrackDto> = emptyList(),
)

/** Corpo de PUT /v1/me/player/play para tocar faixas especificas (por URI). */
@Serializable
data class PlayUrisBody(
    val uris: List<String>,
)
