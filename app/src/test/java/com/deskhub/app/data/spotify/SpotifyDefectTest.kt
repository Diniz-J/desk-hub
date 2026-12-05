package com.deskhub.app.data.spotify

import com.deskhub.app.data.spotify.dto.PlaybackDto
import com.deskhub.app.data.spotify.dto.QueueResponseDto
import com.deskhub.app.data.spotify.dto.TrackDto
import com.deskhub.app.domain.spotify.PlaybackContent
import com.deskhub.app.domain.spotify.SpotifyAuthError
import com.deskhub.app.domain.spotify.SpotifyError
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/**
 * Casos de borda que a suite inicial nao cobria: erro HTTP na leitura da
 * reproducao e higiene do PKCE no retorno do OAuth. Cada teste aqui nasceu de
 * um defeito observado na revisao de QA da integracao.
 */
class SpotifyDefectTest {

    private fun repo(
        api: FakeSpotifyApi = FakeSpotifyApi(),
        authApi: FakeSpotifyAuthApi = FakeSpotifyAuthApi(),
        storage: FakeSpotifyTokenStorage = FakeSpotifyTokenStorage(),
        clientId: String = "client",
    ): SpotifyRepositoryImpl = SpotifyRepositoryImpl(
        api = api,
        authApi = authApi,
        tokenManager = SpotifyTokenManager(storage, authApi, clientId = clientId),
        storage = storage,
        clientId = clientId,
        redirectUri = "deskhub://spotify-callback",
    )

    private fun track() = TrackDto(
        id = "t1",
        name = "Blinding Lights",
        durationMs = 200_000,
        artists = listOf(com.deskhub.app.data.spotify.dto.ArtistDto("The Weeknd")),
    )

    private fun errorResponse(code: Int): Response<PlaybackDto> =
        Response.error(code, """{"error":{"status":$code}}""".toResponseBody(null))

    // --- Erro HTTP na leitura da reproducao ---

    @Test
    fun `erro 500 na reproducao e falha, nao "nada tocando"`() = runBlocking {
        val repo = repo(api = FakeSpotifyApi(playback = errorResponse(500)))

        val result = repo.getPlaybackState()

        // Confundir erro de servidor com ausencia de musica faz a UI mostrar
        // "Nothing playing" em vez de "Spotify unavailable".
        assertTrue("500 deveria virar failure", result.isFailure)
    }

    @Test
    fun `erro 403 na reproducao e falha`() = runBlocking {
        val repo = repo(api = FakeSpotifyApi(playback = errorResponse(403)))

        assertTrue(repo.getPlaybackState().isFailure)
    }

    @Test
    fun `200 sem corpo continua significando nada tocando`() = runBlocking {
        val repo = repo(api = FakeSpotifyApi(playback = Response.success(null)))

        val result = repo.getPlaybackState()

        assertTrue(result.isSuccess)
        assertNull(result.getOrThrow())
    }

    @Test
    fun `falha de rede na lista de dispositivos propaga como failure`() = runBlocking {
        val repo = repo(api = FakeSpotifyApi(devicesThrows = httpException(500)))

        assertTrue(repo.getDevices().isFailure)
    }

    @Test
    fun `falha na fila propaga como failure`() = runBlocking {
        val repo = repo(api = FakeSpotifyApi(queueThrows = httpException(404)))

        assertTrue(repo.getQueue().isFailure)
    }

    // --- Falhas tipadas: a UI precisa diferenciar os motivos ---

    @Test
    fun `comando sem dispositivo ativo vira NoActiveDevice`() = runBlocking {
        val repo = repo(api = FakeSpotifyApi(commandCode = 404)) // NO_ACTIVE_DEVICE

        val error = repo.play().exceptionOrNull()

        // E o caso mais comum no uso de mesa: apertar play sem nada tocando.
        // A UI so consegue explicar isso se o erro vier identificado.
        assertTrue("veio $error", error is SpotifyError.NoActiveDevice)
    }

