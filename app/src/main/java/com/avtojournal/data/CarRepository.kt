package com.avtojournal.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CarRepository(
    private val db: AppDatabase,
    private val photos: PhotoStorage,
) {
    private val vehicleDao = db.vehicleDao()
    private val recordDao = db.recordDao()
    private val photoDao = db.photoDao()
    private val reminderDao = db.reminderDao()
    private val partDao = db.partDao()
    private val maintenanceDao = db.maintenanceDao()
    private val documentDao = db.documentDao()
    private val documentPhotoDao = db.documentPhotoDao()
    private val tireDao = db.tireDao()
    private val odometerDao = db.odometerDao()

    // ---------- Всё сразу (для «Гаража») ----------
    fun observeAllRecords(): Flow<List<CarRecord>> = recordDao.observeAll()
    fun observeAllMaintenance(): Flow<List<MaintenanceItem>> = maintenanceDao.observeAll()
    fun observeAllDocuments(): Flow<List<CarDocument>> = documentDao.observeAll()
    fun observeAllReminders(): Flow<List<Reminder>> = reminderDao.observeAll()
    fun observeAllReadings(): Flow<List<OdometerReading>> = odometerDao.observeAll()

    // ---------- Автомобили ----------
    fun observeVehicles(): Flow<List<Vehicle>> = vehicleDao.observeAll()
    fun observeSummaries(): Flow<List<VehicleSummary>> = recordDao.observeSummaries()
    fun observeVehicle(id: String): Flow<Vehicle?> = vehicleDao.observe(id)
    suspend fun getVehicle(id: String): Vehicle? = vehicleDao.get(id)
    suspend fun getVehicles(): List<Vehicle> = vehicleDao.getAll()

    suspend fun saveVehicle(vehicle: Vehicle) {
        val old = vehicleDao.get(vehicle.id)
        vehicleDao.upsert(vehicle.copy(updatedAt = now()))
        if (old?.photoFile != null && old.photoFile != vehicle.photoFile) photos.delete(old.photoFile)
    }

    suspend fun deleteVehicle(id: String) {
        val v = vehicleDao.get(id) ?: return
        val files = recordDao.getIdsByVehicle(id).flatMap { photoDao.getByRecord(it) }.map { it.fileName } +
            documentDao.getAll().filter { it.vehicleId == id }
                .flatMap { documentPhotoDao.getByDocument(it.id) }.map { it.fileName }
        vehicleDao.delete(v) // всё остальное удалится каскадно
        files.forEach(photos::delete)
        photos.delete(v.photoFile)
    }

    // ---------- Записи ----------
    fun observeRecords(vehicleId: String): Flow<List<CarRecord>> = recordDao.observeByVehicle(vehicleId)
    suspend fun getRecords(vehicleId: String): List<CarRecord> = recordDao.getByVehicle(vehicleId)

    fun observePhotoCounts(vehicleId: String): Flow<Map<String, Int>> =
        photoDao.observeCounts(vehicleId).map { list -> list.associate { it.recordId to it.cnt } }

    suspend fun getRecord(id: String): CarRecord? = recordDao.get(id)
    suspend fun getPhotos(recordId: String): List<Photo> = photoDao.getByRecord(recordId)
    suspend fun getParts(recordId: String): List<Part> = partDao.getByRecord(recordId)
    fun observeParts(vehicleId: String): Flow<List<PartWithRecord>> = partDao.observeByVehicle(vehicleId)
    suspend fun getPartsByVehicle(vehicleId: String): List<PartWithRecord> = partDao.getByVehicle(vehicleId)

    suspend fun saveRecord(
        record: CarRecord,
        addedPhotos: List<Photo>,
        removedPhotos: List<Photo>,
        parts: List<Part>,
        removedParts: List<Part>,
    ) {
        db.withTransaction {
            recordDao.upsert(record.copy(updatedAt = now()))
            if (addedPhotos.isNotEmpty()) photoDao.upsertAll(addedPhotos)
            if (removedPhotos.isNotEmpty()) photoDao.deleteAll(removedPhotos)
            if (removedParts.isNotEmpty()) partDao.deleteAll(removedParts)
            if (parts.isNotEmpty()) partDao.upsertAll(parts.map { it.copy(recordId = record.id, updatedAt = now()) })

            // отмечаем выполненные пункты регламента
            for (itemId in record.doneItems()) {
                val item = maintenanceDao.get(itemId) ?: continue
                val newer = item.lastDoneDate == null || record.date >= item.lastDoneDate
                if (newer) {
                    maintenanceDao.upsert(
                        item.copy(
                            lastDoneDate = record.date,
                            lastDoneOdometer = record.odometer ?: item.lastDoneOdometer,
                            updatedAt = now(),
                        )
                    )
                }
            }
        }
        removedPhotos.forEach { photos.delete(it.fileName) }
    }

    suspend fun deleteRecord(id: String) {
        val files = photoDao.getByRecord(id).map { it.fileName }
        recordDao.delete(id)
        files.forEach(photos::delete)
    }

    // ---------- Напоминания ----------
    fun observeReminders(vehicleId: String): Flow<List<Reminder>> = reminderDao.observeByVehicle(vehicleId)
    suspend fun getAllReminders(): List<Reminder> = reminderDao.getAll()
    suspend fun saveReminder(r: Reminder) = reminderDao.upsert(r.copy(updatedAt = now()))
    suspend fun deleteReminder(id: String) = reminderDao.delete(id)
    suspend fun setReminderDone(r: Reminder, done: Boolean) = reminderDao.upsert(r.copy(done = done, updatedAt = now()))

    // ---------- Регламент ----------
    fun observeMaintenance(vehicleId: String): Flow<List<MaintenanceItem>> = maintenanceDao.observeByVehicle(vehicleId)
    suspend fun getMaintenance(vehicleId: String): List<MaintenanceItem> = maintenanceDao.getByVehicle(vehicleId)
    suspend fun getAllMaintenance(): List<MaintenanceItem> = maintenanceDao.getAll()
    suspend fun saveMaintenance(item: MaintenanceItem) = maintenanceDao.upsert(item.copy(updatedAt = now()))
    suspend fun deleteMaintenance(id: String) = maintenanceDao.delete(id)

    suspend fun addMaintenanceTemplate(vehicle: Vehicle) {
        val existing = maintenanceDao.getByVehicle(vehicle.id).map { it.title.lowercase() }.toSet()
        maintenanceDao.upsertAll(Maintenance.template(vehicle).filter { it.title.lowercase() !in existing })
    }

    // ---------- Документы ----------
    fun observeDocuments(vehicleId: String): Flow<List<CarDocument>> = documentDao.observeByVehicle(vehicleId)
    suspend fun getAllDocuments(): List<CarDocument> = documentDao.getAll()
    suspend fun getDocument(id: String): CarDocument? = documentDao.get(id)
    suspend fun getDocumentPhotos(id: String): List<DocumentPhoto> = documentPhotoDao.getByDocument(id)

    suspend fun saveDocument(doc: CarDocument, added: List<DocumentPhoto>, removed: List<DocumentPhoto>) {
        db.withTransaction {
            documentDao.upsert(doc.copy(updatedAt = now()))
            if (added.isNotEmpty()) documentPhotoDao.upsertAll(added)
            if (removed.isNotEmpty()) documentPhotoDao.deleteAll(removed)
        }
        removed.forEach { photos.delete(it.fileName) }
    }

    suspend fun deleteDocument(id: String) {
        val files = documentPhotoDao.getByDocument(id).map { it.fileName }
        documentDao.delete(id)
        files.forEach(photos::delete)
    }

    // ---------- Шины ----------
    fun observeTires(vehicleId: String): Flow<List<TireSet>> = tireDao.observeByVehicle(vehicleId)
    suspend fun saveTire(t: TireSet) = tireDao.upsert(t.copy(updatedAt = now()))
    suspend fun deleteTire(id: String) = tireDao.delete(id)

    /** Поставить комплект на машину; снятый комплект получает пройденные км. */
    suspend fun installTire(tire: TireSet, odometer: Int?) {
        db.withTransaction {
            tireDao.getByVehicle(tire.vehicleId).filter { it.installed && it.id != tire.id }.forEach { old ->
                val km = if (odometer != null && old.installedOdometer != null)
                    (odometer - old.installedOdometer).coerceAtLeast(0) else 0
                tireDao.upsert(old.copy(installed = false, kmDriven = old.kmDriven + km, updatedAt = now()))
            }
            tireDao.upsert(tire.copy(installed = true, installedDate = now(), installedOdometer = odometer, updatedAt = now()))
        }
    }

    suspend fun removeTire(tire: TireSet, odometer: Int?) {
        val km = if (odometer != null && tire.installedOdometer != null)
            (odometer - tire.installedOdometer).coerceAtLeast(0) else 0
        tireDao.upsert(tire.copy(installed = false, kmDriven = tire.kmDriven + km, updatedAt = now()))
    }

    // ---------- Пробег ----------
    fun observeReadings(vehicleId: String): Flow<List<OdometerReading>> = odometerDao.observeByVehicle(vehicleId)
    suspend fun getReadings(vehicleId: String): List<OdometerReading> = odometerDao.getByVehicle(vehicleId)

    suspend fun addReading(vehicleId: String, odometer: Int, date: Long = now()) =
        odometerDao.upsert(OdometerReading(vehicleId = vehicleId, date = date, odometer = odometer))

    suspend fun odometerInfo(vehicleId: String): OdometerInfo =
        OdometerInfo.compute(vehicleDao.get(vehicleId), recordDao.getByVehicle(vehicleId), odometerDao.getByVehicle(vehicleId))

    // ---------- Обслуживание ----------
    /** Удаляет файлы фото, на которые больше нет ссылок (например, если форму закрыли без сохранения). */
    suspend fun cleanupOrphanPhotos() {
        val used = HashSet<String>()
        photoDao.getAll().forEach { used += it.fileName }
        documentPhotoDao.getAll().forEach { used += it.fileName }
        vehicleDao.getAll().forEach { v -> v.photoFile?.let { used += it } }
        photos.allFileNames().filter { it !in used }.forEach(photos::delete)
        photos.clearCameraCache()
    }
}
