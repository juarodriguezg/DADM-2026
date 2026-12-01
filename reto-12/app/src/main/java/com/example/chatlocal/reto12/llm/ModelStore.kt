package com.example.chatlocal.reto12.llm

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Progreso de una descarga o copia del modelo. [total] es -1 si aún no se conoce. */
data class Transfer(val done: Long, val total: Long)

/**
 * Dónde vive el modelo en el teléfono y cómo llega hasta ahí: descargándolo,
 * eligiéndolo con el selector de archivos o copiándolo por adb.
 *
 * Se guarda en la carpeta privada de la app en el almacenamiento externo
 * (/sdcard/Android/data/<paquete>/files), que la app lee sin pedir permisos y
 * a la que también se puede copiar con `adb push`.
 */
class ModelStore(private val context: Context) {

    val dir: File get() = context.getExternalFilesDir(null) ?: context.filesDir

    private val prefs = context.getSharedPreferences("model_store", Context.MODE_PRIVATE)
    private val downloads = context.getSystemService(DownloadManager::class.java)

    /** El modelo por defecto si está; si no, cualquier otro .litertlm copiado a la carpeta. */
    fun find(): File? {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(MODEL_EXT) && f.length() > 0 }
            ?: return null
        return files.firstOrNull { it.name == DEFAULT_FILE } ?: files.maxByOrNull { it.lastModified() }
    }

    /** true si hay una descarga del DownloadManager en curso (p. ej. tras cerrar la app). */
    fun hasPendingDownload(): Boolean = prefs.getLong(KEY_DOWNLOAD_ID, -1L) != -1L

    /**
     * Descarga el modelo por defecto con el DownloadManager del sistema, que sigue
     * aunque se cierre la app. Emite el progreso hasta que el archivo queda listo.
     */
    fun download(): Flow<Transfer> = flow {
        val part = File(dir, "$DEFAULT_FILE.part")
        var id = prefs.getLong(KEY_DOWNLOAD_ID, -1L)
        if (id == -1L || !exists(id)) {
            part.delete()
            val request = DownloadManager.Request(DEFAULT_URL.toUri())
                .setTitle("Modelo $DEFAULT_LABEL")
                .setDescription("Chat Local")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationUri(Uri.fromFile(part))
            id = downloads.enqueue(request)
            prefs.edit { putLong(KEY_DOWNLOAD_ID, id) }
        }

        while (true) {
            val (status, done, total, reason) = query(id)
                ?: run { forget(); throw IOException("La descarga se canceló") }
            when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    forget()
                    val dest = File(dir, DEFAULT_FILE)
                    if (!part.renameTo(dest)) throw IOException("No se pudo guardar el modelo")
                    emit(Transfer(dest.length(), dest.length()))
                    return@flow
                }
                DownloadManager.STATUS_FAILED -> {
                    downloads.remove(id)
                    forget()
                    throw IOException("La descarga falló (código $reason). Revisa la conexión.")
                }
                else -> emit(Transfer(done, total))
            }
            delay(400)
        }
    }.flowOn(Dispatchers.IO)

    /** Copia a la carpeta del modelo un .litertlm elegido con el selector de archivos. */
    suspend fun import(uri: Uri, onProgress: (Transfer) -> Unit): File = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name: String? = null
        var size = -1L
        resolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
            }
        }
        val fileName = name ?: DEFAULT_FILE
        if (!fileName.endsWith(MODEL_EXT)) throw IOException("Elige un archivo $MODEL_EXT")

        val part = File(dir, "$fileName.part")
        val input = resolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el archivo")
        input.use { inp ->
            part.outputStream().use { out ->
                val buffer = ByteArray(1 shl 20)
                var copied = 0L
                while (true) {
                    val n = inp.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    copied += n
                    onProgress(Transfer(copied, size))
                }
            }
        }
        val dest = File(dir, fileName)
        dest.delete()
        if (!part.renameTo(dest)) throw IOException("No se pudo guardar el modelo")
        dest
    }

    /** Borra los archivos de programas de GPU que el motor dejó en caché para [model]. */
    fun clearGpuCache(cacheDir: File, model: File) {
        cacheDir.listFiles { f -> f.name.startsWith(model.name) && f.name.contains("mldrift") }
            ?.forEach { it.delete() }
    }

    private data class Row(val status: Int, val done: Long, val total: Long, val reason: Int)

    private fun query(id: Long): Row? =
        downloads.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return null
            Row(
                status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
            )
        }

    private fun exists(id: Long) = query(id) != null

    private fun forget() = prefs.edit { remove(KEY_DOWNLOAD_ID) }

    companion object {
        const val MODEL_EXT = ".litertlm"
        // Qwen3.5 2B (int8): en un Galaxy S26 responde a ~23 tokens/s en CPU con ~3 GB de RAM
        const val DEFAULT_LABEL = "Qwen3.5 2B"
        const val DEFAULT_FILE = "Qwen3.5-2B_int8.litertlm"
        const val DEFAULT_SIZE_MB = 2120
        private const val DEFAULT_URL =
            "https://huggingface.co/litert-community/Qwen3.5-2B/resolve/main/Qwen3.5-2B_int8.litertlm"
        private const val KEY_DOWNLOAD_ID = "download_id"
    }
}
