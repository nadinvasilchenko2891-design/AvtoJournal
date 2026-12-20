package com.avtojournal.sync

import android.content.Context
import com.avtojournal.backup.BackupManager
import com.avtojournal.backup.ImportMode
import com.avtojournal.backup.ImportResult
import com.avtojournal.data.AppSettings
import com.avtojournal.data.now
import java.io.File

/** Связывает выбранный в настройках провайдер с механизмом резервных копий. */
class CloudSyncManager(
    private val context: Context,
    private val backup: BackupManager,
    private val settings: AppSettings,
) {
    val providers: List<CloudProvider> get() = CloudProviders.all

    fun activeProvider(): CloudProvider? = CloudProviders.byId(settings.cloudProviderId.value)

    private fun requireProvider(): CloudProvider {
        val p = activeProvider() ?: throw CloudException("Облако не выбрано")
        if (!p.implemented) throw CloudException("«${p.title}» пока не подключён")
        return p
    }

    suspend fun upload(): ImportResult {
        val p = requireProvider()
        val tmp = File(context.cacheDir, "cloud_upload.zip")
        try {
            val result = backup.exportToFile(tmp)
            p.upload(tmp, settings.cloudConfig(p))
            settings.setLastSync(now())
            return result
        } finally {
            tmp.delete()
        }
    }

    /** @return null — если в облаке нет копии. */
    suspend fun download(mode: ImportMode, pass: String? = null): ImportResult? {
        val p = requireProvider()
        val tmp = File(context.cacheDir, "cloud_download.zip")
        try {
            if (!p.download(tmp, settings.cloudConfig(p))) return null
            val result = tmp.inputStream().use { backup.import(it, mode, pass) }
            settings.setLastSync(now())
            return result
        } finally {
            tmp.delete()
        }
    }
}
