package com.deskhub.app.features.voice.llm

/**
 * Uma fonte retornada pela busca na web: titulo, um trecho relevante e a URL.
 */
data class WebSearchSource(val title: String, val snippet: String, val url: String)

/**
 * Resultado de uma busca na web. [answer] e uma resposta ja sintetizada pelo
 * provedor quando disponivel (ideal para falar em voz alta); [sources] sao os
 * resultados crus para o modelo compor a resposta quando nao ha answer.
 */
data class WebSearchResult(val answer: String?, val sources: List<WebSearchSource>)

/**
 * Cliente de busca na web — ferramenta NOSSA (a logica fica no app, nao no
 * grounding do gateway). Puro (sem Android) para o cerebro e os testes nao
 * dependerem da impl concreta; a impl real e
 * [com.deskhub.app.data.llm.TavilyWebSearchClient].
 *
 * A chave BYOK vai por parametro (nao no construtor) para a tela de Settings
 * poder testar uma chave ainda nao salva, como no [LlmClient].
 */
interface WebSearchClient {
    /**
     * Uma busca. Nunca lanca: falha de rede/HTTP/parse vira [Result.failure] para
     * o chamador decidir o fallback (o assistente avisa que nao conseguiu buscar).
     */
    suspend fun search(query: String, apiKey: String): Result<WebSearchResult>
}
