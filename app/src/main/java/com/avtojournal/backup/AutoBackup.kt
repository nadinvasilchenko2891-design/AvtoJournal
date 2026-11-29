package com.avtojournal.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.avtojournal.data.AppSettings
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.now
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Автоматическая резервная копия в папку, которую пользователь один раз выбрал
 * (например, «Загрузки» или папка, синхронизируемая с облаком).
 * Хранятся последние N копий, старые удаляются.
 */
class AutoBackup(
    private val context: Context,
    private val backup: BackupManager,
    private val settings: AppSettings,
) {
    suspend fun runIfDue(): Boolean {
        settings.autoBackupUri.value ?: return false
        val days = settings.autoBackupDays.value.coerceAtLeast(1)
        if (now() - settings.lastAutoBackup.value < days * DAY_MS - DAY_MS / 4) return false
        runNow()
        return true
    }

    /** @return имя созданного файла */
    suspend fun runNow(): String = withContext(Dispatchers.IO) {
        val tree = Uri.parse(settings.autoBackupUri.value ?: throw BackupException("Папка для автокопий не выбрана"))
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(tree)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeDocId)
        val name = PREFIX + SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date()) + ".zip"
        val created: Uri? = try {
            DocumentsContract.createDocument(resolver, parent, "application/zip", name)
        } catch (e: Exception) {
            throw BackupException("Нет доступа к папке. Выберите папку заново в Настройках.", e)
        }
        val file = created ?: throw BackupException("Не удалось создать файл в папке")
        resolver.openOutputStream(file)?.use { backup.export(it) }
            ?: throw BackupException("Не удалось записать файл")
        settings.setLastAutoBackup(now())
        cleanup(tree, treeDocId)
        name
    }

    private fun cleanup(tree: Uri, treeDocId: String) {
        runCatching {
            val resolver = context.contentResolver
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeDocId)
            val found = ArrayList<Pair<String, String>>() // id, name
            resolver.query(
                children,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val nm = c.getString(1) ?: continue
                    if (nm.startsWith(PREFIX)) found += id to nm
                }
            }
            val keep = settings.autoBackupKeep.value.coerceAtLeast(1)
            found.sortedByDescending { it.second }.drop(keep).forEach { (id, _) ->
                DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id))
            }
        }
    }

    companion object {
        const val PREFIX = "avtojournal_auto_"
    }
}
