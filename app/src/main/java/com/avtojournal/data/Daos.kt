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
    @Query("SELECT * FROM maintenance_items WHERE vehicleId = :vehicleId ORDER BY oneTime, done, title COLLATE NOCASE")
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

    @Query("SELECT * FROM tires")
    fun observeAll(): Flow<List<TireSet>>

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

// ======================= v3 =======================

@Dao
interface PlaceDao {
    @Query("SELECT * FROM places ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Place>>

    @Query("SELECT * FROM places")
    suspend fun getAll(): List<Place>

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun get(id: String): Place?

    @Upsert
    suspend fun upsert(p: Place)

    @Upsert
    suspend fun upsertAll(list: List<Place>)

    @Query("DELETE FROM places WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM places")
    suspend fun deleteAll()

    /** Название мастера / места во всех его записях. */
    @Query("UPDATE records SET place = :to, placeId = :toId, updatedAt = :t WHERE placeId = :fromId")
    suspend fun moveRecords(fromId: String, toId: String, to: String, t: Long)

    @Query("UPDATE records SET place = :to, placeId = :toId, updatedAt = :t WHERE id IN (:ids)")
    suspend fun assignRecords(ids: List<String>, toId: String, to: String, t: Long)

    /** Связать запись с мастером по id (внутренняя связь: датой изменения записи не считается). */
    @Query("UPDATE records SET placeId = :placeId WHERE id = :recordId")
    suspend fun bindRecord(recordId: String, placeId: String)

    /** Записям мастера, у которых место ещё не записано, вписать прежнее — перед его переездом. */
    @Query("UPDATE records SET pointId = :pointId, placeWhere = :name, updatedAt = :t WHERE placeId = :placeId AND pointId = '' AND placeWhere = ''")
    suspend fun fixWhere(placeId: String, pointId: String, name: String, t: Long)

    @Query("UPDATE parts SET shop = :to, updatedAt = :t WHERE shop = :from COLLATE NOCASE")
    suspend fun renameInParts(from: String, to: String, t: Long)

    @Query("SELECT place AS name, type AS type, placeId AS placeId, COUNT(*) AS cnt FROM records WHERE place != '' GROUP BY place, type, placeId")
    suspend fun usedInRecords(): List<PlaceUse>

    @Query("SELECT shop AS name, 'PARTS' AS type, '' AS placeId, COUNT(*) AS cnt FROM parts WHERE shop != '' GROUP BY shop")
    suspend fun usedInParts(): List<PlaceUse>
}

data class PlaceUse(val name: String, val type: String, val cnt: Int, val placeId: String = "")

@Dao
interface GarageDao {
    @Query("SELECT * FROM stock_items")
    fun observeItems(): Flow<List<StockItem>>
    @Query("SELECT * FROM stock_items")
    suspend fun getItems(): List<StockItem>
    @Query("SELECT * FROM stock_items WHERE id = :id")
    suspend fun getItem(id: String): StockItem?
    @Upsert
    suspend fun upsertItems(list: List<StockItem>)
    @Query("DELETE FROM stock_items WHERE id = :id")
    suspend fun deleteItem(id: String)
    @Query("DELETE FROM stock_items")
    suspend fun deleteAllItems()
    @Query("UPDATE stock_items SET shop = :to, updatedAt = :t WHERE shop = :from COLLATE NOCASE")
    suspend fun renameShop(from: String, to: String, t: Long)

    @Query("SELECT * FROM stock_outs")
    fun observeOuts(): Flow<List<StockOut>>
    @Query("SELECT * FROM stock_outs")
    suspend fun getOuts(): List<StockOut>
    @Upsert
    suspend fun upsertOuts(list: List<StockOut>)
    @Query("DELETE FROM stock_outs WHERE id = :id")
    suspend fun deleteOut(id: String)
    @Query("DELETE FROM stock_outs")
    suspend fun deleteAllOuts()

    @Query("SELECT * FROM garage_entries")
    fun observeEntries(): Flow<List<GarageEntry>>
    @Query("SELECT * FROM garage_entries")
    suspend fun getEntries(): List<GarageEntry>
    @Upsert
    suspend fun upsertEntries(list: List<GarageEntry>)
    @Query("DELETE FROM garage_entries WHERE id = :id")
    suspend fun deleteEntry(id: String)
    @Query("DELETE FROM garage_entries")
    suspend fun deleteAllEntries()

