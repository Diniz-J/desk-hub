package com.deskhub.app.data.voice

import android.content.Context
import android.util.Log
import com.deskhub.app.features.voice.llm.Embedder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * [Embedder] on-device com o MediaPipe Text Embedder rodando o EmbeddingGemma 300M.
 * O modelo .task NAO vem no app (~175 MB): e baixado uma vez para o armazenamento
 * interno e reusado, como o modelo da wake word ([VoskWakeWordDetector]).
 *
 * Preparo (download + criacao do engine) roda EM BACKGROUND e NAO bloqueia quem
 * chama [embed]: ate o modelo ficar pronto, [embed] devolve null e quem usa trata
 * como ausencia de resultado — um pedido de voz nunca fica preso esperando o
 * download. Qualquer falha (download sem rede, engine, inferencia) tambem vira null.
 *
 * No Galaxy Tab A7 Lite a inferencia custa ~4s por embedding (medido): pesado demais
 * para um cache de latencia, mas aceitavel para busca semantica (RAG), onde o custo
 * compra uma capacidade. Como depende de modelo nativo + download, so se valida no
 * device; observabilidade pela tag [TAG] no logcat.
 */
class MediaPipeEmbedder(
    private val context: Context,
    private val okHttp: OkHttpClient,
) : Embedder {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var embedder: TextEmbedder? = null
    @Volatile private var preparing = false
    // Falha definitiva (ex. sem rede/engine): nao retenta a cada chamada; limpa so ao
    // recriar o processo.
    @Volatile private var failed = false

    init {
        // Prepara o engine assim que o componente e criado (nao na 1a chamada): a busca
        // ja fica util no primeiro pedido, em vez de gastar as primeiras interacoes so
        // esquentando o modelo.
        prepareInBackground()
    }

    override suspend fun embed(text: String): FloatArray? {
        val engine = embedder ?: run {
            prepareInBackground() // dispara 1x; ate ficar pronto, devolve null sem travar
            return null
        }
        return withContext(Dispatchers.Default) {
            // floatEmbedding() = float[] (quantize desligado, default), que vira FloatArray.
            val t0 = System.currentTimeMillis()
            runCatching {
                engine.embed(text).embeddingResult().embeddings().first().floatEmbedding()
            }.onSuccess { Log.i(TAG, "embed ${System.currentTimeMillis() - t0}ms dim=${it.size}") }
                .onFailure { Log.w(TAG, "falha ao gerar embedding", it) }
                .getOrNull()
        }
    }

    // Baixa o modelo e cria o engine UMA vez, em background. O download e grande e nao
    // pode prender quem chama [embed], por isso nao e feito no caminho dele.
    @Synchronized
    private fun prepareInBackground() {
        if (preparing || failed || embedder != null) return
        preparing = true
        scope.launch {
            try {
                val model = ensureModel()
                // setModelAssetPath aceita um caminho absoluto de arquivo (modelo baixado),
                // nao so um asset empacotado.
                val baseOptions = BaseOptions.builder().setModelAssetPath(model.absolutePath).build()
                val options = TextEmbedder.TextEmbedderOptions.builder()
                    .setBaseOptions(baseOptions)
                    .build()
                embedder = TextEmbedder.createFromOptions(context, options)
                Log.i(TAG, "embedder pronto")
            } catch (t: Throwable) {
                Log.w(TAG, "embedder indisponivel (modelo/engine)", t)
                failed = true
            } finally {
                preparing = false
            }
        }
    }

    // Baixa o .task uma vez para o armazenamento interno. Download atomico: grava num
    // .part e so renomeia ao terminar, entao a presenca do arquivo final = pronto e um
    // download interrompido nao passa por bom.
    private fun ensureModel(): File {
        val dir = File(context.filesDir, "embedding").apply { mkdirs() }
        val model = File(dir, MODEL_NAME)
        if (model.exists() && model.length() > 0) return model
        val part = File(dir, "$MODEL_NAME.part")
        if (part.exists()) part.delete()
        Log.i(TAG, "baixando o modelo de embedding (arquivo grande, uma vez)")
        val request = Request.Builder().url(MODEL_URL).build()
        okHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("download do modelo falhou: ${response.code}")
            val body = response.body ?: throw IOException("download do modelo sem corpo")
            body.byteStream().use { input -> part.outputStream().use { input.copyTo(it) } }
        }
        if (!part.renameTo(model)) throw IOException("nao foi possivel finalizar o modelo baixado")
        Log.i(TAG, "modelo de embedding pronto em $model")
        return model
    }

    private companion object {
        const val TAG = "SemanticSearch"
        const val MODEL_NAME = "embedding_gemma.task"
        // EmbeddingGemma 300M (.task, mixed precision int4+int8), ~175 MB, publico no
        // Hugging Face. Se o download falhar, a busca semantica fica indisponivel.
        const val MODEL_URL =
            "https://huggingface.co/litert-community/MediaPipe-TextEmbedder-EmbeddingGemma-300M/" +
                "resolve/main/embedding_gemma.task"
    }
}
