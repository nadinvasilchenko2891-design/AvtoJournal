package com.avtojournal.backup

import android.content.Context
import androidx.room.withTransaction
import com.avtojournal.BuildConfig
import com.avtojournal.data.AppDatabase
import com.avtojournal.data.CarDocument
import com.avtojournal.data.CarRecord
import com.avtojournal.data.DocumentPhoto
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.OdometerReading
import com.avtojournal.data.Part
import com.avtojournal.data.Photo
import com.avtojournal.data.PhotoStorage
import com.avtojournal.data.Reminder
import com.avtojournal.data.TireSet
import com.avtojournal.data.Vehicle
import com.avtojournal.data.now
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Формат файла резервной копии (.zip):
 *   data.json        — все данные (BackupData)
 *   photos/<имя>.jpg — фотографии
 *
 * Этот же архив используется и для облака — любой провайдер просто хранит один файл.
 */
@Serializable
data class BackupData(
    val format: String = FORMAT_ID,
    val formatVersion: Int = FORMAT_VERSION,
    val appVersion: String = "",
    val exportedAt: Long = 0,
    val vehicles: List<Vehicle> = emptyList(),
    val records: List<CarRecord> = emptyList(),
    val photos: List<Photo> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    // ---- v2 ----
    val parts: List<Part> = emptyList(),
    val maintenance: List<MaintenanceItem> = emptyList(),
    val documents: List<CarDocument> = emptyList(),
    val documentPhotos: List<DocumentPhoto> = emptyList(),
    val tires: List<TireSet> = emptyList(),
    val odometerReadings: List<OdometerReading> = emptyList(),
)

const val FORMAT_ID = "avtojournal-backup"
const val FORMAT_VERSION = 2

enum class ImportMode {
    /** Добавить новые и обновить изменённые (по дате изменения). Ничего не удаляет. */
    MERGE,
    /** Полностью заменить данные на устройстве данными из файла. */
    REPLACE,
}

