package com.deskhub.app.data.spotify

import com.deskhub.app.data.spotify.dto.AlbumDto
import com.deskhub.app.data.spotify.dto.ArtistDto
import com.deskhub.app.data.spotify.dto.DeviceDto
import com.deskhub.app.data.spotify.dto.ImageDto
import com.deskhub.app.data.spotify.dto.PlaybackDto
import com.deskhub.app.data.spotify.dto.QueueResponseDto
import com.deskhub.app.data.spotify.dto.TrackDto
import com.deskhub.app.domain.spotify.PlaybackStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyRepositoryImplTest {

    private fun repo(
        api: FakeSpotifyApi = FakeSpotifyApi(),
        authApi: FakeSpotifyAuthApi = FakeSpotifyAuthApi(),
        storage: FakeSpotifyTokenStorage = FakeSpotifyTokenStorage(),
    ): Triple<SpotifyRepositoryImpl, FakeSpotifyTokenStorage, FakeSpotifyAuthApi> {
        val manager = SpotifyTokenManager(storage, authApi, clientId = "client")
        val repo = SpotifyRepositoryImpl(
            api = api,
            authApi = authApi,
            tokenManager = manager,
            storage = storage,
            clientId = "client",
            redirectUri = "deskhub://spotify-callback",
        )
        return Triple(repo, storage, authApi)
    }

    private fun track() = TrackDto(
        id = "t1",
        name = "Blinding Lights",
        durationMs = 200_000,
        artists = listOf(ArtistDto("The Weeknd"), ArtistDto("Guest")),
        album = AlbumDto("After Hours", listOf(ImageDto("url-big", 640, 640), ImageDto("url-small", 64, 64))),
    )

    @Test
    fun `getPlaybackState mapeia a faixa tocando`() = runBlocking {
        val api = FakeSpotifyApi(
            playback = success(
                PlaybackDto(
                    isPlaying = true,
                    progressMs = 1_000,
                    device = DeviceDto(id = "d1", name = "PC", type = "Computer", volumePercent = 50, isActive = true),
                    item = track(),
                ),
            ),
        )
        val (repo, _, _) = repo(api = api)

        val state = repo.getPlaybackState().getOrThrow()!!
        assertEquals("Blinding Lights", state.track.title)
        assertEquals("The Weeknd, Guest", state.track.artists)
        assertEquals("After Hours", state.track.album)
        // Primeira imagem = capa cheia.
        assertEquals("url-big", state.track.albumArtUrl)
        assertEquals(PlaybackStatus.Playing, state.status)
        assertTrue(state.supportsControl)
        assertEquals(50, state.device?.volumePercent)
    }

    @Test
    fun `dispositivo restrito nao suporta controle`() = runBlocking {
        val api = FakeSpotifyApi(
            playback = success(
                PlaybackDto(
                    isPlaying = true,
                    device = DeviceDto(id = "ps5", name = "PlayStation", type = "GameConsole", isRestricted = true),
                    item = track(),
                ),
            ),
        )
        val (repo, _, _) = repo(api = api)

        assertFalse(repo.getPlaybackState().getOrThrow()!!.supportsControl)
    }

    @Test
    fun `204 significa nada tocando`() = runBlocking {
        val (repo, _, _) = repo(api = FakeSpotifyApi(playback = noContent()))
        assertNull(repo.getPlaybackState().getOrThrow())
    }

    @Test
    fun `item nulo significa nada tocando`() = runBlocking {
        val (repo, _, _) = repo(api = FakeSpotifyApi(playback = success(PlaybackDto(item = null))))
        assertNull(repo.getPlaybackState().getOrThrow())
    }

    @Test
    fun `getQueue mapeia atual e proximas`() = runBlocking {
        val api = FakeSpotifyApi(
            queue = QueueResponseDto(
                currentlyPlaying = track(),
                queue = listOf(TrackDto(name = "Next", artists = listOf(ArtistDto("A")))),
            ),
        )
        val (repo, _, _) = repo(api = api)

        val queue = repo.getQueue().getOrThrow()
        assertEquals("Blinding Lights", queue.current?.title)
        assertEquals(1, queue.upcoming.size)
        assertEquals("Next", queue.upcoming.first().title)
    }

    @Test
    fun `completeAuthorization valida o state e guarda os tokens`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val (repo, store, authApi) = repo(storage = storage)

        val result = repo.completeAuthorization("deskhub://spotify-callback?code=abc&state=s1")

        assertTrue(result.isSuccess)
        assertEquals(1, authApi.exchangeCount)
        assertEquals("access-new", store.accessToken)
        assertEquals("refresh-new", store.refreshToken)
        assertNull(store.pendingState)
        assertNull(store.pendingCodeVerifier)
        assertTrue(repo.connected.value)
    }

    @Test
    fun `completeAuthorization rejeita state divergente`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val (repo, store, authApi) = repo(storage = storage)

        val result = repo.completeAuthorization("deskhub://spotify-callback?code=abc&state=OUTRO")

        assertTrue(result.isFailure)
        assertEquals(0, authApi.exchangeCount)
        assertNull(store.accessToken)
    }

    @Test
    fun `disconnect limpa tokens e marca desconectado`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(accessToken = "a", refreshToken = "r")
        val (repo, store, _) = repo(storage = storage)

        repo.disconnect()

        assertTrue(store.cleared)
        assertFalse(repo.connected.value)
    }

    @Test
    fun `transferPlayback envia o device id`() = runBlocking {
        val api = FakeSpotifyApi()
        val (repo, _, _) = repo(api = api)

        repo.transferPlayback("device-42")

        assertEquals(listOf("device-42"), api.lastTransfer?.deviceIds)
    }
}
