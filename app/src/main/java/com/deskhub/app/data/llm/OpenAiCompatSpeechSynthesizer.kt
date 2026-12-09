package com.deskhub.app.data.llm

import com.deskhub.app.features.voice.llm.AssistantConfig
import com.deskhub.app.features.voice.llm.SpeechSynthesizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64

/**
 * Impl do [SpeechSynthesizer] pelo caminho de audio do protocolo chat-completions
 * (campos modalities + audio), que a Abacus RouteLLM e os modelos de audio da
 * OpenAI usam — nao ha endpoint /audio/speech dedicado. Fala OkHttp direto (base
 * URL BYOK muda em runtime) e devolve os bytes do mp3. Nunca lanca: tudo vira
 * [Result].
 *
 * [model] e [voice] sao os do TTS (nao o modelo do cerebro, que vem no
 * [AssistantConfig]). Default no Gemini 2.5 Flash TTS: no catalogo da Abacus a
 * saida de audio dele custa ~zero, enquanto modelos de audio da OpenAI cobram caro
 * pelo audio gerado — como o TTS roda a cada resposta, isso domina o custo. A voz
 * (nome estilo OpenAI) e mapeada para a voz Gemini equivalente. Trocaveis pelo
 * construtor se o onboarding definir outro.
 */
class OpenAiCompatSpeechSynthesizer(
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val model: String = "gemini-2.5-flash-preview-tts",
    private val voice: String = "nova",
) : SpeechSynthesizer {

    override suspend fun synthesize(config: AssistantConfig, text: String): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = config.baseUrl.trimEnd('/') + "/chat/completions"
                val payload = AudioRequestDto(
                    model = model,
                    messages = listOf(
                        AudioMessageDto("system", SYSTEM_PROMPT),
                        AudioMessageDto("user", text),
                    ),
                    modalities = listOf("text", "audio"),
                    audio = AudioParamsDto(voice = voice, format = "mp3"),
                )
                val body = json.encodeToString(AudioRequestDto.serializer(), payload)
                    .toRequestBody(JSON_MEDIA)
                val httpRequest = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${config.apiKey}")
                    .post(body)
                    .build()

                httpClient.newCall(httpRequest).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        // Mensagem curta e sem a chave (que fica so no header).
                        error("HTTP ${response.code}: ${raw.take(300)}")
                    }
                    val parsed = json.decodeFromString(AudioResponseDto.serializer(), raw)
                    val base64 = parsed.choices.firstOrNull()?.message?.audio?.data
                        ?: error("Resposta sem audio")
                    Base64.getDecoder().decode(base64)
                }
            }
        }

    private companion object {
        val JSON_MEDIA = "application/json".toMediaType()

        // Garante leitura verbatim: modelos de audio tendem a "responder" o texto
        // em vez de so le-lo. Mantem a fala exatamente igual, em PT-BR.
        const val SYSTEM_PROMPT =
            "Voce e um motor de texto-para-voz. Fale a mensagem do usuario exatamente " +
                "como esta, em portugues do Brasil, sem adicionar nem remover nada."
    }
}

// DTOs do caminho de audio do protocolo chat-completions. Privados ao arquivo.

@Serializable
private data class AudioRequestDto(
    val model: String,
    val messages: List<AudioMessageDto>,
    val modalities: List<String>,
    val audio: AudioParamsDto,
)

@Serializable
private data class AudioMessageDto(val role: String, val content: String)

@Serializable
private data class AudioParamsDto(val voice: String, val format: String)

@Serializable
private data class AudioResponseDto(val choices: List<AudioChoiceDto> = emptyList())

@Serializable
private data class AudioChoiceDto(val message: AudioMessageResultDto = AudioMessageResultDto())

@Serializable
private data class AudioMessageResultDto(
    val content: String? = null,
    val audio: AudioDataDto? = null,
)

@Serializable
private data class AudioDataDto(val data: String? = null, val format: String? = null)
