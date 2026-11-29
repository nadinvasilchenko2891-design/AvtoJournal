package com.avtojournal.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicles ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Vehicle>>

    @Query("SELECT * FROM vehicles WHERE id = :id")
    fun observe(id: String): Flow<Vehicle?>

    @Query("SELECT * FROM vehicles WHERE id = :id")
    suspend fun get(id: String): Vehicle?

    @Query("SELECT * FROM vehicles")
    suspend fun getAll(): List<Vehicle>

    @Upsert
    suspend fun upsert(vehicle: Vehicle)

    @Upsert
    suspend fun upsertAll(list: List<Vehicle>)

    @Delete
    suspend fun delete(vehicle: Vehicle)

    @Query("DELETE FROM vehicles")
    suspend fun deleteAll()
}

@Dao
interface RecordDao {
    @Query("SELECT * FROM records WHERE vehicleId = :vehicleId ORDER BY date DESC")
    fun observeByVehicle(vehicleId: String): Flow<List<CarRecord>>

    @Query("SELECT * FROM records")
    fun observeAll(): Flow<List<CarRecord>>

    @Query("SELECT * FROM records WHERE vehicleId = :vehicleId ORDER BY date DESC")
    suspend fun getByVehicle(vehicleId: String): List<CarRecord>

    @Query(
        "SELECT vehicleId, COALESCE(SUM(cost), 0) AS total, COUNT(*) AS count, " +
            "MAX(odometer) AS maxOdometer FROM records GROUP BY vehicleId"
    )
    fun observeSummaries(): Flow<List<VehicleSummary>>

    @Query("SELECT * FROM records WHERE id = :id")
    suspend fun get(id: String): CarRecord?

    @Query("SELECT id FROM records WHERE vehicleId = :vehicleId")
    suspend fun getIdsByVehicle(vehicleId: String): List<String>

    @Query("SELECT * FROM records")
    suspend fun getAll(): List<CarRecord>

    @Upsert
    suspend fun upsert(record: CarRecord)

    @Upsert
    suspend fun upsertAll(list: List<CarRecord>)

    @Query("DELETE FROM records WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM records")
    suspend fun deleteAll()
}

@Dao
interface PhotoDao {
    @Query("SELECT * FROM photos WHERE recordId = :recordId ORDER BY createdAt")
    suspend fun getByRecord(recordId: String): List<Photo>

    @Query(
        "SELECT p.recordId AS recordId, COUNT(*) AS cnt FROM photos p " +
            "JOIN records r ON r.id = p.recordId WHERE r.vehicleId = :vehicleId GROUP BY p.recordId"
    )
    fun observeCounts(vehicleId: String): Flow<List<PhotoCount>>

    @Query("SELECT * FROM photos")
    suspend fun getAll(): List<Photo>

    @Query("SELECT id FROM photos")
    suspend fun getAllIds(): List<String>

    @Upsert
    suspend fun upsertAll(list: List<Photo>)

    @Delete
    suspend fun deleteAll(list: List<Photo>)

    @Query("DELETE FROM photos")
    suspend fun deleteEverything()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE vehicleId = :vehicleId ORDER BY done, COALESCE(dueDate, 9223372036854775807)")
    fun observeByVehicle(vehicleId: String): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders")
    fun observeAll(): Flow<List<Reminder>>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: String): Reminder?

    @Query("SELECT * FROM reminders")
    suspend fun getAll(): List<Reminder>

    @Upsert
    suspend fun upsert(reminder: Reminder)

    @Upsert
    suspend fun upsertAll(list: List<Reminder>)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM reminders")
    suspend fun deleteAll()
}

// ======================= v2 =======================

@Dao
interface PartDao {
    @Query("SELECT * FROM parts WHERE recordId = :recordId ORDER BY createdAt")
    suspend fun getByRecord(recordId: String): List<Part>

    @Query(
        "SELECT p.*, r.date AS recordDate, r.odometer AS recordOdometer, r.title AS recordTitle " +
            "FROM parts p JOIN records r ON r.id = p.recordId " +
            "WHERE r.vehicleId = :vehicleId ORDER BY r.date DESC"
    )
    fun observeByVehicle(vehicleId: String): Flow<List<PartWithRecord>>

    @Query(
        "SELECT p.*, r.date AS recordDate, r.odometer AS recordOdometer, r.title AS recordTitle " +
            "FROM parts p JOIN records r ON r.id = p.recordId " +
            "WHERE r.vehicleId = :vehicleId ORDER BY r.date DESC"
    )
    suspend fun getByVehicle(vehicleId: String): List<PartWithRecord>

