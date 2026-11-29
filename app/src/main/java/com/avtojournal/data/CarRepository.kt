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

    // ---------- Автомобили ----------
    fun observeVehicles(): Flow<List<Vehicle>> = vehicleDao.observeAll()
    fun observeSummaries(): Flow<List<VehicleSummary>> = recordDao.observeSummaries()
    fun observeVehicle(id: String): Flow<Vehicle?> = vehicleDao.observe(id)
    suspend fun getVehicle(id: String): Vehicle? = vehicleDao.get(id)

    suspend fun saveVehicle(vehicle: Vehicle) {
        val old = vehicleDao.get(vehicle.id)
        vehicleDao.upsert(vehicle.copy(updatedAt = now()))
        if (old?.photoFile != null && old.photoFile != vehicle.photoFile) photos.delete(old.photoFile)
    }

    suspend fun deleteVehicle(id: String) {
        val v = vehicleDao.get(id) ?: return
        val files = recordDao.getIdsByVehicle(id).flatMap { photoDao.getByRecord(it) }.map { it.fileName }
        vehicleDao.delete(v) // записи, фото и напоминания удалятся каскадно
        files.forEach(photos::delete)
        photos.delete(v.photoFile)
    }

    // ---------- Записи ----------
    fun observeRecords(vehicleId: String): Flow<List<CarRecord>> = recordDao.observeByVehicle(vehicleId)

    fun observePhotoCounts(vehicleId: String): Flow<Map<String, Int>> =
        photoDao.observeCounts(vehicleId).map { list -> list.associate { it.recordId to it.cnt } }

    suspend fun getRecord(id: String): CarRecord? = recordDao.get(id)
    suspend fun getPhotos(recordId: String): List<Photo> = photoDao.getByRecord(recordId)

    suspend fun saveRecord(record: CarRecord, added: List<Photo>, removed: List<Photo>) {
        db.withTransaction {
            recordDao.upsert(record.copy(updatedAt = now()))
            if (added.isNotEmpty()) photoDao.upsertAll(added)
            if (removed.isNotEmpty()) photoDao.deleteAll(removed)
        }
        removed.forEach { photos.delete(it.fileName) }
    }

    suspend fun deleteRecord(id: String) {
        val files = photoDao.getByRecord(id).map { it.fileName }
        recordDao.delete(id)
        files.forEach(photos::delete)
    }

    // ---------- Напоминания ----------
    fun observeReminders(vehicleId: String): Flow<List<Reminder>> = reminderDao.observeByVehicle(vehicleId)
    suspend fun saveReminder(r: Reminder) = reminderDao.upsert(r.copy(updatedAt = now()))
    suspend fun deleteReminder(id: String) = reminderDao.delete(id)
    suspend fun setReminderDone(r: Reminder, done: Boolean) = reminderDao.upsert(r.copy(done = done, updatedAt = now()))

    // ---------- Обслуживание ----------
    /** Удаляет файлы фото, на которые больше нет ссылок (например, если форму закрыли без сохранения). */
    suspend fun cleanupOrphanPhotos() {
        val used = HashSet<String>()
        photoDao.getAll().forEach { used += it.fileName }
        vehicleDao.getAll().forEach { v -> v.photoFile?.let { used += it } }
        photos.allFileNames().filter { it !in used }.forEach(photos::delete)
        photos.clearCameraCache()
    }
}
