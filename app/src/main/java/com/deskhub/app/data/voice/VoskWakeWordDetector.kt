package com.deskhub.app.data.voice

import android.content.Context
import android.util.Log
import com.deskhub.app.features.voice.llm.normalizeTranscript
import com.deskhub.app.features.voice.wakeword.WakeWordDetector
import com.deskhub.app.features.voice.wakeword.WakeWordStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/**
 * Detector de palavra-gatilho com Vosk (reconhecimento offline). Escuta o microfone em
 * modo de gramatica fechada — so a frase configurada e "[unk]" — para gastar pouco e
 * disparar so no gatilho. O modelo PT (~40 MB) NAO vem no app: e baixado uma vez no
 * primeiro start e descompactado no armazenamento interno, depois reusado.
 *
 * O [Model] carregado fica em cache pela vida do detector (singleton de processo): cada
 * ciclo de voz solta e retoma o microfone, e recarregar o modelo do disco a cada rearme
 * custava ~1,9s mortos entre falas. Por isso [stop] solta so o microfone ([SpeechService])
 * e mantem o modelo quente; o [Recognizer] (barato) e recriado a cada [start]. O modelo
 * fica residente de proposito num device dedicado — e o reload repetido, nao a RAM ociosa,
 * o custo que doi aqui.
 *
 * Tudo que falhar (download, modelo, microfone) e silencioso: a escuta simplesmente nao
 * liga, sem derrubar o app. Como o engine e nativo e precisa de mic + modelo, isto so se
 * valida no device, nao em teste de JVM.
 */
class VoskWakeWordDetector(
    private val context: Context,
    private val okHttp: OkHttpClient,
    // Frase-gatilho atual (lida das preferencias). Vazia cai no padrao.
    private val phrase: () -> String,
) : WakeWordDetector {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _status = MutableStateFlow(WakeWordStatus.OFF)
    override val status: StateFlow<WakeWordStatus> = _status.asStateFlow()
    private var model: Model? = null
    private var speechService: SpeechService? = null
    private var starting = false

    override fun start(onWake: () -> Unit) {
        if (speechService != null || starting) return
        starting = true
        _status.value = WakeWordStatus.PREPARING
        Log.i(TAG, "start: preparando (frase='${phrase()}')")
        scope.launch {
            try {
                // Reusa o modelo ja carregado; so no 1o start (ou apos release) baixa+carrega.
                val loaded = model ?: run {
                    val dir = ensureModel() // baixa+descompacta se ainda nao existe
                    Log.i(TAG, "modelo pronto em $dir; carregando engine")
                    Model(dir.absolutePath).also { model = it }
                }
                val recognizer = Recognizer(loaded, SAMPLE_RATE, grammar())
                val service = SpeechService(recognizer, SAMPLE_RATE)
                withContext(Dispatchers.Main) {
                    // Pode ter sido cancelado (stop) durante o download/carga. O modelo
                    // carregado fica em cache para o proximo start — so o servico cai.
                    if (!starting) {
                        service.shutdown()
                        return@withContext
                    }
                    speechService = service
                    service.startListening(listener(onWake))
                    _status.value = WakeWordStatus.LISTENING
                    Log.i(TAG, "escutando o gatilho; grammar=${grammar()}")
                }
            } catch (t: Throwable) {
                // Sem wake word desta vez; segue sem travar nada (mas registra o motivo).
                Log.w(TAG, "falha ao iniciar a wake word", t)
                _status.value = WakeWordStatus.ERROR
            } finally {
                starting = false
            }
        }
    }

    override fun stop() {
        starting = false
        speechService?.stop()
        speechService?.shutdown()
        speechService = null
        // Mantem o [model] quente para o proximo start rearmar sem reload de disco.
        _status.value = WakeWordStatus.OFF
    }

    // Gramatica JSON com a frase + "[unk]" (o catch-all evita a busca travar em audio
    // fora do vocabulario). Frase em minusculas; vazia vira o padrao.
    private fun grammar(): String {
        val p = phrase().ifBlank { DEFAULT_PHRASE }.lowercase()
        return "[\"$p\", \"[unk]\"]"
    }

    private fun listener(onWake: () -> Unit) = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) = check(hypothesis, onWake)
        override fun onResult(hypothesis: String?) = check(hypothesis, onWake)
        override fun onFinalResult(hypothesis: String?) {}
        override fun onError(e: Exception?) {}
        override fun onTimeout() {}
    }

    // A hipotese vem como JSON ({"partial":"..."}); normalizeTranscript tira pontuacao e
    // acento, entao basta ver se o texto contem a frase-alvo normalizada.
    private fun check(hypothesis: String?, onWake: () -> Unit) {
        val heard = hypothesis ?: return
        val normalized = normalizeTranscript(heard)
        val target = normalizeTranscript(phrase().ifBlank { DEFAULT_PHRASE })
        if (target.isNotBlank() && normalized.contains(target)) {
            Log.i(TAG, "gatilho detectado ('$target')")
            onWake()
        }
    }

    // Garante o modelo no disco: devolve a pasta; baixa+descompacta se ainda nao houver.
    // Um marcador [.ready] gravado so apos o unzip completo sinaliza "pronto" — assim nao
    // re-baixa a cada start e um download interrompido nao passa por bom (layout do modelo
    // varia, entao nao da pra checar por um arquivo especifico dele).
    private fun ensureModel(): File {
        val root = File(context.filesDir, "vosk")
        val modelDir = File(root, MODEL_NAME)
        val ready = File(modelDir, ".ready")
        if (ready.exists()) return modelDir
        // Sem marcador: (re)baixa limpo, descartando qualquer sobra de tentativa anterior.
        if (modelDir.exists()) modelDir.deleteRecursively()
        root.mkdirs()
        val zip = File(root, "$MODEL_NAME.zip")
        val request = Request.Builder().url(MODEL_URL).build()
        okHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("download do modelo falhou: ${response.code}")
            val body = response.body ?: throw IOException("download do modelo sem corpo")
            body.byteStream().use { input -> zip.outputStream().use { input.copyTo(it) } }
        }
        unzip(zip, root)
        zip.delete()
        if (!modelDir.exists()) throw IOException("modelo nao encontrado apos descompactar")
        ready.createNewFile()
        return modelDir
    }

    private fun unzip(zip: File, dest: File) {
        val destPath = dest.canonicalPath
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = File(dest, entry.name)
                // Protecao contra zip-slip (entrada apontando para fora do destino).
                if (!out.canonicalPath.startsWith(destPath + File.separator)) {
                    throw IOException("entrada invalida no zip: ${entry.name}")
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zis.copyTo(it) }
                }
                entry = zis.nextEntry
            }
        }
    }

    private companion object {
        const val TAG = "WakeWord"
        const val SAMPLE_RATE = 16000f
        const val DEFAULT_PHRASE = "ei assistente"
        const val MODEL_NAME = "vosk-model-small-pt-0.3"
        const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip"
    }
}
