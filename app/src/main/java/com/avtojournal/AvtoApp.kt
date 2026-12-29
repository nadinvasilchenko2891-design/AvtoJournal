package com.avtojournal

import android.app.Application
import android.content.Context
import com.avtojournal.backup.AutoBackup
import com.avtojournal.backup.BackupManager
import com.avtojournal.data.AppDatabase
import com.avtojournal.data.AppSettings
import com.avtojournal.data.AttachmentStorage
import com.avtojournal.data.CarRepository
import com.avtojournal.data.PhotoStorage
import com.avtojournal.notify.DailyWorker
import com.avtojournal.notify.Notifier
import com.avtojournal.sync.CloudSyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Простейший «DI-контейнер»: всё создаётся один раз на всё приложение. */
class AppContainer(context: Context) {
    val db = AppDatabase.create(context)
    val photos = PhotoStorage(context)
    val settings = AppSettings(context)
    val lock = AppLock({ settings.pinEnabled.value }, android.os.SystemClock::elapsedRealtime)
    val files = AttachmentStorage(context)
    /** Незаконченные записи (V41). */
    val drafts = com.avtojournal.data.DraftStore(java.io.File(context.filesDir, "drafts"))
    val repository = CarRepository(db, photos, files, drafts)
    val backup = BackupManager(context, db, photos, files) { settings.backupPassword() }
    /** Карты городов в телефоне; загрузка идёт, даже если ушли с экрана карты. */
    val offlineMaps = com.avtojournal.data.OfflineMaps(context, CoroutineScope(SupervisorJob() + Dispatchers.IO))
    val autoBackup = AutoBackup(context, backup, settings)
    val cloud = CloudSyncManager(context, backup, settings)
    val telegram = com.avtojournal.backup.TelegramBackup(context, backup, settings)
    /** Файл копии, открытый из Telegram/файлов: настройки покажут «Объединить или заменить». */
    val pendingImport = kotlinx.coroutines.flow.MutableStateFlow<android.net.Uri?>(null)
}

class AvtoApp : Application() {
    lateinit var container: AppContainer
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        container = AppContainer(this)
        Notifier.createChannels(this)
        runCatching { DailyWorker.schedule(this, container.settings.notificationHour.value) }
        appScope.launch {
            runCatching { container.repository.cleanupOrphanPhotos(olderThanMs = 60 * 60 * 1000L) }
            runCatching { container.repository.collectPlacesFromHistory() }
            runCatching { removeOldDemoCar() }
            runCatching { container.repository.mergeOilItems() }
        }
    }

    /**
     * До 4.34.0 в приложении была машина-пример «Пример · Октавия» (фиксированный id). Её больше нет —
     * у тех, кто её открывал, тихо удаляем её со всеми записями один раз. Свои машины не трогаем.
     */
    private suspend fun removeOldDemoCar() {
        val s = container.settings
        if (s.oldDemoRemoved) return
        val id = "ed33ce6a-de24-4c28-b41a-7994ccfdb4f5"
        if (container.repository.getVehicle(id) != null) container.repository.deleteVehicle(id)
        s.setOldDemoRemoved()
    }
}
