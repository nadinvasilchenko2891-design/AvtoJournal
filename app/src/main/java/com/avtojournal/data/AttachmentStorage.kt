package com.avtojournal.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Файлы любых типов (логи сканера, PDF, TXT, CSV…) во внутренней папке приложения (files/attachments).
 * Файл копируется как есть, без изменений.
 */
class AttachmentStorage(private val context: Context, dirName: String = "attachments") {
    val dir: File = File(context.filesDir, dirName).apply { mkdirs() }

    fun file(name: String): File = File(dir, File(name).name)

    /** Копирует файл из Uri в хранилище. Возвращает готовое вложение (ещё не сохранённое в базе). */
    suspend fun importFromUri(uri: Uri, ownerId: String): Attachment? = withContext(Dispatchers.IO) {
        runCatching {
            val cr = context.contentResolver
            var name = "file"
            var size = -1L
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
            val mime = cr.getType(uri) ?: guessMime(name)
            val ext = name.substringAfterLast('.', "").filter { it.isLetterOrDigit() }.take(8)
            val id = newId()
            val stored = if (ext.isNotEmpty()) "$id.$ext" else id
            val dst = file(stored)
            cr.openInputStream(uri)?.use { input -> dst.outputStream().use { input.copyTo(it) } } ?: return@runCatching null
            Attachment(
                id = id, ownerId = ownerId, fileName = stored, originalName = name,
                mimeType = mime, size = if (size >= 0) size else dst.length(),
            )
        }.getOrNull()
    }

    fun delete(name: String?) {
        if (name.isNullOrBlank()) return
        file(name).delete()
    }

    fun allFileNames(): List<String> = dir.listFiles()?.map { it.name }.orEmpty()

    fun deleteAllFiles() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun uriFor(a: Attachment): Uri {
        // Отдаём копию с исходным именем, чтобы в другом приложении файл назывался понятно
        val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
        val safe = a.originalName.ifBlank { a.fileName }.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val copy = File(shareDir, safe)
        file(a.fileName).copyTo(copy, overwrite = true)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
    }

    fun openIntent(a: Attachment): Intent {
        val uri = uriFor(a)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, a.mimeType.ifBlank { "*/*" })
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun shareIntent(a: Attachment): Intent {
        val uri = uriFor(a)
        val send = Intent(Intent.ACTION_SEND).setType(a.mimeType.ifBlank { "*/*" })
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, a.originalName)
    }

    companion object {
        fun guessMime(name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase()
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
                "log", "txt" -> "text/plain"
                "csv" -> "text/csv"
                else -> "application/octet-stream"
            }
        }

        fun sizeText(bytes: Long): String = when {
            bytes >= 1024 * 1024 -> String.format(java.util.Locale("ru"), "%.1f МБ", bytes / 1024.0 / 1024.0)
            bytes >= 1024 -> "${bytes / 1024} КБ"
            else -> "$bytes Б"
        }
    }
}
