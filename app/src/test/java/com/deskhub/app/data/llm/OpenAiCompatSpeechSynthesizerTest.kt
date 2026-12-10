package com.deskhub.app.data.llm

import com.deskhub.app.features.voice.llm.AssistantConfig
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/**
 * Cobre a traducao da saida de audio da Abacus para bytes tocaveis. O ponto
 * critico: os modelos Gemini TTS devolvem PCM L16 cru (ignoram o format pedido),
 * entao o synthesizer precisa embrulhar em WAV; mp3 real tem que passar intacto.
 */
class OpenAiCompatSpeechSynthesizerTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun synth() = OpenAiCompatSpeechSynthesizer(
        httpClient = OkHttpClient(),
        json = Json { ignoreUnknownKeys = true },
    )

    private fun config() = AssistantConfig(
        baseUrl = server.url("/v1").toString(),
        apiKey = "k",
        model = "route-llm",
    )

    private fun audioResponse(dataBase64: String, format: String) = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        // Inclui campos extras (role, audios, usage) que a Abacus devolve de fato,
        // para garantir que o parse os ignora.
        .setBody(
            """{"id":"x","object":"chat.completion","model":"gemini-2.5-flash-preview-tts",""" +
                """"usage":{"total_tokens":1},"choices":[{"index":0,"finish_reason":"stop",""" +
                """"message":{"role":"assistant","content":"","audios":[],""" +
                """"audio":{"data":"$dataBase64","format":"$format"}}}]}""",
        )

    @Test
    fun `saida L16 volta embrulhada em WAV de 24 kHz preservando o PCM`() = runBlocking {
        val pcm = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        server.enqueue(audioResponse(Base64.getEncoder().encodeToString(pcm), "L16"))

        val out = synth().synthesize(config(), "ola").getOrThrow()

        assertEquals("RIFF", String(out.copyOfRange(0, 4), Charsets.US_ASCII))
        assertEquals("WAVE", String(out.copyOfRange(8, 12), Charsets.US_ASCII))
        // Taxa de amostragem (offset 24) e tamanho do chunk de dados (offset 40).
        assertEquals(24_000, ByteBuffer.wrap(out, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int)
        assertEquals(pcm.size, ByteBuffer.wrap(out, 40, 4).order(ByteOrder.LITTLE_ENDIAN).int)
        // O PCM original fica intacto apos o cabecalho de 44 bytes.
        assertArrayEquals(pcm, out.copyOfRange(44, out.size))
    }

    @Test
    fun `mp3 real passa intacto sem cabecalho WAV`() = runBlocking {
        // ID3 + bytes quaisquer: um container ja tocavel nao deve ser reembrulhado.
        val mp3 = byteArrayOf(0x49, 0x44, 0x33, 0x04, 0x00, 0x00)
        server.enqueue(audioResponse(Base64.getEncoder().encodeToString(mp3), "mp3"))

        val out = synth().synthesize(config(), "ola").getOrThrow()

        assertArrayEquals(mp3, out)
    }

    @Test
    fun `erro HTTP vira falha sem lancar`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("nope"))

        val result = synth().synthesize(config(), "ola")

        assertTrue(result.isFailure)
    }
}
