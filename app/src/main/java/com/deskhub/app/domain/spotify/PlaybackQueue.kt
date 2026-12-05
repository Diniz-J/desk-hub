package com.deskhub.app.domain.spotify

/** Faixa da fila (apenas consulta nesta versao). */
data class QueueTrack(
    val id: String?,
    val title: String,
    val artists: String,
    val albumArtUrl: String?,
)

/** Fila do player: faixa atual + proximas. */
data class PlaybackQueue(
    val current: QueueTrack?,
    val upcoming: List<QueueTrack>,
) {
    companion object {
        val Empty = PlaybackQueue(current = null, upcoming = emptyList())
    }
}
