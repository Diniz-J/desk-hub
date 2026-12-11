package com.deskhub.app.features.voice.llm

import kotlinx.serialization.json.JsonObject

/**
 * Configuracao BYOK do assistente avancado: o endpoint OpenAI-compativel, a chave
 * da pessoa e o modelo. Vive no [LlmRequest] (nao e dependencia fixa do cliente)
 * para a UI conseguir testar uma config antes de salva-la.
 */
data class AssistantConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
) {
    /** So vale a pena chamar a rede quando os tres campos estao preenchidos. */
    val isUsable: Boolean
        get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
}

/** Papel de uma mensagem no protocolo chat-completions. [wire] e o valor que vai no JSON. */
enum class LlmRole(val wire: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant"),
    TOOL("tool"),
}

/**
 * Uma mensagem da conversa. Um turno do ASSISTANT pode vir so com [toolCalls]
 * (o modelo pediu ferramentas, sem texto). A resposta de uma ferramenta volta
 * como role TOOL com [toolCallId] e [name] preenchidos.
 */
data class LlmMessage(
    val role: LlmRole,
    val content: String? = null,
    val toolCalls: List<LlmToolCall> = emptyList(),
    val toolCallId: String? = null,
    val name: String? = null,
)

/** Pedido do modelo para executar uma ferramenta, com os argumentos em JSON cru. */
data class LlmToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String,
)

/**
 * Ferramenta exposta ao modelo: nome, descricao (o modelo le para decidir) e o
 * JSON Schema dos argumentos. A Fase 2 (fatia 2) preenche isto; a fatia 1 manda
 * a lista vazia.
 */
data class LlmToolSpec(
    val name: String,
    val description: String,
    val parametersSchema: JsonObject,
)

/** Uma chamada ao modelo: a config BYOK, o historico e as ferramentas disponiveis. */
data class LlmRequest(
    val config: AssistantConfig,
    val messages: List<LlmMessage>,
    val tools: List<LlmToolSpec> = emptyList(),
)

/**
 * Resposta do modelo: texto final (quando ha) e/ou ferramentas pedidas. O loop de
 * tool-calling (fatia 2) continua enquanto vierem [toolCalls].
 */
data class LlmResponse(
    val content: String?,
    val toolCalls: List<LlmToolCall> = emptyList(),
)

/**
 * Presets que so pre-preenchem base URL e uma dica de modelo na tela BYOK — a
 * chave e sempre da pessoa. Editaveis depois de aplicados.
 */
enum class LlmPreset(val label: String, val baseUrl: String, val modelHint: String) {
    // Abacus RouteLLM (assinado): modelo ancorado direto no gemini-3.5-flash em vez
    // do roteador "route-llm" — e ~2x mais rapido e o menor flash com bom tool-calling.
    // Editavel depois de aplicado. Serve so como ponto de partida.
    ABACUS("Abacus RouteLLM", "https://routellm.abacus.ai/v1", "gemini-3.5-flash"),
    OPENAI("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
    CUSTOM("Custom", "", ""),
}
