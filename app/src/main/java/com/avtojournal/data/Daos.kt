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
