package com.avtojournal.backup

import android.content.Context
import androidx.room.withTransaction
import com.avtojournal.BuildConfig
import com.avtojournal.data.AppDatabase
import com.avtojournal.data.Attachment
import com.avtojournal.data.AttachmentStorage
import com.avtojournal.data.CodeNote
import com.avtojournal.data.Complaint
import com.avtojournal.data.MyPoint
import com.avtojournal.data.Place
import com.avtojournal.data.Places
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
import com.avtojournal.data.TombKind
import com.avtojournal.data.Tombstone
import com.avtojournal.data.Tombstones
import com.avtojournal.data.CarRepository
import com.avtojournal.data.DAY_MS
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
    /** Что удалили (старые версии приложения это поле просто пропускают). */
    val deleted: List<Tombstone> = emptyList(),
    // ---- v9 базы ----
    /** Мои точки на карте (только в копии, которую человек делает сам). */
    val points: List<MyPoint> = emptyList(),
    // ---- v10 базы: «Мой гараж» ----
    val stock: List<com.avtojournal.data.StockItem> = emptyList(),
    val stockOuts: List<com.avtojournal.data.StockOut> = emptyList(),
    val garage: List<com.avtojournal.data.GarageEntry> = emptyList(),
)

const val FORMAT_ID = "avtojournal-backup"
const val FORMAT_VERSION = 4