    @Test
    fun `comando proibido vira NotAllowed`() = runBlocking {
        val repo = repo(api = FakeSpotifyApi(commandCode = 403))

        assertTrue(repo.pause().exceptionOrNull() is SpotifyError.NotAllowed)
    }

    @Test
    fun `comando barrado por rate limit vira RateLimited`() = runBlocking {
        val repo = repo(api = FakeSpotifyApi(commandCode = 429))

        assertTrue(repo.setVolume(30).exceptionOrNull() is SpotifyError.RateLimited)
    }

    @Test
    fun `erro de servidor preserva o codigo`() = runBlocking {
        val repo = repo(api = FakeSpotifyApi(playback = errorResponse(500)))

        val error = repo.getPlaybackState().exceptionOrNull()

        assertTrue(error is SpotifyError.Http)
        assertEquals(500, (error as SpotifyError.Http).code)
    }

    // --- Build sem client id ---

    @Test
    fun `build sem client id nao se diz configurado`() {
        assertFalse(repo(clientId = "").isConfigured)
        assertFalse(repo(clientId = "   ").isConfigured)
        assertTrue(repo(clientId = "abc123").isConfigured)
    }

    // --- Podcast e anuncio ---

    @Test
    fun `anuncio e identificado pelo currently_playing_type`() = runBlocking {
        val repo = repo(
            api = FakeSpotifyApi(
                playback = success(
                    PlaybackDto(isPlaying = true, item = track(), currentlyPlayingType = "ad"),
                ),
            ),
        )

        assertEquals(PlaybackContent.Ad, repo.getPlaybackState().getOrThrow()!!.content)
    }

    @Test
    fun `episodio de podcast e identificado e nao inventa artista`() = runBlocking {
        // Episodio chega sem artists e sem album.
        val episode = TrackDto(id = "e1", name = "Ep. 42", durationMs = 3_600_000)
        val repo = repo(
            api = FakeSpotifyApi(
                playback = success(
                    PlaybackDto(isPlaying = true, item = episode, currentlyPlayingType = "episode"),
                ),
            ),
        )

        val state = repo.getPlaybackState().getOrThrow()!!

        assertEquals(PlaybackContent.Episode, state.content)
        assertEquals("", state.track.artists)
        assertEquals("", state.track.album)
    }

    @Test
    fun `tipo ausente nao e tratado como faixa`() = runBlocking {
        val repo = repo(
            api = FakeSpotifyApi(playback = success(PlaybackDto(isPlaying = true, item = track()))),
        )

        assertEquals(PlaybackContent.Unknown, repo.getPlaybackState().getOrThrow()!!.content)
    }

    @Test
    fun `fila sem artista nao inventa artista`() = runBlocking {
        val repo = repo(
            api = FakeSpotifyApi(
                queue = QueueResponseDto(queue = listOf(TrackDto(name = "Ep. 43"))),
            ),
        )

        assertEquals("", repo.getQueue().getOrThrow().upcoming.single().artists)
    }

    // --- Higiene do PKCE no retorno do OAuth ---

    @Test
    fun `autorizacao negada consome o state e o verifier pendentes`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val repo = repo(storage = storage)

        val result = repo.completeAuthorization(
            "deskhub://spotify-callback?error=access_denied&state=s1",
        )

