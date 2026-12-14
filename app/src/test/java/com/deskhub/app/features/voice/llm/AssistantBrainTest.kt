package com.deskhub.app.features.voice.llm

import com.deskhub.app.data.local.dao.SemanticIntentCacheDao
import com.deskhub.app.data.local.entity.SemanticIntentCacheEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cobre o cache de aprendizado (degrau 1): uma consulta cacheavel resolvida pelo
 * LLM e re-servida local no pedido seguinte, sem chamar o modelo; o que nao e uma
 * unica tool cacheavel nunca entra no cache.
 */
class AssistantBrainTest {

    private val config = AssistantConfig(baseUrl = "http://x/v1", apiKey = "k", model = "m")
    private val gate = ConfirmationGate { true }

    private fun spec(name: String) = LlmToolSpec(name, "", JsonObject(emptyMap()))

    private class FakeLlmClient(private val responses: MutableList<LlmResponse>) : LlmClient {
        var callCount = 0
        var lastRequest: LlmRequest? = null
        override suspend fun chat(request: LlmRequest): Result<LlmResponse> {
            callCount++
            lastRequest = request
            return Result.success(responses.removeAt(0))
        }
    }

    private class FakeTool(
        override val spec: LlmToolSpec,
        override val cacheable: Boolean = false,
        override val destructive: Boolean = false,
        private val observation: String = "ok",
    ) : VoiceTool {
        var executeCount = 0
        override suspend fun execute(argumentsJson: String): String {
            executeCount++
            return observation
        }
    }

    @Test fun cacheableQueryIsServedLocallyOnRepeat() = runBlocking {
        val tool = FakeTool(spec("query_tasks"), cacheable = true, observation = "Tarefas: A, B")
        val llm = FakeLlmClient(
            mutableListOf(
                LlmResponse(content = null, toolCalls = listOf(LlmToolCall("1", "query_tasks", "{}"))),
                LlmResponse(content = "voce tem duas tarefas", toolCalls = emptyList()),
            ),
        )
        val brain = AssistantBrain(llm, { config }, listOf(tool))

        val first = brain.handle("quais sao minhas tarefas", emptyList(), gate)
        assertEquals("voce tem duas tarefas", first)
        assertEquals(2, llm.callCount)
        assertEquals(1, tool.executeCount)

        // Repeticao (com pontuacao/maiuscula): resolve pelo cache, sem LLM, falando a
        // observacao fresca da tool.
        val second = brain.handle("Quais sao minhas tarefas?", emptyList(), gate)
        assertEquals("Tarefas: A, B", second)
        assertEquals(2, llm.callCount) // nao chamou o modelo de novo
        assertEquals(2, tool.executeCount) // re-executou a consulta
    }

    @Test fun nonCacheableToolIsNotCached() = runBlocking {
        val tool = FakeTool(spec("create_note"), cacheable = false, observation = "Nota salva.")
        val llm = FakeLlmClient(
            mutableListOf(
                LlmResponse(content = null, toolCalls = listOf(LlmToolCall("1", "create_note", "{}"))),
                LlmResponse(content = "anotado", toolCalls = emptyList()),
                LlmResponse(content = null, toolCalls = listOf(LlmToolCall("2", "create_note", "{}"))),
                LlmResponse(content = "anotado de novo", toolCalls = emptyList()),
            ),
        )
        val brain = AssistantBrain(llm, { config }, listOf(tool))

        brain.handle("anota comprar leite", emptyList(), gate)
        brain.handle("anota comprar leite", emptyList(), gate)
        // Sem cache: o modelo foi chamado nas duas voltas (2 + 2).
        assertEquals(4, llm.callCount)
    }

