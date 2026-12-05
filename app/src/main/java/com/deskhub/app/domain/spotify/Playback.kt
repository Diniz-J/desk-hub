package com.deskhub.app.domain.spotify

/** Estado da reproducao: so faz sentido quando ha faixa ativa. */
enum class PlaybackStatus { Playing, Paused }

/**
 * O que esta tocando. O Spotify reaproveita o mesmo payload para musica,
 * podcast e anuncio, mas eles nao tem os mesmos campos: episodio e anuncio
 * chegam sem artista e sem album.
 */
enum class PlaybackContent { Track, Episode, Ad, Unknown }

/**
 * Faixa em reproducao. [albumArtUrl] e nulo quando a API nao traz capa.
 * [artists] e [album] vem vazios em podcast e anuncio - a UI omite a linha em
 * vez de inventar "Unknown artist".
 */
data class TrackInfo(
    val id: String?,
    val title: String,
    val artists: String,
    val album: String,
    val albumArtUrl: String?,
    val durationMs: Long,
)

/**
 * Dispositivo do Spotify Connect. [volumePercent] e nulo quando o dispositivo
 * nao expoe volume. [isRestricted] indica que o dispositivo nao aceita comandos
 * de controle pela Web API (ex.: alguns consoles) - a UI respeita esse limite.
 */
data class PlaybackDevice(
    val id: String?,
    val name: String,
    val type: String,
    val volumePercent: Int?,
    val isActive: Boolean,
    val isRestricted: Boolean,
)

/**
 * Snapshot da reproducao atual. [progressMs] e o valor recebido da API; a UI
 * interpola o avanco localmente entre consultas. [supportsControl] reflete o
 * dispositivo ativo: false quando restrito.
 */
data class PlaybackState(
    val track: TrackInfo,
    val status: PlaybackStatus,
    val progressMs: Long,
    val device: PlaybackDevice?,
    val content: PlaybackContent = PlaybackContent.Track,
) {
    val supportsControl: Boolean get() = device?.isRestricted != true
    val isPlaying: Boolean get() = status == PlaybackStatus.Playing
}