enum class ImportMode {
    /**
     * Добавить новые и обновить изменённые (по дате изменения). Удалённое здесь из копии не возвращается,
     * а удалённое на другом телефоне (есть в копии) удаляется и здесь — если здесь его не меняли позже.
     */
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
    val deleted: Int = 0,
) {
    override fun toString() =
        "Авто: $vehicles, записей: $records, фото: $photos" + (if (reminders > 0) ", напоминаний: $reminders" else "") +
            (if (other > 0) ", прочее: $other" else "") + if (deleted > 0) ", удалено: $deleted" else ""
}

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val photos: PhotoStorage,
    private val files: AttachmentStorage,
    /** Пароль на копии (null — без пароля). Им шифруются все копии: файл, папка, облако, Telegram. */
    private val password: () -> String? = { null },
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
        // личные точки (дом, гараж) новому владельцу не отдаём — и названия мест, которые вы им дали, тоже
        val records = all.records.filter { it.vehicleId == vehicleId }.map { it.copy(pointId = "", placeWhere = "") }
        val recordIds = records.map { it.id }.toSet()
        val docs = if (withDocuments) all.documents.filter { it.vehicleId == vehicleId } else emptyList()
        val docIds = docs.map { it.id }.toSet()
        val codes = all.recordCodes.filter { it.recordId in recordIds }
        val usedCodes = codes.map { it.code }.toSet()
        val placeIds = records.map { it.placeId }.filter { it.isNotEmpty() }.toSet()
        val placeNames = records.filter { it.placeId.isEmpty() }.map { it.place.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val data = all.copy(
            vehicles = all.vehicles.filter { it.id == vehicleId },
            records = records,
            photos = all.photos.filter { it.recordId in recordIds },
            reminders = emptyList(),
            parts = all.parts.filter { it.recordId in recordIds }.map { it.copy(stockId = "") },
            maintenance = all.maintenance.filter { it.vehicleId == vehicleId },
            documents = docs,
            documentPhotos = all.documentPhotos.filter { it.documentId in docIds },
            tires = all.tires.filter { it.vehicleId == vehicleId },
            odometerReadings = all.odometerReadings.filter { it.vehicleId == vehicleId },
            places = all.places.filter { it.id in placeIds || it.name.trim().lowercase() in placeNames }.map { it.copy(pointId = "", movesJson = "") },
            points = emptyList(),
            // гараж — не часть машины
            stock = emptyList(), stockOuts = emptyList(), garage = emptyList(),
            attachments = all.attachments.filter { it.ownerId in recordIds || it.ownerId in docIds },
            recordCodes = codes,
            codeNotes = all.codeNotes.filter { it.vehicleId == vehicleId || (it.vehicleId.isEmpty() && it.code in usedCodes) },
            complaints = all.complaints.filter { it.vehicleId == vehicleId },
            deleted = emptyList(),
        )
        // новому владельцу — без пароля: он его не знает
        write(data, out, withPassword = false)
    }

    private suspend fun allData(): BackupData {
        db.tombstoneDao().deleteOlderThan(now() - Tombstones.KEEP_DAYS * DAY_MS)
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
            deleted = db.tombstoneDao().getAll(),
            points = db.pointDao().getAll(),
            stock = db.garageDao().getItems(),
            stockOuts = db.garageDao().getOuts(),
            garage = db.garageDao().getEntries(),
        )
    }

    private fun write(data: BackupData, out: OutputStream, withFiles: Boolean = true, withPassword: Boolean = true): ImportResult {
        val fileNames = if (!withFiles) emptySet() else (data.photos.map { it.fileName } + data.documentPhotos.map { it.fileName } +
            data.vehicles.mapNotNull { it.photoFile } + data.stock.flatMap { it.allFiles() }).toSet()
        var photoCount = 0
        val pass = if (withPassword) password()?.takeIf { it.isNotEmpty() } else null
        val sink = if (pass != null) BackupCrypto.encrypt(out.buffered(), pass) else out
        ZipOutputStream(sink.buffered()).use { zip ->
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

    /**
     * [pass] — пароль, введённый для этой копии; если не задан, пробуем сохранённый пароль копий.
     * Копия с паролем без подходящего пароля → [BackupPasswordException].
     */
    suspend fun import(input: InputStream, mode: ImportMode, pass: String? = null): ImportResult = withContext(Dispatchers.IO) {
        val tmpDir = File(context.cacheDir, "import_${now()}").apply { mkdirs() }
        val tmpFiles = File(tmpDir, "files").apply { mkdirs() }
        try {
            var data: BackupData? = null
            val raw = java.io.BufferedInputStream(input)
            raw.mark(16)
            val head = ByteArray(BackupCrypto.MAGIC.size).also { h -> var o = 0; while (o < h.size) { val n = raw.read(h, o, h.size - o); if (n < 0) break; o += n } }
            raw.reset()
            val dec = if (BackupCrypto.isEncrypted(head)) {
                val p = (pass ?: password())?.takeIf { it.isNotEmpty() } ?: throw BackupPasswordException(wrong = false)
                try {
                    BackupCrypto.decrypt(raw, p)
                } catch (e: BackupPasswordException) {
                    // сохранённый пароль не подошёл (копию делали с другим) — спросим у человека
                    throw BackupPasswordException(wrong = pass != null)
                }
            } else null
            ZipInputStream((dec ?: raw).buffered()).use { zip ->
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
                // дочитываем до конца: там подпись, без неё не узнать, что файл цел
                if (dec != null) { val buf = ByteArray(8192); while (dec.read(buf) >= 0) Unit }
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
        val tombDao = db.tombstoneDao()

        if (mode == ImportMode.REPLACE) {
            db.withTransaction {
                tombDao.deleteAll()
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
                db.pointDao().deleteAll()
                db.garageDao().deleteAllItems()
                db.garageDao().deleteAllOuts()
                db.garageDao().deleteAllEntries()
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

        // удалённое (своё + из копии): такие записи из копии не берём, если их не меняли позже удаления
        val tombs = Tombstones.merge(if (mode == ImportMode.MERGE) tombDao.getAll() else emptyList(), b.deleted)
        fun live(id: String, upd: Long?) = Tombstones.alive(tombs, id, upd)

        var v = 0; var r = 0; var p = 0; var rem = 0; var other = 0
        db.withTransaction {
            val existingVehicles = vehicleDao.getAll().associateBy { it.id }
            val incomingVehicles = b.vehicles.filter { live(it.id, it.updatedAt) }
            val vehiclesToSave = incomingVehicles.filter { inc ->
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

            val allVehicleIds = existingVehicles.keys + incomingVehicles.map { it.id }
            // справочник: одно и то же место с двух телефонов не дублируем, а записи переводим на своё
            val placeDao = db.placeDao()
            val existingPlaces = placeDao.getAll()
            val (placesToSave, samePlace) = Places.merge(existingPlaces, b.places.filter { live(it.id, it.updatedAt) })
            placeDao.upsertAll(placesToSave)
            val pointDao = db.pointDao()
            val existingPoints = pointDao.getAll().associateBy { it.id }
            val pointsToSave = b.points.filter { live(it.id, it.updatedAt) && (existingPoints[it.id]?.let { ex -> it.updatedAt > ex.updatedAt } ?: true) }
            pointDao.upsertAll(pointsToSave)

            val existingRecords = recordDao.getAll().associateBy { it.id }
            val recordsToSave = b.records.filter { inc ->
                inc.vehicleId in allVehicleIds && live(inc.id, inc.updatedAt) &&
                    (existingRecords[inc.id]?.let { inc.updatedAt > it.updatedAt } ?: true)
            }.map { inc -> samePlace[inc.placeId]?.let { inc.copy(placeId = it) } ?: inc }
            recordDao.upsertAll(recordsToSave)
            r = recordsToSave.size

            val allRecordIds = existingRecords.keys + recordsToSave.map { it.id }
            val existingPhotos = photoDao.getAll().associateBy { it.id }
            val existingPhotoIds = existingPhotos.keys
            // на другом телефоне фото отнесли к другой детали
            val savedIds = recordsToSave.map { it.id }.toSet()
            photoDao.upsertAll(b.photos.mapNotNull { ph ->
                existingPhotos[ph.id]?.takeIf { it.partId != ph.partId && it.recordId in savedIds }?.copy(partId = ph.partId)
            })
            val photosToSave = b.photos.filter { ph ->
                ph.id !in existingPhotoIds && ph.recordId in allRecordIds && live(ph.id, null) && copyPhoto(ph.fileName)
            }
            photoDao.upsertAll(photosToSave)
            p = photosToSave.size

            // Напоминания из старых копий (версии 1–2) становятся разовыми пунктами регламента
            val converted = b.reminders.filter { it.vehicleId in allVehicleIds && live(it.id, it.updatedAt) }.map { r ->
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
                b.parts.filter { it.recordId in allRecordIds && live(it.id, it.updatedAt) },
                partDao.getAll().associateBy { it.id }, { it.id }, { it.updatedAt },
            )
            partDao.upsertAll(partsToSave)

            val gDao = db.garageDao()
            val myStock = gDao.getItems().associateBy { it.id }
            val stockToSave = newer(b.stock.filter { live(it.id, it.updatedAt) }, myStock, { it.id }, { it.updatedAt })
                // фото нет в копии (копия без фото), но есть здесь — оставляем
                .map {
                    fun have(f: String) = copyPhoto(f) || photos.file(f).exists()
                    it.withPhotos(it.photoFiles().filter(::have)).copy(receiptPhotos = it.receiptFiles().filter(::have).joinToString(","))
                }
            stockToSave.forEach { inc -> (myStock[inc.id]?.allFiles().orEmpty() - inc.allFiles().toSet()).forEach(photos::delete) }
            gDao.upsertItems(stockToSave)
            val stockIds = myStock.keys + stockToSave.map { it.id }
            val outsToSave = newer(b.stockOuts.filter { it.itemId in stockIds && live(it.id, it.updatedAt) }, gDao.getOuts().associateBy { it.id }, { it.id }, { it.updatedAt })
            gDao.upsertOuts(outsToSave)
            val garageToSave = newer(b.garage.filter { live(it.id, it.updatedAt) }, gDao.getEntries().associateBy { it.id }, { it.id }, { it.updatedAt })
            gDao.upsertEntries(garageToSave)

            val mDao = db.maintenanceDao()
            val mToSave = newer(
                (b.maintenance.filter { live(it.id, it.updatedAt) } + converted).filter { it.vehicleId in allVehicleIds },
                mDao.getAll().associateBy { it.id }, { it.id }, { it.updatedAt },
            )
            mDao.upsertAll(mToSave)

            val dDao = db.documentDao()
            val existingDocs = dDao.getAll().associateBy { it.id }
            val docsToSave = newer(
                b.documents.filter { it.vehicleId in allVehicleIds && live(it.id, it.updatedAt) },
                existingDocs, { it.id }, { it.updatedAt },
            )
            dDao.upsertAll(docsToSave)

            val allDocIds = existingDocs.keys + docsToSave.map { it.id }
            val dpDao = db.documentPhotoDao()
            val existingDp = dpDao.getAllIds().toSet()
            val dpToSave = b.documentPhotos.filter { ph ->
                ph.id !in existingDp && ph.documentId in allDocIds && live(ph.id, null) && copyPhoto(ph.fileName)
            }
            dpDao.upsertAll(dpToSave)

            val tDao = db.tireDao()
            val tiresToSave = newer(
                b.tires.filter { it.vehicleId in allVehicleIds && live(it.id, it.updatedAt) },
                tDao.getAll().associateBy { it.id }, { it.id }, { it.updatedAt },
            )
            tDao.upsertAll(tiresToSave)

            val oDao = db.odometerDao()
            val existingReadings = oDao.getAll().map { it.id }.toSet()
            val readingsToSave = b.odometerReadings.filter { it.vehicleId in allVehicleIds && it.id !in existingReadings && live(it.id, it.createdAt) }
            oDao.upsertAll(readingsToSave)

            // ---- v3 ----
            val aDao = db.attachmentDao()
            val existingAtt = aDao.getAll().associateBy { it.id }
            val allOwnerIds = allRecordIds + allDocIds
            val attToSave = newer(
                b.attachments.filter { it.ownerId in allOwnerIds && live(it.id, it.updatedAt) && copyFile(it.fileName) },
                existingAtt, { it.id }, { it.updatedAt },
            )
            aDao.upsertAll(attToSave)

            val cDao = db.codeDao()
            val existingCodes = cDao.getAll().associateBy { it.id }
            val codesToSave = newer(
                b.recordCodes.filter { it.recordId in allRecordIds && live(it.id, it.updatedAt) },
                existingCodes, { it.id }, { it.updatedAt },
            )
            cDao.upsertAll(codesToSave)

            // справочник кодов сопоставляем по паре «код + машина»
            val existingNotes = cDao.getAllNotes().associateBy { it.code to it.vehicleId }
            val notesToSave = b.codeNotes.filter { (it.vehicleId.isEmpty() || it.vehicleId in allVehicleIds) && live(it.id, it.updatedAt) }.mapNotNull { inc ->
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
            val compToSave = newer(b.complaints.filter { it.vehicleId in allVehicleIds && live(it.id, it.updatedAt) }, existingComp, { it.id }, { it.updatedAt })
            compDao.upsertAll(compToSave)

            other = partsToSave.size + mToSave.size + docsToSave.size + dpToSave.size + tiresToSave.size + readingsToSave.size +
                placesToSave.size + pointsToSave.size + stockToSave.size + outsToSave.size + garageToSave.size + attToSave.size + codesToSave.size + notesToSave.size + compToSave.size

            // запоминаем удалённое из копии (у себя — самое позднее)
            val local = tombDao.getAll().associateBy { it.id }
            tombDao.upsertAll(b.deleted.filter { t -> local[t.id]?.let { t.deletedAt > it.deletedAt } ?: true })
        }
        val deleted = if (mode == ImportMode.MERGE) applyDeletions(b.deleted) else 0
        // копия из старой версии: у записей ещё нет связи с мастером — ставим по названию
        CarRepository(db, photos, files).run { collectPlacesFromHistory(); mergeOilItems() }
        return ImportResult(v, r, p, rem, other, deleted)
    }

    /** Удалённое на другом телефоне — удаляем и здесь, если здесь не меняли позже удаления. */
    private suspend fun applyDeletions(incoming: List<Tombstone>): Int {
        if (incoming.isEmpty()) return 0
        val repo = CarRepository(db, photos, files)
        val byKind = incoming.groupBy { it.kind }
        var n = 0
        fun <T> pick(kind: String, items: List<T>, id: (T) -> String, upd: (T) -> Long?): List<T> {
            val t = byKind[kind]?.associateBy { it.id } ?: return emptyList()
            return items.filter { item -> t[id(item)]?.let { Tombstones.shouldDeleteLocal(it, upd(item)) } == true }
        }
        pick(TombKind.VEHICLE, db.vehicleDao().getAll(), { it.id }, { it.updatedAt }).forEach { repo.deleteVehicle(it.id); n++ }
        pick(TombKind.RECORD, db.recordDao().getAll(), { it.id }, { it.updatedAt }).forEach { repo.deleteRecord(it.id); n++ }
        pick(TombKind.DOCUMENT, db.documentDao().getAll(), { it.id }, { it.updatedAt }).forEach { repo.deleteDocument(it.id); n++ }
        pick(TombKind.MAINTENANCE, db.maintenanceDao().getAll(), { it.id }, { it.updatedAt }).forEach { repo.deleteMaintenance(it.id); n++ }
        pick(TombKind.TIRE, db.tireDao().getAll(), { it.id }, { it.updatedAt }).forEach { repo.deleteTire(it.id); n++ }
        pick(TombKind.COMPLAINT, db.complaintDao().getAll(), { it.id }, { it.updatedAt }).forEach { repo.deleteComplaint(it.id); n++ }
        pick(TombKind.PLACE, db.placeDao().getAll(), { it.id }, { it.updatedAt }).forEach { repo.deletePlace(it.id); n++ }
        pick(TombKind.POINT, db.pointDao().getAll(), { it.id }, { it.updatedAt }).forEach { repo.deletePoint(it.id); n++ }
        pick(TombKind.READING, db.odometerDao().getAll(), { it.id }, { it.createdAt }).forEach { repo.deleteReading(it.id); n++ }
        val g = db.garageDao()
        pick(TombKind.STOCK, g.getItems(), { it.id }, { it.updatedAt }).forEach { repo.deleteStock(it.id); n++ }
        pick(TombKind.STOCK_OUT, g.getOuts(), { it.id }, { it.updatedAt }).forEach { repo.deleteStockOut(it.id); n++ }
        pick(TombKind.GARAGE, g.getEntries(), { it.id }, { it.updatedAt }).forEach { repo.deleteEntry(it.id); n++ }
        pick(TombKind.CODE_NOTE, db.codeDao().getAllNotes(), { it.id }, { it.updatedAt }).forEach { repo.deleteCodeNote(it.id); n++ }
        // мелкие части записей и документов
        val parts = pick(TombKind.PART, db.partDao().getAll(), { it.id }, { it.updatedAt })
        val ph = pick(TombKind.PHOTO, db.photoDao().getAll(), { it.id }, { null })
        val dp = pick(TombKind.DOC_PHOTO, db.documentPhotoDao().getAll(), { it.id }, { null })
        val att = pick(TombKind.ATTACHMENT, db.attachmentDao().getAll(), { it.id }, { it.updatedAt })
        val codes = pick(TombKind.CODE, db.codeDao().getAll(), { it.id }, { it.updatedAt })
        db.withTransaction {
            if (parts.isNotEmpty()) db.partDao().deleteAll(parts)
            if (ph.isNotEmpty()) db.photoDao().deleteAll(ph)
            if (dp.isNotEmpty()) db.documentPhotoDao().deleteAll(dp)
            if (att.isNotEmpty()) db.attachmentDao().deleteAll(att)
            if (codes.isNotEmpty()) db.codeDao().deleteIds(codes.map { it.id })
        }
        ph.forEach { photos.delete(it.fileName) }
        dp.forEach { photos.delete(it.fileName) }
        att.forEach { files.delete(it.fileName) }
        return n + parts.size + ph.size + dp.size + att.size + codes.size
    }

    companion object {
        const val DATA_ENTRY = "data.json"
        const val PHOTOS_DIR = "photos/"
        const val FILES_DIR = "files/"
    }
}
