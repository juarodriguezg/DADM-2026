package com.example.chatlocal.reto12.llm

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.LlmCapability
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/** Un trozo de la respuesta en streaming: texto visible y, si lo hay, razonamiento. */
data class Chunk(val text: String, val thought: String)

/**
 * Envoltorio del motor LiteRT-LM. El modelo corre dentro del teléfono (CPU o GPU);
 * nada sale a internet.
 *
 * Todas las llamadas al motor pasan por un único hilo para no usarlo desde dos
 * hilos a la vez.
 */
class LocalLlm {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "llm") }
    private val llmThread = executor.asCoroutineDispatcher()

    private var engine: Engine? = null
    private var conversation: Conversation? = null

    /**
     * Si el modelo cargado tiene modo razonamiento. Qwen3 sí; el Qwen3.5 2B
     * convertido para LiteRT-LM lo trae desactivado en su plantilla de chat.
     */
    @Volatile
    var supportsThinking = true
        private set

    /** Carga el modelo en memoria. Tarda varios segundos. */
    suspend fun load(model: File, useGpu: Boolean, cacheDir: File) = withContext(llmThread) {
        release()
        // Lee los metadatos del archivo; si es un formato viejo sin ellos, se asume que sí razona
        supportsThinking = runCatching {
            ModelInfo.from(model.absolutePath).use { (it as? LlmCapability)?.supportsThinking() }
        }.getOrNull() ?: true
        val e = Engine(
            EngineConfig(
                modelPath = model.absolutePath,
                backend = if (useGpu) Backend.GPU() else Backend.CPU(),
                // Guarda datos preparados del modelo para que la siguiente carga sea más rápida
                cacheDir = cacheDir.path,
            )
        )
        try {
            e.initialize()
        } catch (t: Throwable) {
            e.close()
            throw t
        }
        engine = e
    }

    /** Empieza una conversación nueva (olvida el historial). */
    suspend fun newConversation(thinking: Boolean) = withContext(llmThread) {
        conversation?.close()
        conversation = null
        val e = checkNotNull(engine) { "El modelo no está cargado" }
        // Valores que recomienda Qwen para cada modo
        val config = if (supportsThinking) {
            ConversationConfig(
                systemInstruction = Contents.of(SYSTEM_PROMPT),
                samplerConfig = if (thinking) {
                    SamplerConfig(topK = 20, topP = 0.95, temperature = 0.6)
                } else {
                    SamplerConfig(topK = 20, topP = 0.8, temperature = 0.7)
                },
                thinkingConfig = ThinkingConfig(enableThinking = thinking),
            )
        } else {
            ConversationConfig(
                systemInstruction = Contents.of(SYSTEM_PROMPT),
                samplerConfig = SamplerConfig(topK = 20, topP = 0.8, temperature = 0.7),
            )
        }
        conversation = e.createConversation(config)
    }

    /** Envía un mensaje y devuelve la respuesta trozo a trozo. */
    fun send(text: String): Flow<Chunk> {
        val c = checkNotNull(conversation) { "No hay conversación activa" }
        return c.sendMessageAsync(text)
            .map { it.toChunk() }
            .flowOn(llmThread)
    }

    /** Detiene la respuesta que se está generando. */
    suspend fun stop() = withContext(Dispatchers.IO) {
        conversation?.cancelProcess()
    }

    /** Libera el modelo de la memoria y el hilo del motor. */
    fun shutdown() {
        executor.execute { release() }
        executor.shutdown()
    }

    private fun release() {
        conversation?.close()
        conversation = null
        engine?.close()
        engine = null
    }

    private fun Message.toChunk() = Chunk(
        text = contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text },
        thought = channels.values.joinToString(""),
    )

    private companion object {
        const val SYSTEM_PROMPT =
            "Eres un asistente útil y amable que corre dentro de un teléfono Android. " +
                "Responde siempre en español, de forma clara y breve. " +
                "Si no sabes algo, dilo en lugar de inventarlo."
    }
}