    @Query("SELECT * FROM parts")
    suspend fun getAll(): List<Part>

    @Upsert
    suspend fun upsertAll(list: List<Part>)

    @Delete
    suspend fun deleteAll(list: List<Part>)

    @Query("DELETE FROM parts")
    suspend fun deleteEverything()
}

@Dao
interface MaintenanceDao {
    @Query("SELECT * FROM maintenance_items WHERE vehicleId = :vehicleId ORDER BY title COLLATE NOCASE")
    fun observeByVehicle(vehicleId: String): Flow<List<MaintenanceItem>>

    @Query("SELECT * FROM maintenance_items WHERE vehicleId = :vehicleId ORDER BY title COLLATE NOCASE")
    suspend fun getByVehicle(vehicleId: String): List<MaintenanceItem>

    @Query("SELECT * FROM maintenance_items")
    fun observeAll(): Flow<List<MaintenanceItem>>

    @Query("SELECT * FROM maintenance_items WHERE id = :id")
    suspend fun get(id: String): MaintenanceItem?

    @Query("SELECT * FROM maintenance_items")
    suspend fun getAll(): List<MaintenanceItem>

    @Upsert
    suspend fun upsert(item: MaintenanceItem)

    @Upsert
    suspend fun upsertAll(list: List<MaintenanceItem>)

    @Query("DELETE FROM maintenance_items WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM maintenance_items")
    suspend fun deleteAll()
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents WHERE vehicleId = :vehicleId ORDER BY COALESCE(expiryDate, 9223372036854775807)")
    fun observeByVehicle(vehicleId: String): Flow<List<CarDocument>>

    @Query("SELECT * FROM documents")
    fun observeAll(): Flow<List<CarDocument>>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun get(id: String): CarDocument?

    @Query("SELECT * FROM documents")
    suspend fun getAll(): List<CarDocument>

    @Upsert
    suspend fun upsert(doc: CarDocument)

    @Upsert
    suspend fun upsertAll(list: List<CarDocument>)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM documents")
    suspend fun deleteAll()
}

@Dao
interface DocumentPhotoDao {
    @Query("SELECT * FROM document_photos WHERE documentId = :documentId ORDER BY createdAt")
    suspend fun getByDocument(documentId: String): List<DocumentPhoto>

    @Query("SELECT * FROM document_photos")
    suspend fun getAll(): List<DocumentPhoto>

    @Query("SELECT id FROM document_photos")
    suspend fun getAllIds(): List<String>

    @Upsert
    suspend fun upsertAll(list: List<DocumentPhoto>)

    @Delete
    suspend fun deleteAll(list: List<DocumentPhoto>)

    @Query("DELETE FROM document_photos")
    suspend fun deleteEverything()
}

@Dao
interface TireDao {
    @Query("SELECT * FROM tires WHERE vehicleId = :vehicleId ORDER BY installed DESC, season")
    fun observeByVehicle(vehicleId: String): Flow<List<TireSet>>

    @Query("SELECT * FROM tires WHERE vehicleId = :vehicleId")
    suspend fun getByVehicle(vehicleId: String): List<TireSet>

    @Query("SELECT * FROM tires")
    suspend fun getAll(): List<TireSet>

    @Upsert
    suspend fun upsert(t: TireSet)

    @Upsert
    suspend fun upsertAll(list: List<TireSet>)

    @Query("DELETE FROM tires WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM tires")
    suspend fun deleteAll()
}

@Dao
interface OdometerDao {
    @Query("SELECT * FROM odometer_readings WHERE vehicleId = :vehicleId ORDER BY date DESC")
    fun observeByVehicle(vehicleId: String): Flow<List<OdometerReading>>

    @Query("SELECT * FROM odometer_readings WHERE vehicleId = :vehicleId ORDER BY date DESC")
    suspend fun getByVehicle(vehicleId: String): List<OdometerReading>

    @Query("SELECT * FROM odometer_readings")
    fun observeAll(): Flow<List<OdometerReading>>

    @Query("SELECT * FROM odometer_readings")
    suspend fun getAll(): List<OdometerReading>

    @Upsert
    suspend fun upsert(r: OdometerReading)

    @Upsert
    suspend fun upsertAll(list: List<OdometerReading>)

    @Query("DELETE FROM odometer_readings WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM odometer_readings")
    suspend fun deleteAll()
}
