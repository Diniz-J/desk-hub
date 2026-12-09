package com.deskhub.app.features.voice.llm

import com.deskhub.app.domain.spotify.SpotifyRepository
import kotlinx.serialization.Serializable

/**
 * Ferramentas de musica (incremento da Fase 2) sobre o [SpotifyRepository]:
 * controle da reproducao, estado atual e tocar por pedido ("toca Pink Floyd")
 * via busca + play-by-URI.
 */
fun spotifyVoiceTools(spotify: SpotifyRepository): List<VoiceTool> = listOf(
    ControlMusicTool(spotify),
    QueryMusicTool(spotify),
    PlayMusicTool(spotify),
)

private class ControlMusicTool(
    private val spotify: SpotifyRepository,
) : VoiceTool {
    @Serializable private data class Args(val action: String = "", val volume_percent: Int? = null)

    override val spec = LlmToolSpec(
        name = "control_music",
        description = "Controla a reproducao do Spotify (nao busca musica).",
        parametersSchema = objectSchema(
            required = listOf("action"),
            properties = mapOf(
                "action" to enumProp(
                    "Acao: play, pause, next, previous ou volume.",
                    listOf("play", "pause", "next", "previous", "volume"),
                ),
                "volume_percent" to integerProp("Volume 0-100, so quando action = volume."),
            ),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        if (!spotify.connected.value) return "O Spotify nao esta conectado."
        val args = parseArgs(argumentsJson) { Args() }
        val (result, ok) = when (args.action.lowercase()) {
            "pause" -> spotify.pause() to "Pausado."
            "next" -> spotify.next() to "Proxima faixa."
            "previous", "prev" -> spotify.previous() to "Faixa anterior."
            "volume" -> {
                val v = args.volume_percent ?: return "Diga o volume de 0 a 100."
                spotify.setVolume(v.coerceIn(0, 100)) to "Volume em ${v.coerceIn(0, 100)}%."
            }
            else -> spotify.play() to "Tocando."
        }
        return result.fold(
            onSuccess = { ok },
            onFailure = { "Nao consegui controlar a musica agora." },
        )
    }
}

private class PlayMusicTool(
    private val spotify: SpotifyRepository,
) : VoiceTool {
    @Serializable private data class Args(val query: String = "")

    override val spec = LlmToolSpec(
        name = "play_music",
        description = "Busca uma musica/artista no Spotify e toca a melhor faixa.",
        parametersSchema = objectSchema(
            required = listOf("query"),
            properties = mapOf(
                "query" to stringProp("O que tocar: nome da musica, artista ou ambos."),
            ),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        if (!spotify.connected.value) return "O Spotify nao esta conectado."
        val query = parseArgs(argumentsJson) { Args() }.query.trim()
        if (query.isBlank()) return "Diga o que voce quer ouvir."
        val track = spotify.search(query, limit = 1).getOrNull()?.firstOrNull()
            ?: return "Nao encontrei nada para \"$query\"."
        val id = track.id ?: return "Nao consegui tocar essa faixa."
        return spotify.playTrack("spotify:track:$id").fold(
            onSuccess = {
                val artista = track.artists.takeIf { it.isNotBlank() }?.let { " de $it" } ?: ""
                "Tocando ${track.title}$artista."
            },
            onFailure = { "Achei a musica, mas nao consegui tocar agora." },
        )
    }
}

private class QueryMusicTool(
    private val spotify: SpotifyRepository,
) : VoiceTool {
    override val cacheable = true
    override val spec = LlmToolSpec(
        name = "query_music",
        description = "Diz o que esta tocando no Spotify.",
        parametersSchema = objectSchema(required = emptyList(), properties = emptyMap()),
    )

    override suspend fun execute(argumentsJson: String): String {
        if (!spotify.connected.value) return "O Spotify nao esta conectado."
        val state = spotify.getPlaybackState().getOrNull() ?: return "Nada tocando agora."
        val artista = state.track.artists.takeIf { it.isNotBlank() }?.let { " de $it" } ?: ""
        val verbo = if (state.isPlaying) "Tocando" else "Pausado em"
        return "$verbo: ${state.track.title}$artista."
    }
}
