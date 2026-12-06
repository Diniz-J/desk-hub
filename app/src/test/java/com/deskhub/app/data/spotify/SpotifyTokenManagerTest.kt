package com.deskhub.app.data.spotify

import com.deskhub.app.data.spotify.dto.TokenResponseDto
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyTokenManagerTest {

    private var clock = 1_000_000L
    private val now = { clock }

    private fun manager(storage: FakeSpotifyTokenStorage, authApi: FakeSpotifyAuthApi) =
        SpotifyTokenManager(storage, authApi, clientId = "client", now = now)

    @Test
    fun `token fresco nao renova`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(
            accessToken = "valid",
            refreshToken = "r",
            expiresAtEpochMs = clock + 10 * 60_000L,
        )
        val authApi = FakeSpotifyAuthApi()
        val manager = manager(storage, authApi)

        assertEquals("valid", manager.validAccessToken())
        assertEquals(0, authApi.refreshCount)
    }

    @Test
    fun `token expirado renova com o refresh token`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(
            accessToken = "old",
            refreshToken = "r",
            expiresAtEpochMs = clock, // ja dentro da folga de expiracao
        )
        val authApi = FakeSpotifyAuthApi(
            token = TokenResponseDto(accessToken = "access-new", expiresIn = 3600, refreshToken = "refresh-new"),
        )
        val manager = manager(storage, authApi)

        assertEquals("access-new", manager.validAccessToken())
        assertEquals(1, authApi.refreshCount)
        assertEquals("refresh-new", storage.refreshToken)
        assertTrue(manager.connected.value)
    }

    @Test
    fun `refresh 400 desconecta`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(accessToken = "old", refreshToken = "r", expiresAtEpochMs = clock)
        val authApi = FakeSpotifyAuthApi().apply { setFailure(400) }
        val manager = manager(storage, authApi)

        assertNull(manager.validAccessToken())
        assertTrue(storage.cleared)
        assertFalse(manager.connected.value)
    }

    @Test
    fun `refreshAfterFailure renova mesmo com token fresco pelo relogio`() = runBlocking {
        // Token revogado no Spotify: ainda nao expirou, mas nao vale mais.
        val storage = FakeSpotifyTokenStorage(
            accessToken = "revogado",
            refreshToken = "r",
            expiresAtEpochMs = clock + 10 * 60_000L,
        )
        val authApi = FakeSpotifyAuthApi()
        val manager = manager(storage, authApi)

        assertEquals("access-new", manager.refreshAfterFailure("revogado"))
        assertEquals(1, authApi.refreshCount)
    }

    @Test
    fun `refreshAfterFailure aproveita o token que outra chamada ja renovou`() = runBlocking {
        // Varias chamadas em paralelo levam 401 ao mesmo tempo; so a primeira
        // deve ir a rede, as outras herdam o token novo.
        val storage = FakeSpotifyTokenStorage(
            accessToken = "access-new",
            refreshToken = "r",
            expiresAtEpochMs = clock + 10 * 60_000L,
        )
        val authApi = FakeSpotifyAuthApi()
        val manager = manager(storage, authApi)

        assertEquals("access-new", manager.refreshAfterFailure("antigo"))
        assertEquals(0, authApi.refreshCount)
    }

    @Test
    fun `sem refresh token nao ha o que renovar`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(accessToken = "expirado", expiresAtEpochMs = clock)
        val authApi = FakeSpotifyAuthApi()
        val manager = manager(storage, authApi)

        assertNull(manager.validAccessToken())
        assertEquals(0, authApi.refreshCount)
        assertFalse(manager.connected.value)
    }

    @Test
    fun `falha de rede no refresh preserva a conexao para tentar depois`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(accessToken = "old", refreshToken = "r", expiresAtEpochMs = clock)
        val authApi = FakeSpotifyAuthApi().apply { setFailure(503) }
        val manager = manager(storage, authApi)

        assertNull(manager.validAccessToken())
        assertFalse("503 e transitorio: nao deve desconectar", storage.cleared)
        assertEquals("r", storage.refreshToken)
    }

    @Test
    fun `saveTokens mantem o refresh anterior quando nao vem um novo`() {
        val storage = FakeSpotifyTokenStorage(refreshToken = "old")
        val manager = manager(storage, FakeSpotifyAuthApi())

        manager.saveTokens(TokenResponseDto(accessToken = "a2", refreshToken = null, expiresIn = 3600))

        assertEquals("a2", storage.accessToken)
        assertEquals("old", storage.refreshToken)
        assertTrue(manager.connected.value)
    }
}
