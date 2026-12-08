package com.avtojournal.backup

import android.content.Context
import androidx.room.withTransaction
import com.avtojournal.BuildConfig
import com.avtojournal.data.AppDatabase
import com.avtojournal.data.Attachment
import com.avtojournal.data.AttachmentStorage
import com.avtojournal.data.CodeNote
import com.avtojournal.data.Complaint
import com.avtojournal.data.Place
import com.avtojournal.data.RecordCode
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
 *   files/<имя>      — прикреплённые файлы (логи, PDF…)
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
    // ---- v3 ----
    val places: List<Place> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val recordCodes: List<RecordCode> = emptyList(),
    val codeNotes: List<CodeNote> = emptyList(),
    // ---- v4 ----
    val complaints: List<Complaint> = emptyList(),
)

const val FORMAT_ID = "avtojournal-backup"
const val FORMAT_VERSION = 4

enum class ImportMode {
    /** Добавить новые и обновить изменённые (по дате изменения). Ничего не удаляет. */
    MERGE,
    /** Полностью заменить данные на устройстве данными из файла. */
    REPLACE,
}

data class BackupSummary(val vehicles: Int, val records: Int, val photos: Int, val recentRecords: Int, val recentCost: Double)

data class ImportResult(
    val vehicles: Int,
    val records: Int,
    val photos: Int,
    val reminders: Int,
    val other: Int = 0,
) {
    override fun toString() =
        "Авто: $vehicles, записей: $records, фото: $photos" + (if (reminders > 0) ", напоминаний: $reminders" else "") +
            if (other > 0) ", прочее: $other" else ""
}

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val photos: PhotoStorage,
    private val files: AttachmentStorage,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun export(out: OutputStream): ImportResult = withContext(Dispatchers.IO) { write(allData(), out) }

    /** Копия без фото и файлов — лёгкая, для Telegram при медленном интернете. */
    suspend fun exportLight(out: OutputStream): ImportResult = withContext(Dispatchers.IO) { write(allData(), out, withFiles = false) }

    /** Короткая сводка для подписи к копии. */
    suspend fun summary(sinceMs: Long): BackupSummary = withContext(Dispatchers.IO) {
        val d = allData()
        val recent = d.records.filter { it.date >= sinceMs }
        BackupSummary(d.vehicles.size, d.records.size, d.photos.size + d.documentPhotos.size, recent.size, recent.sumOf { it.cost })
    }

    /**
     * «Передать историю»: только одна машина — для нового владельца.
     * Он откроет файл через «Настройки → Загрузить из файла → Объединить», и машина появится у него со всей историей.
     */
    suspend fun exportVehicle(vehicleId: String, withDocuments: Boolean, out: OutputStream): ImportResult = withContext(Dispatchers.IO) {
        val all = allData()
        val records = all.records.filter { it.vehicleId == vehicleId }
        val recordIds = records.map { it.id }.toSet()
        val docs = if (withDocuments) all.documents.filter { it.vehicleId == vehicleId } else emptyList()
        val docIds = docs.map { it.id }.toSet()
        val codes = all.recordCodes.filter { it.recordId in recordIds }
        val usedCodes = codes.map { it.code }.toSet()
        val placeNames = records.map { it.place.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val data = all.copy(
            vehicles = all.vehicles.filter { it.id == vehicleId },
            records = records,
            photos = all.photos.filter { it.recordId in recordIds },
            reminders = emptyList(),
            parts = all.parts.filter { it.recordId in recordIds },
            maintenance = all.maintenance.filter { it.vehicleId == vehicleId },
            documents = docs,
            documentPhotos = all.documentPhotos.filter { it.documentId in docIds },
            tires = all.tires.filter { it.vehicleId == vehicleId },
            odometerReadings = all.odometerReadings.filter { it.vehicleId == vehicleId },
            places = all.places.filter { it.name.trim().lowercase() in placeNames },
            attachments = all.attachments.filter { it.ownerId in recordIds || it.ownerId in docIds },
            recordCodes = codes,
            codeNotes = all.codeNotes.filter { it.vehicleId == vehicleId || (it.vehicleId.isEmpty() && it.code in usedCodes) },
            complaints = all.complaints.filter { it.vehicleId == vehicleId },
        )
        write(data, out)
    }

    private suspend fun allData(): BackupData {
        return BackupData(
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
            places = db.placeDao().getAll(),
            attachments = db.attachmentDao().getAll(),
            recordCodes = db.codeDao().getAll(),
            codeNotes = db.codeDao().getAllNotes(),
            complaints = db.complaintDao().getAll(),
        )
    }

    private fun write(data: BackupData, out: OutputStream, withFiles: Boolean = true): ImportResult {
        val fileNames = if (!withFiles) emptySet() else (data.photos.map { it.fileName } + data.documentPhotos.map { it.fileName } +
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
            for (a in if (withFiles) data.attachments else emptyList()) {
                val f = files.file(a.fileName)
                if (!f.exists()) continue
                zip.putNextEntry(ZipEntry(FILES_DIR + f.name))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return ImportResult(
            data.vehicles.size, data.records.size, photoCount, data.reminders.size,
            data.parts.size + data.maintenance.size + data.documents.size + data.tires.size + data.attachments.size,
        )
    }

    suspend fun exportToFile(file: File): ImportResult = file.outputStream().use { export(it) }

    suspend fun import(input: InputStream, mode: ImportMode): ImportResult = withContext(Dispatchers.IO) {
        val tmpDir = File(context.cacheDir, "import_${now()}").apply { mkdirs() }
        val tmpFiles = File(tmpDir, "files").apply { mkdirs() }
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
                        entry.name.startsWith(FILES_DIR) -> {
                            val safeName = File(entry.name).name
                            if (safeName.isNotBlank()) {
                                File(tmpFiles, safeName).outputStream().use { zip.copyTo(it) }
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
            applyBackup(backup, tmpDir, tmpFiles, mode)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    private suspend fun applyBackup(b: BackupData, tmpDir: File, tmpFiles: File, mode: ImportMode): ImportResult {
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
                db.attachmentDao().deleteEverything()
                db.codeDao().deleteEverything()
                db.codeDao().deleteAllNotes()
                db.placeDao().deleteAll()
                db.complaintDao().deleteAll()
                photoDao.deleteEverything()
                reminderDao.deleteAll()
                recordDao.deleteAll()
                vehicleDao.deleteAll()
            }
            photos.deleteAllFiles()
            files.deleteAllFiles()
        }

        fun copyFile(name: String): Boolean {
            val src = File(tmpFiles, File(name).name)
            if (!src.exists()) return false
            val dst = files.file(name)
            if (!dst.exists()) src.copyTo(dst, overwrite = true)
            return true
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

            // Напоминания из старых копий (версии 1–2) становятся разовыми пунктами регламента
            val converted = b.reminders.filter { it.vehicleId in allVehicleIds }.map { r ->
                MaintenanceItem(
                    id = r.id, vehicleId = r.vehicleId, title = r.title, notes = r.notes,
                    oneTime = true, dueDate = r.dueDate, dueOdometer = r.dueOdometer, done = r.done,
                    notifyDays = 3, createdAt = r.createdAt, updatedAt = r.updatedAt,
                )
            }
            rem = converted.size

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
                (b.maintenance + converted).filter { it.vehicleId in allVehicleIds },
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

            // ---- v3 ----
            val placeDao = db.placeDao()
            val existingPlaces = placeDao.getAll()
            val placesToSave = b.places.filter { inc ->
                val sameId = existingPlaces.firstOrNull { it.id == inc.id }
                when {
                    sameId != null -> inc.updatedAt > sameId.updatedAt
                    // то же место, созданное на другом устройстве, — не дублируем
                    else -> existingPlaces.none { it.name.equals(inc.name, ignoreCase = true) }
                }
            }
            placeDao.upsertAll(placesToSave)

            val aDao = db.attachmentDao()
            val existingAtt = aDao.getAll().associateBy { it.id }
            val allOwnerIds = allRecordIds + allDocIds
            val attToSave = newer(
                b.attachments.filter { it.ownerId in allOwnerIds && copyFile(it.fileName) },
                existingAtt, { it.id }, { it.updatedAt },
            )
            aDao.upsertAll(attToSave)

            val cDao = db.codeDao()
            val existingCodes = cDao.getAll().associateBy { it.id }
            val codesToSave = newer(
                b.recordCodes.filter { it.recordId in allRecordIds },
                existingCodes, { it.id }, { it.updatedAt },
            )
            cDao.upsertAll(codesToSave)

            // справочник кодов сопоставляем по паре «код + машина»
            val existingNotes = cDao.getAllNotes().associateBy { it.code to it.vehicleId }
            val notesToSave = b.codeNotes.filter { it.vehicleId.isEmpty() || it.vehicleId in allVehicleIds }.mapNotNull { inc ->
                val ex = existingNotes[inc.code to inc.vehicleId]
                when {
                    ex == null -> inc
                    inc.updatedAt > ex.updatedAt -> inc.copy(id = ex.id)
                    else -> null
                }
            }
            cDao.upsertNotes(notesToSave)

            val compDao = db.complaintDao()
            val existingComp = compDao.getAll().associateBy { it.id }
            val compToSave = newer(b.complaints.filter { it.vehicleId in allVehicleIds }, existingComp, { it.id }, { it.updatedAt })
            compDao.upsertAll(compToSave)

            other = partsToSave.size + mToSave.size + docsToSave.size + dpToSave.size + tiresToSave.size + readingsToSave.size +
                placesToSave.size + attToSave.size + codesToSave.size + notesToSave.size + compToSave.size
        }
        return ImportResult(v, r, p, rem, other)
    }

    companion object {
        const val DATA_ENTRY = "data.json"
        const val PHOTOS_DIR = "photos/"
        const val FILES_DIR = "files/"
    }
}