    @Test fun historyIsSeededAndCacheBypassedMidConversation() = runBlocking {
        val tool = FakeTool(spec("query_agenda"), cacheable = true, observation = "Nada hoje.")
        val llm = FakeLlmClient(
            mutableListOf(LlmResponse(content = "Amanha voce tem dentista.", toolCalls = emptyList())),
        )
        val brain = AssistantBrain(llm, { config }, listOf(tool))
        val history = listOf(
            ConversationTurn(LlmRole.USER, "o que tenho hoje"),
            ConversationTurn(LlmRole.ASSISTANT, "Nada hoje."),
        )

        val reply = brain.handle("e amanha?", history, gate)
        assertEquals("Amanha voce tem dentista.", reply)
        // Com conversa ativa o cache nao e consultado: o modelo foi chamado.
        assertEquals(1, llm.callCount)
        // As mensagens levam system + os 2 turnos do historico + o pedido atual.
        val roles = llm.lastRequest!!.messages.map { it.role }
        assertEquals(
            listOf(LlmRole.SYSTEM, LlmRole.USER, LlmRole.ASSISTANT, LlmRole.USER),
            roles,
        )
        assertEquals("e amanha?", llm.lastRequest!!.messages.last().content)
    }

    @Test fun noConfigReturnsNullWithoutCache() = runBlocking {
        val llm = FakeLlmClient(mutableListOf())
        val brain = AssistantBrain(llm, { null }, emptyList())
        assertEquals(null, brain.handle("qualquer coisa", emptyList(), gate))
        assertEquals(0, llm.callCount)
    }

    @Test fun personaNamesGoIntoTheSystemPrompt() = runBlocking {
        val llm = FakeLlmClient(mutableListOf(LlmResponse(content = "Pronto.", toolCalls = emptyList())))
        val brain = AssistantBrain(
            llm,
            { config },
            emptyList(),
            loadPersona = { AssistantPersona(userName = "Diniz", assistantName = "Jarvis") },
        )

        brain.handle("oi", emptyList(), gate)

        val systemPrompt = llm.lastRequest!!.messages.first { it.role == LlmRole.SYSTEM }.content.orEmpty()
        assertTrue(systemPrompt.contains("Jarvis"))
        assertTrue(systemPrompt.contains("Diniz"))
    }

    // Embedder fake: frase -> vetor; frase desconhecida devolve null (modelo nao pronto).
    private class FakeEmbedder(private val vectors: Map<String, FloatArray>) : Embedder {
        override suspend fun embed(text: String): FloatArray? = vectors[text]
    }

    private class FakeSemanticDao : SemanticIntentCacheDao {
        val rows = linkedMapOf<String, SemanticIntentCacheEntity>()
        override suspend fun loadAll() = rows.values.toList()
        override suspend fun upsert(entity: SemanticIntentCacheEntity) { rows[entity.transcript] = entity }
        override suspend fun trim(maxEntries: Int) {}
    }

    @Test fun semanticCacheServesParaphraseOnExactMiss() = runBlocking {
        val tool = FakeTool(spec("query_weather"), cacheable = true, observation = "Hoje: sol.")
        val llm = FakeLlmClient(
            mutableListOf(
                LlmResponse(content = null, toolCalls = listOf(LlmToolCall("1", "query_weather", "{}"))),
                LlmResponse(content = "esta ensolarado", toolCalls = emptyList()),
            ),
        )
        // "o tempo hoje" e a parafrase "como esta o clima agora" apontam para vetores
        // proximos (cosseno > 0.85); um pedido distante nao entraria aqui.
        val semantic = SemanticIntentCache(
            FakeEmbedder(
                mapOf(
                    "o tempo hoje" to floatArrayOf(1f, 0f),
                    "como esta o clima agora" to floatArrayOf(0.98f, 0.2f),
                ),
            ),
            FakeSemanticDao(),
            // Unconfined: o remember (fire-and-forget) roda inline, deixando o teste
            // deterministico sem precisar de TestScheduler.
            CoroutineScope(Dispatchers.Unconfined),
        )
        val brain = AssistantBrain(llm, { config }, listOf(tool), semanticCache = semantic)

        val first = brain.handle("o tempo hoje", emptyList(), gate)
        assertEquals("esta ensolarado", first)
        assertEquals(2, llm.callCount)
        assertEquals(1, tool.executeCount)

        // Pedido diferente no texto (miss do cache exato) mas de mesmo sentido:
        // resolve pelo cache semantico, sem LLM, re-executando a tool.
        val second = brain.handle("como esta o clima agora", emptyList(), gate)
        assertEquals("Hoje: sol.", second)
        assertEquals(2, llm.callCount) // modelo nao foi chamado de novo
        assertEquals(2, tool.executeCount) // consulta re-executada (dado fresco)
    }
}
