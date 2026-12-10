package com.deskhub.app.data.llm

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Cobre o parse da resposta da Tavily e o contrato de nunca lancar: answer +
 * fontes, answer vazia virando null, e erro HTTP virando [Result.failure].
 */
class TavilyWebSearchClientTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun client() = TavilyWebSearchClient(
        httpClient = OkHttpClient(),
        json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false },
        endpoint = server.url("/search").toString(),
    )

    @Test
    fun `parseia answer e fontes, ignorando campos extras`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """{"query":"q","response_time":0.5,"answer":"Resposta.","results":[""" +
                    """{"title":"T1","url":"http://1","content":"C1","score":0.9},""" +
                    """{"title":"T2","url":"http://2","content":"C2","score":0.8}]}""",
            ),
        )

        val result = client().search("q", "tvly-x").getOrThrow()

        assertEquals("Resposta.", result.answer)
        assertEquals(2, result.sources.size)
        assertEquals("T1", result.sources[0].title)
        assertEquals("C2", result.sources[1].snippet)
    }

    @Test
    fun `answer em branco vira null`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"answer":"  ","results":[]}"""),
        )

        val result = client().search("q", "tvly-x").getOrThrow()

        assertNull(result.answer)
        assertTrue(result.sources.isEmpty())
    }

    @Test
    fun `erro HTTP vira falha sem lancar`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("unauthorized"))

        val result = client().search("q", "bad-key")

        assertTrue(result.isFailure)
    }
}
