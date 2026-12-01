package com.example.chatlocal.reto12.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.chatlocal.reto12.llm.LocalLlm
import com.example.chatlocal.reto12.llm.ModelStore
import com.example.chatlocal.reto12.llm.Transfer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.File

/** En qué punto está la app. */
sealed interface Phase {
    /** Falta el modelo: hay que descargarlo, elegirlo o copiarlo por adb. */
    data class NeedsModel(
        val transfer: Transfer? = null,
        val transferLabel: String = "",
        val error: String? = null,
    ) : Phase

    data class Loading(val modelName: String, val backend: String) : Phase
    data class Failed(val message: String) : Phase
    data object Ready : Phase
}

/** Métricas de una respuesta, medidas en el teléfono. */
data class Stats(val tokens: Int, val tokensPerSecond: Double, val firstTokenSeconds: Double)

data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String = "",
    val thought: String = "",
    val thinkingMode: Boolean = false,
    val streaming: Boolean = false,
    val stopped: Boolean = false,
    val error: String? = null,
    val stats: Stats? = null,
)

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ModelStore(app)
    private val llm = LocalLlm()
    private val prefs = app.getSharedPreferences("chat", Context.MODE_PRIVATE)
    private val cacheDir = app.cacheDir

    var phase by mutableStateOf<Phase>(Phase.NeedsModel())
        private set
    val messages = mutableStateListOf<ChatMessage>()

    var modelName by mutableStateOf("")
        private set
    var thinking by mutableStateOf(prefs.getBoolean(KEY_THINKING, false))
        private set
    /**
     * La app siempre arranca en CPU: en este teléfono (Exynos) la GPU no alcanza a
     * compilar Qwen3.5 2B. La GPU solo se prueba a mano desde el menú y no se recuerda.
     */
    var useGpu by mutableStateOf(false)
        private set
    var generating by mutableStateOf(false)
        private set

    /** Si el modelo cargado tiene modo razonamiento; si no, se oculta la opción. */
    var thinkingSupported by mutableStateOf(true)
        private set

    /** Razonamiento pedido y disponible en el modelo actual. */
    val thinkingActive: Boolean get() = thinking && thinkingSupported

    /** Avisos cortos para mostrar en un Snackbar. */
    private val _notices = Channel<String>(Channel.BUFFERED)
    val notices = _notices.receiveAsFlow()

    /** Ruta donde copiar el modelo con adb. */
    val modelDir: String get() = store.dir.absolutePath

    private var generation: Job? = null
    private var stopRequested = false
    private var nextId = 0L

    init {
        // Versiones anteriores guardaban la GPU como preferencia
        prefs.edit { remove(KEY_GPU) }
        start()
    }

    /** Busca el modelo y lo carga; si no está, retoma una descarga pendiente. */
    fun start() {
        val model = store.find()
        when {
            model != null -> load(model)
            store.hasPendingDownload() -> download()
            else -> phase = Phase.NeedsModel()
        }
    }

    fun download() {
        if ((phase as? Phase.NeedsModel)?.transfer != null) return
        phase = Phase.NeedsModel(transfer = Transfer(0, -1), transferLabel = "Descargando")
        viewModelScope.launch {
            store.download()
                .catch { phase = Phase.NeedsModel(error = it.message ?: "Error en la descarga") }
                .collect { t ->
                    phase = Phase.NeedsModel(transfer = t, transferLabel = "Descargando")
                    if (t.total > 0 && t.done == t.total) store.find()?.let(::load)
                }
        }
    }

    fun import(uri: Uri) {
        phase = Phase.NeedsModel(transfer = Transfer(0, -1), transferLabel = "Copiando")
        viewModelScope.launch {
            try {
                val file = store.import(uri) { t ->
                    phase = Phase.NeedsModel(transfer = t, transferLabel = "Copiando")
                }
                load(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                phase = Phase.NeedsModel(error = e.message ?: "No se pudo copiar el archivo")
            }
        }
    }

    private fun load(model: File, gpu: Boolean = useGpu) {
        modelName = model.name.removeSuffix(ModelStore.MODEL_EXT)
        phase = Phase.Loading(modelName, if (gpu) "GPU" else "CPU")
        viewModelScope.launch {
            val t0 = SystemClock.elapsedRealtime()
            try {
                llm.load(model, gpu, cacheDir)
                thinkingSupported = llm.supportsThinking
                llm.newConversation(thinking)
                messages.clear()
                phase = Phase.Ready
                val s = (SystemClock.elapsedRealtime() - t0) / 1000.0
                _notices.trySend("Modelo cargado en %.1f s (%s)".format(s, if (gpu) "GPU" else "CPU"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (gpu) {
                    // La GPU no está garantizada en todos los teléfonos: se vuelve a la CPU y
                    // se borra lo que dejó la compilación fallida (puede pesar cientos de MB)
                    useGpu = false
                    store.clearGpuCache(cacheDir, model)
                    _notices.trySend("La GPU no funcionó en este teléfono; se usa la CPU")
                    load(model, gpu = false)
                } else {
                    phase = Phase.Failed(e.message ?: e.javaClass.simpleName)
                }
            }
        }
    }

    fun send(input: String) {
        val text = input.trim()
        if (text.isEmpty() || phase != Phase.Ready || generating) return
        messages += ChatMessage(id = nextId++, fromUser = true, text = text)
        val replyId = nextId++
        messages += ChatMessage(id = replyId, fromUser = false, thinkingMode = thinkingActive, streaming = true)
        stopRequested = false
        generating = true

        generation = viewModelScope.launch {
            val answer = StringBuilder()
            val thought = StringBuilder()
            var chunks = 0
            val t0 = SystemClock.elapsedRealtime()
            var tFirst = 0L
            fun stats(): Stats? {
                if (chunks == 0) return null
                val now = SystemClock.elapsedRealtime()
                val decodeSeconds = (now - tFirst).coerceAtLeast(1) / 1000.0
                return Stats(chunks, (chunks - 1).coerceAtLeast(1) / decodeSeconds, (tFirst - t0) / 1000.0)
            }
            try {
                llm.send(text).collect { chunk ->
                    if (chunk.text.isEmpty() && chunk.thought.isEmpty()) return@collect
                    if (chunks == 0) tFirst = SystemClock.elapsedRealtime()
                    chunks++
                    answer.append(chunk.text)
                    thought.append(chunk.thought)
                    update(replyId) { it.copy(text = answer.toString(), thought = thought.toString()) }
                }
                update(replyId) { it.copy(streaming = false, stopped = stopRequested, stats = stats()) }
            } catch (e: CancellationException) {
                update(replyId) { it.copy(streaming = false, stopped = true, stats = stats()) }
                throw e
            } catch (e: Throwable) {
                update(replyId) {
                    if (stopRequested) it.copy(streaming = false, stopped = true, stats = stats())
                    else it.copy(streaming = false, error = e.message ?: "Error al generar", stats = stats())
                }
            } finally {
                generating = false
            }
        }
    }

    fun stop() {
        if (!generating) return
        stopRequested = true
        viewModelScope.launch { llm.stop() }
    }

    /** Borra el chat y el historial que el modelo tiene en memoria. */
    fun newChat() {
        if (phase != Phase.Ready) return
        viewModelScope.launch {
            stopAndWait()
            llm.newConversation(thinking)
            messages.clear()
        }
    }

    fun toggleThinking() {
        thinking = !thinking
        prefs.edit { putBoolean(KEY_THINKING, thinking) }
        newChat()
        _notices.trySend(if (thinking) "Razonamiento activado: chat nuevo" else "Razonamiento desactivado: chat nuevo")
    }

    fun toggleGpu() {
        val model = store.find() ?: return
        viewModelScope.launch {
            stopAndWait()
            useGpu = !useGpu
            load(model)
        }
    }

    private suspend fun stopAndWait() {
        if (generating) stop()
        generation?.join()
    }

    private inline fun update(id: Long, change: (ChatMessage) -> ChatMessage) {
        val i = messages.indexOfLast { it.id == id }
        if (i >= 0) messages[i] = change(messages[i])
    }

    override fun onCleared() {
        llm.shutdown()
    }

    private companion object {
        const val KEY_THINKING = "thinking"
        const val KEY_GPU = "gpu"
    }
}