        assertTrue(result.isFailure)
        // state e verifier sao de uso unico: deixa-los no disco permite que um
        // redirect posterior seja validado contra um desafio ja encerrado.
        assertNull("pendingState deveria ser limpo", storage.pendingState)
        assertNull("pendingCodeVerifier deveria ser limpo", storage.pendingCodeVerifier)
    }

    @Test
    fun `falha na troca do code consome o state e o verifier pendentes`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val authApi = FakeSpotifyAuthApi().apply { setFailure(400) }
        val repo = repo(authApi = authApi, storage = storage)

        val result = repo.completeAuthorization("deskhub://spotify-callback?code=abc&state=s1")

        assertTrue(result.isFailure)
        assertNull(storage.pendingState)
        assertNull(storage.pendingCodeVerifier)
    }

    @Test
    fun `callback de outro fluxo nao derruba a autorizacao em andamento`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val repo = repo(storage = storage)

        // A Activity de redirect e exported: qualquer app pode disparar um
        // deskhub://spotify-callback. Um state que nao e o nosso deve ser
        // ignorado sem cancelar o fluxo legitimo que o usuario iniciou.
        val result = repo.completeAuthorization("deskhub://spotify-callback?code=abc&state=forjado")

        assertTrue(result.isFailure)
        assertEquals("s1", storage.pendingState)
        assertEquals("v1", storage.pendingCodeVerifier)
    }

    @Test
    fun `code vazio nao vai para a troca de token`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val authApi = FakeSpotifyAuthApi()
        val repo = repo(authApi = authApi, storage = storage)

        val result = repo.completeAuthorization("deskhub://spotify-callback?code=&state=s1")

        assertTrue(result.isFailure)
        assertEquals("nao deveria chamar o endpoint de token", 0, authApi.exchangeCount)
    }

    @Test
    fun `callback sem query nenhuma falha sem quebrar`() = runBlocking {
        val repo = repo()

        assertTrue(repo.completeAuthorization("deskhub://spotify-callback").isFailure)
    }

    @Test
    fun `valores url-encoded do callback sao decodificados`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "a-b_c", pendingCodeVerifier = "v1")
        val authApi = FakeSpotifyAuthApi()
        val repo = repo(authApi = authApi, storage = storage)

        val result = repo.completeAuthorization(
            "deskhub://spotify-callback?code=AQ%2Fabc%3D&state=a-b_c",
        )

        assertTrue(result.isSuccess)
        assertEquals("AQ/abc=", authApi.lastCode)
    }

    // --- Erro de autorizacao chegando a UI ---

    @Test
    fun `recusa do usuario fica registrada como Denied`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val repo = repo(storage = storage)

        repo.completeAuthorization("deskhub://spotify-callback?error=access_denied&state=s1")

        assertEquals(SpotifyAuthError.Denied, repo.authError.value)
    }

    @Test
    fun `falha na troca do code fica registrada como ExchangeFailed`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val repo = repo(authApi = FakeSpotifyAuthApi().apply { setFailure(400) }, storage = storage)

        repo.completeAuthorization("deskhub://spotify-callback?code=abc&state=s1")

        assertEquals(SpotifyAuthError.ExchangeFailed, repo.authError.value)
    }

    @Test
    fun `callback de outra origem nao escreve erro na tela do usuario`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val repo = repo(storage = storage)

        // A Activity de redirect e exported: um app qualquer poderia usar isso
        // para plantar uma mensagem na aba.
        repo.completeAuthorization("deskhub://spotify-callback?error=access_denied&state=forjado")

        assertNull(repo.authError.value)
    }

    @Test
    fun `nova tentativa e sucesso limpam o erro anterior`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(pendingState = "s1", pendingCodeVerifier = "v1")
        val repo = repo(storage = storage)
        repo.completeAuthorization("deskhub://spotify-callback?error=access_denied&state=s1")
        assertEquals(SpotifyAuthError.Denied, repo.authError.value)

        repo.createAuthorizationUrl()
        assertNull("tentar de novo limpa o recado", repo.authError.value)

        storage.pendingState = "s2"
        storage.pendingCodeVerifier = "v2"
        repo.completeAuthorization("deskhub://spotify-callback?code=abc&state=s2")
        assertNull(repo.authError.value)
    }

    @Test
    fun `createAuthorizationUrl guarda um desafio novo a cada tentativa`() = runBlocking {
        val storage = FakeSpotifyTokenStorage()
        val repo = repo(storage = storage)

        repo.createAuthorizationUrl()
        val firstState = storage.pendingState
        val firstVerifier = storage.pendingCodeVerifier
        repo.createAuthorizationUrl()

        assertNotNull(firstState)
        assertFalse(firstState == storage.pendingState)
        assertFalse(firstVerifier == storage.pendingCodeVerifier)
    }
}
