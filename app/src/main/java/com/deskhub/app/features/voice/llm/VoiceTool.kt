package com.deskhub.app.features.voice.llm

/**
 * Uma ferramenta que o modelo pode chamar: uma operacao tipada sobre os
 * repositories do DeskHub. [spec] e o que o modelo le (nome, descricao, schema
 * dos argumentos); [execute] roda a operacao e devolve uma observacao em texto
 * que volta pro modelo compor a resposta.
 *
 * [destructive] marca as que precisam de confirmacao antes de executar (fatia 3);
 * na fatia 2 todas sao false.
 */
interface VoiceTool {
    val spec: LlmToolSpec
    val destructive: Boolean get() = false

    /**
     * Marca consultas seguras de cachear (ver [IntentCache]): argumentos de
     * enum/vazios, sem data, sem id e sem escrita. So planos de uma unica tool
     * [cacheable] entram no cache de aprendizado. Default false.
     */
    val cacheable: Boolean get() = false

    /**
     * So para tools [destructive]: descreve a acao para o dialog de confirmacao,
     * resolvendo o alvo (ex. busca o titulo do evento pelo id) para a mensagem ficar
     * clara. O cerebro so executa depois do usuario confirmar. Default null (tools
     * nao-destrutivas nao sao chamadas aqui).
     */
    suspend fun confirmation(argumentsJson: String): ConfirmationRequest? = null

    /** Executa a ferramenta. [argumentsJson] e o JSON de argumentos que o modelo mandou. */
    suspend fun execute(argumentsJson: String): String
}
