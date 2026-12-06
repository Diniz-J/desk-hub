package com.deskhub.app.data.spotify

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Exercita a pilha HTTP do Spotify (Bearer, renovacao reativa no 401 e rate
 * limit no 429) contra um servidor local, com a mesma montagem do
 * ServiceLocator. Sem isso, os interceptors ficavam sem nenhuma cobertura.
 */
class SpotifyHttpTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun stack(
        storage: FakeSpotifyTokenStorage,
        authApi: FakeSpotifyAuthApi = FakeSpotifyAuthApi(),
        now: () -> Long = System::currentTimeMillis,
    ): Pair<SpotifyApi, SpotifyTokenManager> {
        val manager = SpotifyTokenManager(storage, authApi, clientId = "client", now = now)
        val client = OkHttpClient.Builder()
            .addInterceptor(SpotifyAuthInterceptor(manager))
            .addInterceptor(SpotifyRateLimitInterceptor())
            .authenticator(SpotifyTokenAuthenticator(manager))
            .build()
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(client)
            .addConverterFactory(
                Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType()),
            )
            .build()
            .create(SpotifyApi::class.java)
        return api to manager
    }

    private fun json(body: String) = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    // --- Bearer ---

    @Test
    fun `anexa o bearer do token armazenado`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(
            accessToken = "tok-1",
            refreshToken = "r",
            expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
        )
        val (api, _) = stack(storage)
        server.enqueue(json("""{"is_playing":false}"""))

        api.getPlayback()

        assertEquals("Bearer tok-1", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `sem conexao a chamada sai sem Authorization`() = runBlocking {
        val (api, _) = stack(FakeSpotifyTokenStorage())
        server.enqueue(json("""{"is_playing":false}"""))

        api.getPlayback()

        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    // --- Renovacao reativa no 401 ---

    @Test
    fun `401 renova o token mesmo quando o relogio diz que ainda vale`() = runBlocking {
        // Revogacao, troca de senha ou relogio adiantado: o token morre antes
        // de expirar. O 401 e a unica pista, logo precisa forcar a renovacao.
        val storage = FakeSpotifyTokenStorage(
            accessToken = "revogado",
            refreshToken = "r",
            expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
        )
        val authApi = FakeSpotifyAuthApi()
        val (api, _) = stack(storage, authApi)
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(json("""{"is_playing":false}"""))

        val response = api.getPlayback()

        assertEquals(1, authApi.refreshCount)
        assertEquals("Bearer revogado", server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer access-new", server.takeRequest().getHeader("Authorization"))
        assertTrue(response.isSuccessful)
        assertEquals("access-new", storage.accessToken)
    }

    @Test
    fun `401 persistente para depois de uma tentativa`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(
            accessToken = "tok",
            refreshToken = "r",
            expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
        )
        val (api, _) = stack(storage)
        repeat(4) { server.enqueue(MockResponse().setResponseCode(401)) }

        val response = api.getPlayback()

        assertEquals(401, response.code())
        assertEquals("nao deveria repetir em loop", 2, server.requestCount)
    }

    @Test
    fun `refresh invalido desconecta e nao repete a chamada`() = runBlocking {
        val storage = FakeSpotifyTokenStorage(
            accessToken = "tok",
            refreshToken = "r",
            expiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
        )
        val authApi = FakeSpotifyAuthApi().apply { setFailure(400) }
        val (api, manager) = stack(storage, authApi)
        server.enqueue(MockResponse().setResponseCode(401))

        val response = api.getPlayback()

        assertEquals(401, response.code())
        assertEquals(1, server.requestCount)
        assertTrue(storage.cleared)
        assertEquals(false, manager.connected.value)
    }

    // --- Rate limit (429) ---

    @Test
    fun `429 com Retry-After curto repete a chamada uma vez`() = runBlocking {
        val (api, _) = stack(FakeSpotifyTokenStorage())
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "0"))
        server.enqueue(json("""{"is_playing":true}"""))

        val response = api.getPlayback()

        assertTrue(response.isSuccessful)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `429 sem Retry-After nao repete`() = runBlocking {
        val (api, _) = stack(FakeSpotifyTokenStorage())
        server.enqueue(MockResponse().setResponseCode(429))

        val response = api.getPlayback()

        assertEquals(429, response.code())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `429 com espera longa desiste em vez de travar a chamada`() = runBlocking {
        val (api, _) = stack(FakeSpotifyTokenStorage())
        // O Spotify pode pedir minutos de espera. Dormir o teto e repetir so
        // garante um segundo 429 - e deixa a UI pendurada ate la.
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "120"))
        server.enqueue(json("""{"is_playing":true}"""))

        val startedAt = System.nanoTime()
        val response = api.getPlayback()
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

        assertEquals(429, response.code())
        assertEquals(1, server.requestCount)
        assertTrue("bloqueou a chamada por ${elapsedMs}ms", elapsedMs < 2_000)
    }
}