    /** Что со склада стоит на машинах. */
    @Query(
        "SELECT p.id AS partId, p.stockId AS stockId, p.recordId AS recordId, r.vehicleId AS vehicleId, r.date AS recordDate, " +
            "r.title AS recordTitle, p.quantity AS quantity, p.price AS price FROM parts p JOIN records r ON r.id = p.recordId WHERE p.stockId != ''"
    )
    fun observeUses(): Flow<List<StockUse>>
}

@Dao
interface PointDao {
    @Query("SELECT * FROM my_points ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<MyPoint>>

    @Query("SELECT * FROM my_points")
    suspend fun getAll(): List<MyPoint>

    @Query("SELECT * FROM my_points WHERE id = :id")
    suspend fun get(id: String): MyPoint?

    @Upsert
    suspend fun upsert(p: MyPoint)

    @Upsert
    suspend fun upsertAll(list: List<MyPoint>)

    @Query("DELETE FROM my_points WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM my_points")
    suspend fun deleteAll()
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments WHERE ownerId = :ownerId ORDER BY createdAt")
    suspend fun getByOwner(ownerId: String): List<Attachment>

    @Query("SELECT * FROM attachments WHERE ownerId IN (:ownerIds)")
    suspend fun getByOwners(ownerIds: List<String>): List<Attachment>

    @Query("SELECT ownerId AS recordId, COUNT(*) AS cnt FROM attachments GROUP BY ownerId")
    fun observeCounts(): Flow<List<PhotoCount>>

    @Query("SELECT * FROM attachments")
    suspend fun getAll(): List<Attachment>

    @Upsert
    suspend fun upsertAll(list: List<Attachment>)

    @Delete
    suspend fun deleteAll(list: List<Attachment>)

    @Query("DELETE FROM attachments WHERE ownerId = :ownerId")
    suspend fun deleteByOwner(ownerId: String)

    @Query("DELETE FROM attachments")
    suspend fun deleteEverything()
}

@Dao
interface CodeDao {
    @Query("SELECT * FROM record_codes WHERE recordId = :recordId ORDER BY createdAt")
    suspend fun getByRecord(recordId: String): List<RecordCode>

    @Query(
        "SELECT c.*, r.vehicleId AS vehicleId, r.date AS recordDate, r.odometer AS recordOdometer " +
            "FROM record_codes c JOIN records r ON r.id = c.recordId ORDER BY r.date DESC"
    )
    fun observeAllWithRecord(): Flow<List<CodeWithRecord>>

    @Query(
        "SELECT c.*, r.vehicleId AS vehicleId, r.date AS recordDate, r.odometer AS recordOdometer " +
            "FROM record_codes c JOIN records r ON r.id = c.recordId WHERE r.vehicleId = :vehicleId ORDER BY r.date DESC"
    )
    suspend fun getByVehicle(vehicleId: String): List<CodeWithRecord>

    @Query("SELECT * FROM record_codes")
    suspend fun getAll(): List<RecordCode>

    @Upsert
    suspend fun upsertAll(list: List<RecordCode>)

    @Query("DELETE FROM record_codes WHERE recordId = :recordId")
    suspend fun deleteByRecord(recordId: String)

    @Query("DELETE FROM record_codes WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<String>)

    @Query("DELETE FROM record_codes")
    suspend fun deleteEverything()

    // ---- справочник ----
    @Query("SELECT * FROM code_notes ORDER BY code")
    fun observeNotes(): Flow<List<CodeNote>>

    @Query("SELECT * FROM code_notes")
    suspend fun getAllNotes(): List<CodeNote>

    @Query("SELECT * FROM code_notes WHERE code = :code AND vehicleId = :vehicleId LIMIT 1")
    suspend fun getNote(code: String, vehicleId: String): CodeNote?

    @Upsert
    suspend fun upsertNote(n: CodeNote)

    @Upsert
    suspend fun upsertNotes(list: List<CodeNote>)

    @Query("DELETE FROM code_notes WHERE id = :id")
    suspend fun deleteNote(id: String)

    @Query("DELETE FROM code_notes")
    suspend fun deleteAllNotes()
}

@Dao
interface ComplaintDao {
    @Query("SELECT * FROM complaints WHERE vehicleId = :vehicleId ORDER BY resolved, date DESC")
    fun observeByVehicle(vehicleId: String): Flow<List<Complaint>>

    @Query("SELECT * FROM complaints WHERE vehicleId = :vehicleId AND resolved = 0 ORDER BY date DESC")
    suspend fun getOpen(vehicleId: String): List<Complaint>

    @Query("SELECT * FROM complaints WHERE resolvedRecordId = :recordId")
    suspend fun getByRecord(recordId: String): List<Complaint>

    @Query("SELECT * FROM complaints WHERE id = :id")
    suspend fun get(id: String): Complaint?

    @Query("SELECT * FROM complaints")
    suspend fun getAll(): List<Complaint>

    @Upsert
    suspend fun upsert(c: Complaint)

    @Upsert
    suspend fun upsertAll(list: List<Complaint>)

    @Query("DELETE FROM complaints WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM complaints WHERE vehicleId = :vehicleId")
    suspend fun deleteByVehicle(vehicleId: String)

    @Query("DELETE FROM complaints")
    suspend fun deleteAll()
}

@Dao
interface TombstoneDao {
    @Query("SELECT * FROM tombstones")
    suspend fun getAll(): List<Tombstone>

    @Upsert
    suspend fun upsertAll(list: List<Tombstone>)

    @Query("DELETE FROM tombstones WHERE deletedAt < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("DELETE FROM tombstones")
    suspend fun deleteAll()
}
