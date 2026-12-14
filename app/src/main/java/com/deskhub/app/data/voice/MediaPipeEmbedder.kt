package com.deskhub.app.data.voice

import android.content.Context
import android.util.Log
import com.deskhub.app.features.voice.llm.Embedder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * [Embedder] on-device com o MediaPipe Text Embedder rodando o EmbeddingGemma 300M.
 * O modelo .task NAO vem no app (e grande): e baixado uma vez para o armazenamento
 * interno e reusado, como o modelo da wake word ([VoskWakeWordDetector]).
 *
 * Tudo que falhar (download gated/sem rede, criacao do engine, inferencia) e
 * silencioso e devolve null: o cache semantico trata como miss e o pedido segue
 * pro Tier 1, sem derrubar nada. Como depende de modelo nativo + download, isto so
 * se valida no device, nao em teste de JVM. Observabilidade pela tag [TAG] no logcat.
 */
class MediaPipeEmbedder(
    private val context: Context,
    private val okHttp: OkHttpClient,
) : Embedder {

    private val mutex = Mutex()
    private var embedder: TextEmbedder? = null
    // Marca uma falha definitiva (ex. modelo gated) para nao retentar o download a
    // cada fala; limpa so ao recriar o processo.
    private var failed = false

    override suspend fun embed(text: String): FloatArray? = withContext(Dispatchers.Default) {
        val engine = ensureEmbedder() ?: return@withContext null
        runCatching {
            // floatEmbedding() = float[] (quantize desligado, default), que vira FloatArray.
            engine.embed(text).embeddingResult().embeddings().first().floatEmbedding()
        }.onFailure { Log.w(TAG, "falha ao gerar embedding", it) }.getOrNull()
    }

    // Cria o TextEmbedder uma vez (lazy, sob lock). Null quando o modelo nao esta
    // disponivel ou o engine nao pode ser criado.
    private suspend fun ensureEmbedder(): TextEmbedder? = mutex.withLock {
        embedder?.let { return it }
        if (failed) return null
        try {
            val model = ensureModel()
            // setModelAssetPath aceita um caminho absoluto de arquivo (modelo baixado),
            // nao so um asset empacotado.
            val baseOptions = BaseOptions.builder().setModelAssetPath(model.absolutePath).build()
            val options = TextEmbedder.TextEmbedderOptions.builder()
                .setBaseOptions(baseOptions)
                .build()
            TextEmbedder.createFromOptions(context, options).also { embedder = it }
        } catch (t: Throwable) {
            Log.w(TAG, "embedder indisponivel (modelo/engine)", t)
            failed = true
            null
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
        const val TAG = "SemanticCache"
        const val MODEL_NAME = "embedding_gemma.task"
        // EmbeddingGemma 300M (.task, mixed precision int4+int8). O link do Hugging Face
        // pode exigir aceite de licenca/token; se o download falhar, o cache semantico
        // simplesmente fica inativo (degrada pra miss).
        const val MODEL_URL =
            "https://huggingface.co/litert-community/MediaPipe-TextEmbedder-EmbeddingGemma-300M/" +
                "resolve/main/embedding_gemma.task"
    }
}
