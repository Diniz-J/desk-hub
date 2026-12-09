package com.deskhub.app.features.voice.llm

/**
 * Cliente de um modelo de linguagem via protocolo OpenAI chat-completions. Puro
 * (sem Android), para o cerebro da Fase 2 e os testes nao dependerem de uma impl
 * concreta. A impl real e
 * [com.deskhub.app.data.llm.OpenAiCompatLlmClient].
 *
 * A config BYOK vai no [LlmRequest], nao no construtor, para a tela de Settings
 * conseguir testar uma config ainda nao salva.
 */
interface LlmClient {
    /**
     * Uma rodada de chat-completions. Nunca lanca: falha de rede/HTTP/parse vira
     * [Result.failure] para o chamador decidir o fallback (a Fase 1 por regra
     * segue funcionando quando o LLM falha).
     */
    suspend fun chat(request: LlmRequest): Result<LlmResponse>
}
