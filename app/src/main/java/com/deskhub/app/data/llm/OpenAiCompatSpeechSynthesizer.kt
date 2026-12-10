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
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
 *
 * Os modelos Gemini TTS ignoram o `format` pedido e sempre devolvem PCM L16 cru
 * (16-bit little-endian, mono, 24 kHz). Como o MediaPlayer nao toca PCM sem
 * container, embrulhamos a saida L16 num cabecalho WAV. [pcmSampleRate] e a taxa
 * dessa saida crua.
 */
class OpenAiCompatSpeechSynthesizer(
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val model: String = "gemini-2.5-flash-preview-tts",
    private val voice: String = "nova",
    private val pcmSampleRate: Int = 24_000,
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
                    val audio = parsed.choices.firstOrNull()?.message?.audio
                        ?: error("Resposta sem audio")
                    val bytes = Base64.getDecoder().decode(audio.data ?: error("Resposta sem audio"))
                    // Gemini TTS devolve PCM L16 cru; embrulha em WAV pro MediaPlayer
                    // tocar. mp3/wav reais (modelos OpenAI) ja vem tocaveis e passam direto.
                    if (audio.format.equals("L16", ignoreCase = true)) {
                        wrapPcmAsWav(bytes, pcmSampleRate)
                    } else {
                        bytes
                    }
                }
            }
        }

    // Monta um WAV PCM minimo (cabecalho de 44 bytes, little-endian) ao redor das
    // amostras L16, para o MediaPlayer reconhecer o container.
    private fun wrapPcmAsWav(
        pcm: ByteArray,
        sampleRate: Int,
        channels: Int = 1,
        bitsPerSample: Int = 16,
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // tamanho do subchunk fmt (PCM)
        header.putShort(1.toShort()) // formato de audio = PCM
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(blockAlign.toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(pcm.size)
        return header.array() + pcm
    }

    private companion object {
        val JSON_MEDIA = "application/json".toMediaType()

        // Pede entonacao natural (senao o Gemini TTS le monotono, "robotico") e, ao
        // mesmo tempo, garante leitura verbatim: modelos de audio tendem a "responder"
        // o texto em vez de so le-lo. Mantem a fala exatamente igual, em PT-BR.
        const val SYSTEM_PROMPT =
            "Você é a voz de um assistente pessoal. Leia a mensagem em português do " +
                "Brasil com entonação natural, calorosa e conversacional, como uma pessoa " +
                "falando, nunca monótono. Pronuncie nomes próprios de pessoas com " +
                "naturalidade e a pronúncia correta do português do Brasil, sem soletrar " +
                "nem mudar a entonação. Leia exatamente as palavras, sem adicionar nem " +
                "remover nada."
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