data class ImportResult(
    val vehicles: Int,
    val records: Int,
    val photos: Int,
    val reminders: Int,
    val other: Int = 0,
) {
    override fun toString() =
        "Авто: $vehicles, записей: $records, фото: $photos, напоминаний: $reminders" +
            if (other > 0) ", прочее: $other" else ""
}

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val photos: PhotoStorage,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun export(out: OutputStream): ImportResult = withContext(Dispatchers.IO) {
        val data = BackupData(
            appVersion = BuildConfig.VERSION_NAME,
            exportedAt = now(),
            vehicles = db.vehicleDao().getAll(),
            records = db.recordDao().getAll(),
            photos = db.photoDao().getAll(),
            reminders = db.reminderDao().getAll(),
            parts = db.partDao().getAll(),
            maintenance = db.maintenanceDao().getAll(),
            documents = db.documentDao().getAll(),
            documentPhotos = db.documentPhotoDao().getAll(),
            tires = db.tireDao().getAll(),
            odometerReadings = db.odometerDao().getAll(),
        )
        val fileNames = (data.photos.map { it.fileName } + data.documentPhotos.map { it.fileName } +
            data.vehicles.mapNotNull { it.photoFile }).toSet()
        var photoCount = 0
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(DATA_ENTRY))
            zip.write(json.encodeToString(BackupData.serializer(), data).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (name in fileNames) {
                val f = photos.file(name)
                if (!f.exists()) continue
                zip.putNextEntry(ZipEntry(PHOTOS_DIR + f.name))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                photoCount++
            }
        }
        ImportResult(
            data.vehicles.size, data.records.size, photoCount, data.reminders.size,
            data.parts.size + data.maintenance.size + data.documents.size + data.tires.size,
        )
    }

    suspend fun exportToFile(file: File): ImportResult = file.outputStream().use { export(it) }

    suspend fun import(input: InputStream, mode: ImportMode): ImportResult = withContext(Dispatchers.IO) {
        val tmpDir = File(context.cacheDir, "import_${now()}").apply { mkdirs() }
        try {
            var data: BackupData? = null
            ZipInputStream(input.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    when {
                        entry.isDirectory -> Unit
                        entry.name == DATA_ENTRY -> {
                            val text = zip.readBytes().toString(Charsets.UTF_8)
                            data = runCatching { json.decodeFromString(BackupData.serializer(), text) }
                                .getOrElse { throw BackupException("Файл повреждён или имеет неверный формат", it) }
                        }
                        entry.name.startsWith(PHOTOS_DIR) -> {
                            // File(...).name защищает от путей вида ../../
                            val safeName = File(entry.name).name
                            if (safeName.isNotBlank()) {
                                File(tmpDir, safeName).outputStream().use { zip.copyTo(it) }
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            val backup = data ?: throw BackupException("Это не файл резервной копии АвтоЖурнала")
            if (backup.format != FORMAT_ID) throw BackupException("Неизвестный формат файла")
            if (backup.formatVersion > FORMAT_VERSION) {
                throw BackupException("Файл создан более новой версией приложения. Обновите приложение.")
            }
            applyBackup(backup, tmpDir, mode)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    private suspend fun applyBackup(b: BackupData, tmpDir: File, mode: ImportMode): ImportResult {
        val vehicleDao = db.vehicleDao()
        val recordDao = db.recordDao()
        val photoDao = db.photoDao()
        val reminderDao = db.reminderDao()

        if (mode == ImportMode.REPLACE) {
            db.withTransaction {
                db.documentPhotoDao().deleteEverything()
                db.documentDao().deleteAll()
                db.partDao().deleteEverything()
                db.maintenanceDao().deleteAll()
                db.tireDao().deleteAll()
                db.odometerDao().deleteAll()
                photoDao.deleteEverything()
                reminderDao.deleteAll()
                recordDao.deleteAll()
                vehicleDao.deleteAll()
            }
            photos.deleteAllFiles()
        }

        fun copyPhoto(name: String): Boolean {
            val src = File(tmpDir, File(name).name)
            if (!src.exists()) return false
            val dst = photos.file(name)
            if (!dst.exists()) src.copyTo(dst, overwrite = true)
            return true
        }

        var v = 0; var r = 0; var p = 0; var rem = 0; var other = 0
        db.withTransaction {
            val existingVehicles = vehicleDao.getAll().associateBy { it.id }
            val vehiclesToSave = b.vehicles.filter { inc ->
                val ex = existingVehicles[inc.id]
                ex == null || inc.updatedAt > ex.updatedAt
            }.map { inc ->
                if (inc.photoFile != null && !copyPhoto(inc.photoFile)) inc.copy(photoFile = null) else inc
            }
            vehiclesToSave.forEach { inc ->
                val old = existingVehicles[inc.id]?.photoFile
                if (old != null && old != inc.photoFile) photos.delete(old)
            }
            vehicleDao.upsertAll(vehiclesToSave)
            v = vehiclesToSave.size

            val allVehicleIds = existingVehicles.keys + b.vehicles.map { it.id }
            val existingRecords = recordDao.getAll().associateBy { it.id }
            val recordsToSave = b.records.filter { inc ->
                inc.vehicleId in allVehicleIds &&
                    (existingRecords[inc.id]?.let { inc.updatedAt > it.updatedAt } ?: true)
            }
            recordDao.upsertAll(recordsToSave)
            r = recordsToSave.size

            val allRecordIds = existingRecords.keys + recordsToSave.map { it.id }
            val existingPhotoIds = photoDao.getAllIds().toSet()
            val photosToSave = b.photos.filter { ph ->
                ph.id !in existingPhotoIds && ph.recordId in allRecordIds && copyPhoto(ph.fileName)
            }
            photoDao.upsertAll(photosToSave)
            p = photosToSave.size

            val existingReminders = reminderDao.getAll().associateBy { it.id }
            val remindersToSave = b.reminders.filter { inc ->
                inc.vehicleId in allVehicleIds &&
                    (existingReminders[inc.id]?.let { inc.updatedAt > it.updatedAt } ?: true)
            }
            reminderDao.upsertAll(remindersToSave)
            rem = remindersToSave.size

            // ---- v2 ----
            fun <T> newer(incoming: List<T>, existing: Map<String, T>, id: (T) -> String, upd: (T) -> Long) =
                incoming.filter { inc -> existing[id(inc)]?.let { upd(inc) > upd(it) } ?: true }

            val partDao = db.partDao()
            val partsToSave = newer(
                b.parts.filter { it.recordId in allRecordIds },
                partDao.getAll().associateBy { it.id }, { it.id }, { it.updatedAt },
            )
            partDao.upsertAll(partsToSave)

            val mDao = db.maintenanceDao()
            val mToSave = newer(
                b.maintenance.filter { it.vehicleId in allVehicleIds },
                mDao.getAll().associateBy { it.id }, { it.id }, { it.updatedAt },
            )
            mDao.upsertAll(mToSave)

            val dDao = db.documentDao()
            val existingDocs = dDao.getAll().associateBy { it.id }
            val docsToSave = newer(
                b.documents.filter { it.vehicleId in allVehicleIds },
                existingDocs, { it.id }, { it.updatedAt },
            )
            dDao.upsertAll(docsToSave)

            val allDocIds = existingDocs.keys + docsToSave.map { it.id }
            val dpDao = db.documentPhotoDao()
            val existingDp = dpDao.getAllIds().toSet()
            val dpToSave = b.documentPhotos.filter { ph ->
                ph.id !in existingDp && ph.documentId in allDocIds && copyPhoto(ph.fileName)
            }
            dpDao.upsertAll(dpToSave)

            val tDao = db.tireDao()
            val tiresToSave = newer(
                b.tires.filter { it.vehicleId in allVehicleIds },
                tDao.getAll().associateBy { it.id }, { it.id }, { it.updatedAt },
            )
            tDao.upsertAll(tiresToSave)

            val oDao = db.odometerDao()
            val existingReadings = oDao.getAll().map { it.id }.toSet()
            val readingsToSave = b.odometerReadings.filter { it.vehicleId in allVehicleIds && it.id !in existingReadings }
            oDao.upsertAll(readingsToSave)

            other = partsToSave.size + mToSave.size + docsToSave.size + dpToSave.size + tiresToSave.size + readingsToSave.size
        }
        return ImportResult(v, r, p, rem, other)
    }

    companion object {
        const val DATA_ENTRY = "data.json"
        const val PHOTOS_DIR = "photos/"
    }
}
