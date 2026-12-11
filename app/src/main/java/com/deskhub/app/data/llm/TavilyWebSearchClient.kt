package com.deskhub.app.data.llm

import com.deskhub.app.features.voice.llm.WebSearchClient
import com.deskhub.app.features.voice.llm.WebSearchResult
import com.deskhub.app.features.voice.llm.WebSearchSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Impl do [WebSearchClient] via API da Tavily (busca feita para LLM: devolve uma
 * resposta ja sintetizada + fontes limpas). Fala OkHttp direto, igual ao
 * [OpenAiCompatLlmClient]. Nunca lanca: tudo vira [Result].
 *
 * O [endpoint] e fixo em producao (a Tavily nao e BYOK de URL, so de chave); fica
 * como parametro para os testes apontarem para um MockWebServer.
 */
class TavilyWebSearchClient(
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val endpoint: String = DEFAULT_ENDPOINT,
) : WebSearchClient {

    override suspend fun search(query: String, apiKey: String): Result<WebSearchResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = SearchRequestDto(api_key = apiKey, query = query)
                val body = json.encodeToString(SearchRequestDto.serializer(), payload)
                    .toRequestBody(JSON_MEDIA)
                val httpRequest = Request.Builder()
                    .url(endpoint)
                    .post(body)
                    .build()

                httpClient.newCall(httpRequest).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        // Sem a chave na mensagem (ela vai no corpo, nunca em log).
                        error("HTTP ${response.code}: ${raw.take(300)}")
                    }
                    val parsed = json.decodeFromString(SearchResponseDto.serializer(), raw)
                    WebSearchResult(
                        answer = parsed.answer?.trim()?.takeIf { it.isNotEmpty() },
                        sources = parsed.results.map {
                            WebSearchSource(
                                title = it.title.trim(),
                                snippet = it.content.trim(),
                                url = it.url.trim(),
                            )
                        },
                    )
                }
            }
        }

    @Serializable
    private data class SearchRequestDto(
        val api_key: String,
        val query: String,
        val max_results: Int = 5,
        val include_answer: Boolean = true,
        val search_depth: String = "basic",
    )

    @Serializable
    private data class SearchResponseDto(
        val answer: String? = null,
        val results: List<ResultDto> = emptyList(),
    )

    @Serializable
    private data class ResultDto(
        val title: String = "",
        val url: String = "",
        val content: String = "",
    )

    private companion object {
        const val DEFAULT_ENDPOINT = "https://api.tavily.com/search"
        val JSON_MEDIA = "application/json".toMediaType()
    }
}
