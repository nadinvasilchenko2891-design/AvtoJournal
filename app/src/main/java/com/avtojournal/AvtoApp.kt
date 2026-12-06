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
    val files = AttachmentStorage(context)
    val repository = CarRepository(db, photos, files)
    val backup = BackupManager(context, db, photos, files)
    val autoBackup = AutoBackup(context, backup, settings)
    val cloud = CloudSyncManager(context, backup, settings)
}

class AvtoApp : Application() {
    lateinit var container: AppContainer
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.createChannels(this)
        runCatching { DailyWorker.schedule(this, container.settings.notificationHour.value) }
        appScope.launch {
            runCatching { container.repository.cleanupOrphanPhotos() }
            runCatching { container.repository.collectPlacesFromHistory() }
        }
    }
}
