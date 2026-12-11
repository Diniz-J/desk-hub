package com.deskhub.app.data.llm

import com.deskhub.app.features.voice.llm.LlmClient
import com.deskhub.app.features.voice.llm.LlmMessage
import com.deskhub.app.features.voice.llm.LlmRequest
import com.deskhub.app.features.voice.llm.LlmResponse
import com.deskhub.app.features.voice.llm.LlmRole
import com.deskhub.app.features.voice.llm.LlmToolCall
import com.deskhub.app.features.voice.llm.LlmToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Impl do [LlmClient] via protocolo OpenAI chat-completions. Fala OkHttp direto
 * (nao Retrofit) porque a base URL e BYOK e muda em runtime — um Retrofit de base
 * fixa nao serve. Nunca lanca: tudo vira [Result].
 *
 * O [json] precisa de encodeDefaults=true (para mandar "type":"function" nas
 * tools) e explicitNulls=false (para nao mandar campos nulos). O ServiceLocator
 * monta assim.
 */
class OpenAiCompatLlmClient(
    private val httpClient: OkHttpClient,
    private val json: Json,
) : LlmClient {

    override suspend fun chat(request: LlmRequest): Result<LlmResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = request.config.baseUrl.trimEnd('/') + "/chat/completions"
                val payload = ChatRequestDto(
                    model = request.config.model,
                    messages = request.messages.map { it.toDto() },
                    tools = request.tools.takeIf { it.isNotEmpty() }?.map { it.toDto() },
                    maxTokens = MAX_TOKENS,
                )
                val body = json.encodeToString(ChatRequestDto.serializer(), payload)
                    .toRequestBody(JSON_MEDIA)
                val httpRequest = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${request.config.apiKey}")
                    .post(body)
                    .build()

                httpClient.newCall(httpRequest).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        // Mensagem curta e sem a chave (que fica so no header).
                        error("HTTP ${response.code}: ${raw.take(300)}")
                    }
                    val parsed = json.decodeFromString(ChatResponseDto.serializer(), raw)
                    val message = parsed.choices.firstOrNull()?.message
                        ?: error("Resposta sem choices")
                    LlmResponse(
                        content = message.content,
                        toolCalls = message.toolCalls.orEmpty().map { it.toDomain() },
                    )
                }
            }
        }

    // --- Mapeamento dominio -> DTO do protocolo ---

    private fun LlmMessage.toDto(): MessageDto = MessageDto(
        role = role.wire,
        content = content,
        toolCalls = toolCalls.takeIf { it.isNotEmpty() }?.map {
            ToolCallDto(id = it.id, function = FunctionCallDto(it.name, it.argumentsJson))
        },
        toolCallId = toolCallId,
        name = name,
    )

    private fun LlmToolSpec.toDto(): ToolDto =
        ToolDto(function = FunctionDefDto(name, description, parametersSchema))

    private fun ToolCallDto.toDomain(): LlmToolCall =
        LlmToolCall(id = id, name = function.name, argumentsJson = function.arguments)

    private companion object {
        val JSON_MEDIA = "application/json".toMediaType()

        // Teto de seguranca por chamada (custo/latencia): segura uma resposta que
        // dispare. Alto o bastante para nunca cortar os argumentos de uma tool-call
        // nem uma resposta falada de 1-2 frases — a brevidade de fato vem do prompt.
        const val MAX_TOKENS = 300
    }
}

// DTOs do protocolo chat-completions. Privados ao arquivo: o resto do app so
// conhece os tipos de dominio (Llm*).

@Serializable
private data class ChatRequestDto(
    val model: String,
    val messages: List<MessageDto>,
    val tools: List<ToolDto>? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
)

@Serializable
private data class MessageDto(
    val role: String,
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<ToolCallDto>? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    val name: String? = null,
)

@Serializable
private data class ToolCallDto(
    val id: String = "",
    val type: String = "function",
    val function: FunctionCallDto,
)

@Serializable
private data class FunctionCallDto(
    val name: String,
    val arguments: String = "",
)

@Serializable
private data class ToolDto(
    val type: String = "function",
    val function: FunctionDefDto,
)

@Serializable
private data class FunctionDefDto(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

@Serializable
private data class ChatResponseDto(
    val choices: List<ChoiceDto> = emptyList(),
)

@Serializable
private data class ChoiceDto(
    val message: MessageDto = MessageDto(role = "assistant"),
)
