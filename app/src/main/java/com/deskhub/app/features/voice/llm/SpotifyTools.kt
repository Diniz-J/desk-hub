package com.deskhub.app.features.voice.llm

import com.deskhub.app.domain.spotify.SpotifyRepository
import kotlinx.serialization.Serializable

/**
 * Ferramentas de musica (incremento da Fase 2). Usam metodos que o
 * [SpotifyRepository] ja expoe (play/pause/next/previous/volume e estado) — nao
 * ha API nova aqui. Tocar por pedido ("toca Pink Floyd") exige search + play-by-URI,
 * que o repositorio ainda nao tem, e fica para uma fatia propria.
 */
fun spotifyVoiceTools(spotify: SpotifyRepository): List<VoiceTool> = listOf(
    ControlMusicTool(spotify),
    QueryMusicTool(spotify),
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
