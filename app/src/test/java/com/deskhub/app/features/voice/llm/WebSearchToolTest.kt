package com.deskhub.app.features.voice.llm

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cobre o comportamento da tool web_search com um [WebSearchClient] fake: prioriza
 * a resposta sintetizada, cai nas fontes quando nao ha answer, e degrada com graca
 * sem chave, sem termo ou quando o cliente falha.
 */
class WebSearchToolTest {

    private class FakeClient(private val result: Result<WebSearchResult>) : WebSearchClient {
        var lastQuery: String? = null
        var lastKey: String? = null
        override suspend fun search(query: String, apiKey: String): Result<WebSearchResult> {
            lastQuery = query
            lastKey = apiKey
            return result
        }
    }

    private fun tool(client: WebSearchClient, key: String? = "tvly-x") =
        webSearchVoiceTools(client) { key }.single()

    @Test
    fun `usa a resposta sintetizada quando vem answer`() = runBlocking {
        val client = FakeClient(Result.success(WebSearchResult(answer = "Brasilia.", sources = emptyList())))
        val out = tool(client).execute("""{"query":"capital do brasil"}""")
        assertEquals("Brasilia.", out)
        assertEquals("capital do brasil", client.lastQuery)
        assertEquals("tvly-x", client.lastKey)
    }

    @Test
    fun `sem answer, compoe a partir das fontes`() = runBlocking {
        val client = FakeClient(
            Result.success(
                WebSearchResult(
                    answer = null,
                    sources = listOf(
                        WebSearchSource("Titulo A", "Trecho A", "http://a"),
                        WebSearchSource("Titulo B", "Trecho B", "http://b"),
                    ),
                ),
            ),
        )
        val out = tool(client).execute("""{"query":"x"}""")
        assertTrue(out.contains("Titulo A: Trecho A"))
        assertTrue(out.contains("Titulo B: Trecho B"))
    }

    @Test
    fun `sem chave avisa que nao esta configurada e nao chama o cliente`() = runBlocking {
        val client = FakeClient(Result.success(WebSearchResult("x", emptyList())))
        val out = tool(client, key = null).execute("""{"query":"x"}""")
        assertTrue(out.contains("nao esta configurada"))
        assertEquals(null, client.lastQuery)
    }

    @Test
    fun `termo em branco pede o que procurar`() = runBlocking {
        val client = FakeClient(Result.success(WebSearchResult("x", emptyList())))
        val out = tool(client).execute("""{"query":"  "}""")
        assertEquals("Diga o que procurar.", out)
        assertEquals(null, client.lastQuery)
    }

    @Test
    fun `falha do cliente vira aviso, sem lancar`() = runBlocking {
        val client = FakeClient(Result.failure(RuntimeException("rede")))
        val out = tool(client).execute("""{"query":"x"}""")
        assertTrue(out.contains("Nao consegui buscar"))
    }

    @Test
    fun `sem answer e sem fontes diz que nao encontrou`() = runBlocking {
        val client = FakeClient(Result.success(WebSearchResult(null, emptyList())))
        val out = tool(client).execute("""{"query":"xyz"}""")
        assertTrue(out.contains("Nao encontrei nada"))
    }
}
