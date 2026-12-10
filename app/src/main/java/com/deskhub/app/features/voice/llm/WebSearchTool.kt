package com.deskhub.app.features.voice.llm

import kotlinx.serialization.Serializable

/**
 * Ferramenta de busca na web (incremento da Fase 2). Deixa o assistente responder
 * perguntas de conhecimento geral ou fatos atuais que nao estao nos dados do
 * usuario, em vez de inventar.
 *
 * [loadApiKey] traz a chave BYOK do store cifrado; sem chave a tool degrada com
 * graca (avisa que a busca nao esta configurada), como as tools do Spotify quando
 * nao conectado.
 */
fun webSearchVoiceTools(client: WebSearchClient, loadApiKey: () -> String?): List<VoiceTool> =
    listOf(WebSearchTool(client, loadApiKey))

private class WebSearchTool(
    private val client: WebSearchClient,
    private val loadApiKey: () -> String?,
) : VoiceTool {
    @Serializable private data class Args(val query: String = "")

    // NAO cacheavel: argumento e texto livre e o resultado muda no tempo (ver IntentCache).
    override val spec = LlmToolSpec(
        name = "web_search",
        description = "Busca rapida na web para perguntas de conhecimento geral ou fatos " +
            "atuais que nao estao nos dados do usuario. Nao use para agenda, tarefas, " +
            "notas, clima ou musica.",
        parametersSchema = objectSchema(
            required = listOf("query"),
            properties = mapOf("query" to stringProp("O que procurar na web.")),
        ),
    )

    override suspend fun execute(argumentsJson: String): String {
        val query = parseArgs(argumentsJson) { Args() }.query.trim()
        if (query.isBlank()) return "Diga o que procurar."
        val apiKey = loadApiKey() ?: return "A busca na web nao esta configurada."
        val result = client.search(query, apiKey).getOrElse { return "Nao consegui buscar na web agora." }
        // Resposta ja sintetizada pela Tavily e o ideal para falar; se nao vier,
        // entrega os melhores trechos para o modelo compor.
        result.answer?.let { return it }
        val sources = result.sources.take(MAX_SOURCES)
        if (sources.isEmpty()) return "Nao encontrei nada sobre \"$query\"."
        return "Resultados: " + sources.joinToString("; ") { "${it.title}: ${it.snippet}" } + "."
    }

    private companion object { const val MAX_SOURCES = 3 }
}
