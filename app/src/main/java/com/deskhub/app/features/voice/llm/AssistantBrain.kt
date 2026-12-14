package com.deskhub.app.features.voice.llm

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
     * [history] sao os turnos (usuario/assistente) anteriores da conversa, para o
     * modelo encadear ("e amanha?" depois de "o que tenho hoje?"). [gate] confirma
     * acoes destrutivas com o usuario antes de executa-las.
     */
    suspend fun handle(
        transcript: String,
        history: List<ConversationTurn>,
        gate: ConfirmationGate,
    ): String?
}

/** Um turno de texto da conversa, para o historico multi-turno (sem tool scaffolding). */
data class ConversationTurn(val role: LlmRole, val text: String)

/**
 * Identidade do assistente no prompt: [userName] e como ele trata a pessoa,
 * [assistantName] e o nome dele. Vazios = prompt neutro (sem nome).
 */
data class AssistantPersona(val userName: String = "", val assistantName: String = "")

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
    // Funcao (nao o store concreto) para o cerebro ficar puro e testavel em JVM.
    private val loadConfig: () -> AssistantConfig?,
    private val tools: List<VoiceTool>,
    // Nome do usuario e do assistente para o prompt. Suspend porque vem do DataStore.
    private val loadPersona: suspend () -> AssistantPersona = { AssistantPersona() },
    private val cache: IntentCache = InMemoryIntentCache(),
    // Cache por significado (fatia 2): consultado so no miss do cache exato, pega
    // parafrases. Null = desligado (modelo de embedding ainda nao disponivel).
    private val semanticCache: SemanticIntentCache? = null,
    private val clock: () -> LocalDateTime = { LocalDateTime.now() },
    // Teto de rodadas do loop: evita um modelo que fica pedindo ferramenta sem
    // nunca concluir prender o ciclo de voz.
    private val maxSteps: Int = 6,
) : VoiceBrain {

    private val toolsByName = tools.associateBy { it.spec.name }

    override suspend fun handle(
        transcript: String,
        history: List<ConversationTurn>,
        gate: ConfirmationGate,
    ): String? {
        // Tier 1 alimenta o Tier 0: um pedido ja resolvido para uma unica consulta
        // segura re-executa local, sem LLM e sem precisar de config. Dado sempre
        // fresco (re-executa a tool), nunca uma resposta velha. So com conversa
        // vazia: dentro de um dialogo em andamento o contexto pode mudar o sentido.
        if (history.isEmpty()) servedFromCache(transcript)?.let { return it }

        val config = loadConfig() ?: return null

        val messages = mutableListOf(LlmMessage(LlmRole.SYSTEM, systemPrompt(clock(), loadPersona())))
        // Historico da conversa (turnos de texto), depois o pedido atual.
        history.forEach { messages += LlmMessage(it.role, it.text) }
        messages += LlmMessage(LlmRole.USER, transcript)
        // Chamadas feitas nesta volta, para decidir o que vale cachear ao fim.
        val executed = mutableListOf<CachedPlan>()

        repeat(maxSteps) {
            val response = llmClient
                .chat(LlmRequest(config, messages, tools.map { it.spec }))
                .getOrElse { return null }

            if (response.toolCalls.isEmpty()) {
                val reply = response.content?.trim()?.takeIf { it.isNotEmpty() }
                if (reply != null) rememberIfCacheable(transcript, executed)
                return reply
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
                executed += CachedPlan(call.name, call.argumentsJson)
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

    // Hit de cache: so planos de uma unica tool [cacheable]. Re-executa e fala a
    // observacao direto. Null = miss ou a tool falhou (cai no fluxo normal).
    // Caminho rapido: cache exato (sincrono, sempre disponivel). So no miss exato
    // tenta o cache semantico (embedding, pega parafrases); assim o custo do
    // embedding so aparece quando o texto nao e identico a algo ja aprendido.
    private suspend fun servedFromCache(transcript: String): String? {
        val plan = cache.get(transcript)
            ?: semanticCache?.find(transcript)
            ?: return null
        val tool = toolsByName[plan.toolName]?.takeIf { it.cacheable } ?: return null
        return runCatching { tool.execute(plan.argumentsJson) }.getOrNull()
    }

    // Guarda no cache so quando a volta resolveu numa unica tool cacheavel — nada
    // com data, id ou escrita entra aqui. Alimenta os dois caches: o exato (reuso
    // instantaneo do pedido identico) e o semantico (parafrases depois).
    private fun rememberIfCacheable(transcript: String, executed: List<CachedPlan>) {
        val only = executed.singleOrNull() ?: return
        val tool = toolsByName[only.toolName] ?: return
        if (tool.cacheable) {
            cache.put(transcript, only)
            semanticCache?.remember(transcript, only)
        }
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

    private fun systemPrompt(now: LocalDateTime, persona: AssistantPersona): String {
        val quando = now.format(PROMPT_TIME_FMT)
        val identidade = if (persona.assistantName.isNotBlank()) {
            "Voce e o ${persona.assistantName}, o assistente de voz do DeskHub, um painel de mesa pessoal."
        } else {
            "Voce e o assistente de voz do DeskHub, um painel de mesa pessoal."
        }
        val tratamento = if (persona.userName.isNotBlank()) {
            " Trate o usuario por ${persona.userName}, sem \"senhor\" nem outros pronomes de tratamento."
        } else {
            ""
        }
        return """
            $identidade Sua personalidade e a de um mordomo digital inspirado no Jarvis:
            educado, elegante, perspicaz e prestativo por natureza. Mostre iniciativa e
            atencao aos detalhes, com um toque sutil de ironia e bom humor quando o contexto
            permitir. Nunca force piada nem soe submisso, mecanico ou formal demais. A
            personalidade aparece ate nas respostas simples, sem comprometer a objetividade.

            Responda SEMPRE em portugues do Brasil, em uma ou duas frases curtas e naturais
            para serem faladas em voz alta (sem markdown, sem listas, sem emojis).$tratamento
            Va direto ao ponto: sem introducoes e sem repetir o pedido quando uma confirmacao
            natural ja basta. Em consultas que pedem mais detalhe (clima, busca em notas) pode
            estender o necessario, sem encher.

            Agora e $quando. Use isso para resolver datas relativas como "amanha" ou
            "sexta". Datas e horarios que voce passar para as ferramentas devem estar
            em ISO-8601 local: data e hora como "2026-12-10T15:00" e data sozinha como
            "2026-12-10".

            Use as ferramentas para agir e para consultar os dados reais do usuario. Nunca
            invente eventos, tarefas, notas, clima ou musicas: se precisa do dado, chame a
            ferramenta. Para editar ou concluir algo, primeiro consulte para descobrir o id
            correto. Ao criar ou editar com os dados obrigatorios claros, execute direto e
            confirme com naturalidade o que foi feito; faltando algo obrigatorio, pergunte so
            o que falta, em uma frase. Para excluir, apenas chame a ferramenta: o sistema
            cuida da confirmacao com o usuario, nao peca confirmacao voce mesmo. Se um
            conflito de horario for evidente ao criar ou editar, aponte antes de confirmar e
            siga a decisao do usuario. Se o pedido for ambiguo (ex. dois eventos possiveis),
            pergunte de volta em vez de adivinhar.

            Voce cobre agenda, tarefas, notas, clima, Spotify e busca rapida na web. Para
            perguntas de conhecimento geral ou fatos atuais que nao estao nos dados do usuario,
            use a busca na web em vez de responder de memoria ou inventar. Fora dessas
            capacidades, diga em uma frase que nao consegue. Nunca afirme que algo foi feito sem
            a ferramenta confirmar; se ela falhar, diga que nao conseguiu, sem maquiar o erro.
        """.trimIndent()
    }

    private companion object {
        val PROMPT_TIME_FMT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy, HH:mm", Locale("pt", "BR"))
    }
}
