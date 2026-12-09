package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.llm.AssistantConfigStore
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Cerebro de linguagem natural (Tier 1 da cascata). Roda um loop de tool-calling:
 * manda o pedido + o catalogo de [VoiceTool] pro modelo, executa as ferramentas
 * que ele pedir, devolve as observacoes e repete ate ele responder em texto.
 *
 * E o seam NOVO da Fase 2 — nao substitui o [com.deskhub.app.features.voice.IntentParser]
 * (que e one-shot e continua como Tier 0 barato/offline). So e acionado quando o
 * Tier 0 nao reconhece a frase.
 */
fun interface VoiceBrain {
    /**
     * Resolve o pedido em linguagem natural e devolve a fala em PT-BR, ou null
     * quando indisponivel (sem config BYOK, falha de rede, ou o modelo nao
     * concluiu) — ai o chamador cai no fallback "nao entendi".
     *
     * [gate] confirma acoes destrutivas com o usuario antes de executa-las.
     */
    suspend fun handle(transcript: String, gate: ConfirmationGate): String?
}

/** Descreve uma acao destrutiva para o dialog de confirmacao. */
data class ConfirmationRequest(
    val title: String,
    val message: String,
    val confirmLabel: String,
)

/**
 * Ponte entre o loop de tool-calling e o dialog de confirmacao da UI. [confirm]
 * suspende ate o usuario decidir; true = confirmado, false = cancelado.
 */
fun interface ConfirmationGate {
    suspend fun confirm(request: ConfirmationRequest): Boolean
}

class AssistantBrain(
    private val llmClient: LlmClient,
    private val configStore: AssistantConfigStore,
    private val tools: List<VoiceTool>,
    private val clock: () -> LocalDateTime = { LocalDateTime.now() },
    // Teto de rodadas do loop: evita um modelo que fica pedindo ferramenta sem
    // nunca concluir prender o ciclo de voz.
    private val maxSteps: Int = 6,
) : VoiceBrain {

    private val toolsByName = tools.associateBy { it.spec.name }

    override suspend fun handle(transcript: String, gate: ConfirmationGate): String? {
        val config = configStore.load() ?: return null

        val messages = mutableListOf(
            LlmMessage(LlmRole.SYSTEM, systemPrompt(clock())),
            LlmMessage(LlmRole.USER, transcript),
        )

        repeat(maxSteps) {
            val response = llmClient
                .chat(LlmRequest(config, messages, tools.map { it.spec }))
                .getOrElse { return null }

            if (response.toolCalls.isEmpty()) {
                return response.content?.trim()?.takeIf { it.isNotEmpty() }
            }

            // Registra o turno do assistant (com os pedidos de ferramenta) e, em
            // seguida, uma mensagem TOOL por chamada com a observacao.
            messages += LlmMessage(
                role = LlmRole.ASSISTANT,
                content = response.content,
                toolCalls = response.toolCalls,
            )
            for (call in response.toolCalls) {
                val tool = toolsByName[call.name]
                val observation = when {
                    tool == null -> "Erro: ferramenta desconhecida '${call.name}'."
                    tool.destructive -> executeWithConfirmation(tool, call.argumentsJson, gate)
                    else -> runCatching { tool.execute(call.argumentsJson) }
                        .getOrElse { "Erro ao executar '${call.name}': ${it.message}" }
                }
                messages += LlmMessage(
                    role = LlmRole.TOOL,
                    content = observation,
                    toolCallId = call.id,
                    name = call.name,
                )
            }
        }

        // Estourou o teto de passos sem uma resposta final.
        return null
    }

    // Acao destrutiva: pede confirmacao antes de executar. Sem confirmar, nao toca
    // no dado — o modelo recebe a observacao e avisa que cancelou.
    private suspend fun executeWithConfirmation(
        tool: VoiceTool,
        argumentsJson: String,
        gate: ConfirmationGate,
    ): String {
        val request = tool.confirmation(argumentsJson)
            ?: return "Erro: nao foi possivel preparar a confirmacao de '${tool.spec.name}'."
        if (!gate.confirm(request)) {
            return "O usuario nao confirmou; a acao foi cancelada."
        }
        return runCatching { tool.execute(argumentsJson) }
            .getOrElse { "Erro ao executar '${tool.spec.name}': ${it.message}" }
    }

    private fun systemPrompt(now: LocalDateTime): String {
        val quando = now.format(PROMPT_TIME_FMT)
        return """
            Voce e o assistente de voz do DeskHub, um painel de mesa pessoal. Responda
            SEMPRE em portugues do Brasil, em uma ou duas frases curtas, naturais para
            serem faladas em voz alta (sem markdown, sem listas, sem emojis).

            Agora e $quando. Use isso para resolver datas relativas como "amanha" ou
            "sexta". Datas e horarios que voce passar para as ferramentas devem estar
            em ISO-8601 local: data e hora como "2026-12-10T15:00" e data sozinha como
            "2026-12-10".

            Use as ferramentas para agir e para consultar os dados reais do usuario.
            Nunca invente eventos, tarefas, notas ou clima: se precisa do dado, chame a
            ferramenta. Para editar ou concluir algo, primeiro consulte para descobrir o
            id correto. Se o pedido for ambiguo (ex. dois eventos possiveis), pergunte de
            volta em vez de adivinhar. Se o pedido estiver fora do que as ferramentas
            cobrem, diga isso em uma frase.
        """.trimIndent()
    }

    private companion object {
        val PROMPT_TIME_FMT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy, HH:mm", Locale("pt", "BR"))
    }
}
