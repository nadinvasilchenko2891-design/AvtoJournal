package com.avtojournal.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Код ошибки в форме записи: код, статус, описание и заметка. */
data class CodeDraft(
    val code: String,
    val status: String = CodeStatus.ACTIVE,
    val description: String = "",
    val note: String = "",
    val id: String = newId(),
)

class CarRepository(
    private val db: AppDatabase,
    private val photos: PhotoStorage,
    private val files: AttachmentStorage? = null,
) {
    private val vehicleDao = db.vehicleDao()
    private val recordDao = db.recordDao()
    private val photoDao = db.photoDao()
    private val partDao = db.partDao()
    private val maintenanceDao = db.maintenanceDao()
    private val documentDao = db.documentDao()
    private val documentPhotoDao = db.documentPhotoDao()
    private val tireDao = db.tireDao()
    private val odometerDao = db.odometerDao()
    private val placeDao = db.placeDao()
    private val attachmentDao = db.attachmentDao()
    private val codeDao = db.codeDao()
    private val complaintDao = db.complaintDao()
    private val tombDao = db.tombstoneDao()

    /** Запомнить удалённое (см. [Tombstone]). */
    private suspend fun tomb(kind: String, ids: Collection<String>) {
        if (ids.isEmpty()) return
        val t = now()
        tombDao.upsertAll(ids.map { Tombstone(it, kind, t) })
    }

    // ---------- Всё сразу (для «Гаража») ----------
    fun observeAllRecords(): Flow<List<CarRecord>> = recordDao.observeAll()
    fun observeAllMaintenance(): Flow<List<MaintenanceItem>> = maintenanceDao.observeAll()
    fun observeAllDocuments(): Flow<List<CarDocument>> = documentDao.observeAll()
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
        val recordIds = recordDao.getIdsByVehicle(id)
        val docs = documentDao.getAll().filter { it.vehicleId == id }
        val files = recordIds.flatMap { photoDao.getByRecord(it) }.map { it.fileName } +
            docs.flatMap { documentPhotoDao.getByDocument(it.id) }.map { it.fileName }
        val attachments = attachmentDao.getByOwners(recordIds + docs.map { it.id })
        db.withTransaction {
            if (attachments.isNotEmpty()) attachmentDao.deleteAll(attachments)
            complaintDao.deleteByVehicle(id)
            vehicleDao.delete(v) // всё остальное удалится каскадно
            // машина + её записи и документы: при «Объединить» из старой копии не вернутся
            tomb(TombKind.VEHICLE, listOf(id))
            tomb(TombKind.RECORD, recordIds)
            tomb(TombKind.DOCUMENT, docs.map { it.id })
        }
        files.forEach(photos::delete)
        attachments.forEach { this.files?.delete(it.fileName) }
        photos.delete(v.photoFile)
    }

    // ---------- Записи ----------
    fun observeRecords(vehicleId: String): Flow<List<CarRecord>> = recordDao.observeByVehicle(vehicleId)
    suspend fun getRecords(vehicleId: String): List<CarRecord> = recordDao.getByVehicle(vehicleId)

    fun observePhotoCounts(vehicleId: String): Flow<Map<String, Int>> =
        photoDao.observeCounts(vehicleId).map { list -> list.associate { it.recordId to it.cnt } }

    fun observeAttachmentCounts(): Flow<Map<String, Int>> =
        attachmentDao.observeCounts().map { list -> list.associate { it.recordId to it.cnt } }

    suspend fun getRecord(id: String): CarRecord? = recordDao.get(id)
    suspend fun getPhotos(recordId: String): List<Photo> = photoDao.getByRecord(recordId)
    suspend fun getParts(recordId: String): List<Part> = partDao.getByRecord(recordId)
    fun observeParts(vehicleId: String): Flow<List<PartWithRecord>> = partDao.observeByVehicle(vehicleId)
    suspend fun getPartsByVehicle(vehicleId: String): List<PartWithRecord> = partDao.getByVehicle(vehicleId)
    suspend fun getAttachments(ownerId: String): List<Attachment> = attachmentDao.getByOwner(ownerId)

    /** Все запчасти всех машин — для подсказок названий и производителей. */
    suspend fun getAllParts(): List<Part> = partDao.getAll()

    suspend fun saveRecord(
        record: CarRecord,
        addedPhotos: List<Photo>,
        removedPhotos: List<Photo>,
        parts: List<Part>,
        removedParts: List<Part>,
        codes: List<CodeDraft>? = null,
        attachments: List<Attachment>? = null,
        removedAttachments: List<Attachment> = emptyList(),
        kits: Map<String, List<KitPart>> = emptyMap(),
        resolvedComplaints: Set<String>? = null,
    ) {
        db.withTransaction {
            recordDao.upsert(record.copy(updatedAt = now()))
            // жалобы, которые решила эта запись
            if (resolvedComplaints != null) {
                val t = now()
                complaintDao.getByRecord(record.id).filter { it.id !in resolvedComplaints }.forEach {
                    complaintDao.upsert(it.copy(resolved = false, resolvedRecordId = null, resolvedDate = null, updatedAt = t))
                }
                resolvedComplaints.forEach { cid ->
                    complaintDao.get(cid)?.let {
                        complaintDao.upsert(it.copy(resolved = true, resolvedRecordId = record.id, resolvedDate = record.date, updatedAt = t))
                    }
                }
            }
            if (addedPhotos.isNotEmpty()) photoDao.upsertAll(addedPhotos)
            if (removedPhotos.isNotEmpty()) photoDao.deleteAll(removedPhotos)
            if (removedParts.isNotEmpty()) partDao.deleteAll(removedParts)
            tomb(TombKind.PHOTO, removedPhotos.map { it.id })
            tomb(TombKind.PART, removedParts.map { it.id })
            tomb(TombKind.ATTACHMENT, removedAttachments.map { it.id })
            if (parts.isNotEmpty()) partDao.upsertAll(parts.map { it.copy(recordId = record.id, updatedAt = now()) })
            if (removedAttachments.isNotEmpty()) attachmentDao.deleteAll(removedAttachments)
            if (!attachments.isNullOrEmpty()) attachmentDao.upsertAll(attachments.map { it.copy(ownerId = record.id) })

            // коды ошибок + справочник
            if (codes != null) {
                val keep = codes.map { it.id }.toSet()
                tomb(TombKind.CODE, codeDao.getByRecord(record.id).map { it.id }.filter { it !in keep })
                codeDao.deleteByRecord(record.id)
                codeDao.upsertAll(codes.map { RecordCode(id = it.id, recordId = record.id, code = ErrorCodes.normalize(it.code), status = it.status) })
                codes.forEach { saveCodeTexts(it.code, record.vehicleId, it.description, it.note) }
            }

            // отмечаем выполненные пункты регламента
            for (itemId in record.doneItems()) {
                val item = maintenanceDao.get(itemId) ?: continue
                val kit = kits[itemId]
                if (item.oneTime) {
                    maintenanceDao.upsert(item.copy(done = true, updatedAt = now()))
                    continue
                }
                val newer = item.lastDoneDate == null || record.date >= item.lastDoneDate
                if (newer || kit != null) {
                    maintenanceDao.upsert(
                        item.copy(
                            lastDoneDate = if (newer) record.date else item.lastDoneDate,
                            lastDoneOdometer = if (newer) record.odometer ?: item.lastDoneOdometer else item.lastDoneOdometer,
                            kitJson = if (kit != null && kit.isNotEmpty() && newer) Kits.encode(kit) else item.kitJson,
                            updatedAt = now(),
                        )
                    )
                }
            }

            // места попадают в справочник сами
            ensurePlace(record.place, Places.kindFor(record.type))
            parts.forEach { ensurePlace(it.shop, PlaceKind.SHOP) }
        }
        removedPhotos.forEach { photos.delete(it.fileName) }
        removedAttachments.forEach { files?.delete(it.fileName) }
    }

    suspend fun deleteRecord(id: String) {
        val photoFiles = photoDao.getByRecord(id).map { it.fileName }
        val att = attachmentDao.getByOwner(id)
        db.withTransaction {
            attachmentDao.deleteByOwner(id)
            complaintDao.getByRecord(id).forEach {
                complaintDao.upsert(it.copy(resolved = false, resolvedRecordId = null, resolvedDate = null, updatedAt = now()))
            }
            recordDao.delete(id)
            tomb(TombKind.RECORD, listOf(id))
        }
        photoFiles.forEach(photos::delete)
        att.forEach { files?.delete(it.fileName) }
    }

    /** Импорт записей из CSV в машину. Возвращает (добавлено, пропущено повторов). */
    suspend fun importCsv(vehicleId: String, rows: List<CsvRow>): Pair<Int, Int> {
        val (recs, dup) = CsvImport.toRecords(rows, vehicleId, recordDao.getByVehicle(vehicleId))
        db.withTransaction {
            recs.forEach { recordDao.upsert(it) }
            recs.map { it.place.trim() to Places.kindFor(it.type) }.distinctBy { it.first.lowercase() }
                .forEach { (n, k) -> ensurePlace(n, k) }
        }
        return recs.size to dup
    }

    // ---------- Жалобы к мастеру ----------
    fun observeComplaints(vehicleId: String): Flow<List<Complaint>> = complaintDao.observeByVehicle(vehicleId)
    suspend fun getOpenComplaints(vehicleId: String): List<Complaint> = complaintDao.getOpen(vehicleId)
    suspend fun getComplaintsByRecord(recordId: String): List<Complaint> = complaintDao.getByRecord(recordId)
    suspend fun saveComplaint(c: Complaint) = complaintDao.upsert(c.copy(updatedAt = now()))
    suspend fun deleteComplaint(id: String) = db.withTransaction { complaintDao.delete(id); tomb(TombKind.COMPLAINT, listOf(id)) }

    // ---------- Регламент (регулярные и разовые пункты) ----------
    fun observeMaintenance(vehicleId: String): Flow<List<MaintenanceItem>> = maintenanceDao.observeByVehicle(vehicleId)
    suspend fun getMaintenance(vehicleId: String): List<MaintenanceItem> = maintenanceDao.getByVehicle(vehicleId)
    suspend fun getAllMaintenance(): List<MaintenanceItem> = maintenanceDao.getAll()
    suspend fun saveMaintenance(item: MaintenanceItem) = maintenanceDao.upsert(item.copy(updatedAt = now()))
    suspend fun deleteMaintenance(id: String) = db.withTransaction { maintenanceDao.delete(id); tomb(TombKind.MAINTENANCE, listOf(id)) }

    suspend fun addMaintenanceTemplate(vehicle: Vehicle) {
        val existing = maintenanceDao.getByVehicle(vehicle.id).map { it.title.lowercase() }.toSet()
        maintenanceDao.upsertAll(Maintenance.template(vehicle).filter { it.title.lowercase() !in existing })
    }

    // ---------- Документы ----------
    fun observeDocuments(vehicleId: String): Flow<List<CarDocument>> = documentDao.observeByVehicle(vehicleId)
    suspend fun getAllDocuments(): List<CarDocument> = documentDao.getAll()
    suspend fun getDocument(id: String): CarDocument? = documentDao.get(id)
    suspend fun getDocumentPhotos(id: String): List<DocumentPhoto> = documentPhotoDao.getByDocument(id)

    suspend fun saveDocument(
        doc: CarDocument,
        added: List<DocumentPhoto>,
        removed: List<DocumentPhoto>,
        attachments: List<Attachment> = emptyList(),
        removedAttachments: List<Attachment> = emptyList(),
    ) {
        db.withTransaction {
            documentDao.upsert(doc.copy(updatedAt = now()))
            if (added.isNotEmpty()) documentPhotoDao.upsertAll(added)
            if (removed.isNotEmpty()) documentPhotoDao.deleteAll(removed)
            if (removedAttachments.isNotEmpty()) attachmentDao.deleteAll(removedAttachments)
            tomb(TombKind.DOC_PHOTO, removed.map { it.id })
            tomb(TombKind.ATTACHMENT, removedAttachments.map { it.id })
            if (attachments.isNotEmpty()) attachmentDao.upsertAll(attachments.map { it.copy(ownerId = doc.id) })
        }
        removed.forEach { photos.delete(it.fileName) }
        removedAttachments.forEach { files?.delete(it.fileName) }
    }

    suspend fun deleteDocument(id: String) {
        val photoFiles = documentPhotoDao.getByDocument(id).map { it.fileName }
        val att = attachmentDao.getByOwner(id)
        db.withTransaction {
            attachmentDao.deleteByOwner(id)
            documentDao.delete(id)
            tomb(TombKind.DOCUMENT, listOf(id))
        }
        photoFiles.forEach(photos::delete)
        att.forEach { files?.delete(it.fileName) }
    }

    // ---------- Шины ----------
    fun observeTires(vehicleId: String): Flow<List<TireSet>> = tireDao.observeByVehicle(vehicleId)
    suspend fun saveTire(t: TireSet) = tireDao.upsert(t.copy(updatedAt = now()))
    suspend fun deleteTire(id: String) = db.withTransaction { tireDao.delete(id); tomb(TombKind.TIRE, listOf(id)) }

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

    // ---------- Справочник мест ----------
    fun observePlaces(): Flow<List<Place>> = placeDao.observeAll()
    suspend fun getPlaces(): List<Place> = placeDao.getAll()

    /** Сколько раз место встречается в записях и запчастях (по названию, без учёта регистра). */
    suspend fun placeUsage(): Map<String, Int> {
        val m = HashMap<String, Int>()
        (placeDao.usedInRecords() + placeDao.usedInParts()).forEach { u ->
            val k = u.name.trim().lowercase()
            m[k] = (m[k] ?: 0) + u.cnt
        }
        return m
    }

    private suspend fun ensurePlace(name: String, kind: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        if (placeDao.getAll().any { it.name.equals(n, ignoreCase = true) }) return
        placeDao.upsert(Place(name = n, kind = kind))
    }

    /** Добавляет в справочник все места, которые уже встречаются в истории. */
    suspend fun collectPlacesFromHistory() {
        db.withTransaction {
            val known = placeDao.getAll().map { it.name.trim().lowercase() }.toHashSet()
            val uses = placeDao.usedInRecords() + placeDao.usedInParts()
            uses.groupBy { it.name.trim() }.forEach { (name, list) ->
                if (name.isEmpty() || name.lowercase() in known) return@forEach
                val kind = list.maxBy { it.cnt }.type.let { t ->
                    when (t) {
                        RecordType.FUEL.name -> PlaceKind.FUEL
                        RecordType.PARTS.name, "PARTS" -> PlaceKind.SHOP
                        else -> PlaceKind.SERVICE
                    }
                }
                placeDao.upsert(Place(name = name, kind = kind))
                known += name.lowercase()
            }
        }
    }

    /** Сохранить место; при переименовании название меняется и во всех старых записях. */
    suspend fun savePlace(p: Place) {
        db.withTransaction {
            val old = placeDao.get(p.id)
            val t = now()
            if (old != null && old.name != p.name.trim()) {
                placeDao.renameInRecords(old.name, p.name.trim(), t)
                placeDao.renameInParts(old.name, p.name.trim(), t)
            }
            placeDao.upsert(p.copy(name = p.name.trim(), updatedAt = t))
        }
    }

    /**
     * «В мои места» с общей карты: связать точку с уже моим местом или создать новое.
     * Связь нужна, чтобы на карте показывать мои цены и визиты.
     */
    suspend fun linkMapPlace(mp: MapPlace, existing: Place?): Place {
        val p = if (existing != null) {
            existing.copy(
                mapId = mp.id, lat = mp.lat, lon = mp.lon,
                phone = existing.phone.ifBlank { mp.phone },
                address = existing.address.ifBlank { mp.address },
            )
        } else {
            Place(
                name = MapLogic.title(mp) + if (MapLogic.unnamed(mp) && mp.address.isNotBlank()) ", ${mp.address}" else "",
                kind = MapKinds.toLocalKind(mp.kind), phone = mp.phone, address = mp.address,
                mapId = mp.id, lat = mp.lat, lon = mp.lon,
            )
        }
        savePlace(p)
        return p
    }

    suspend fun deletePlace(id: String) = db.withTransaction { placeDao.delete(id); tomb(TombKind.PLACE, listOf(id)) }

    /** Объединить дубликаты: старые записи переписываются на название [keep]. */
    suspend fun mergePlaces(keep: Place, others: List<Place>) {
        db.withTransaction {
            val t = now()
            others.filter { it.id != keep.id }.forEach { o ->
                placeDao.renameInRecords(o.name, keep.name, t)
                placeDao.renameInParts(o.name, keep.name, t)
                placeDao.delete(o.id)
                tomb(TombKind.PLACE, listOf(o.id))
                if (keep.phone.isBlank() && o.phone.isNotBlank()) placeDao.upsert(keep.copy(phone = o.phone, updatedAt = t))
            }
        }
    }

    // ---------- Коды ошибок ----------
    suspend fun getCodes(recordId: String): List<RecordCode> = codeDao.getByRecord(recordId)
    fun observeAllCodes(): Flow<List<CodeWithRecord>> = codeDao.observeAllWithRecord()
    fun observeCodeNotes(): Flow<List<CodeNote>> = codeDao.observeNotes()
    suspend fun getCodeHistory(vehicleId: String): List<CodeWithRecord> = codeDao.getByVehicle(vehicleId)

    /** Описание и заметка кода для машины: общее описание для стандартных кодов, своё — для кодов марки. */
    suspend fun codeTexts(code: String, vehicleId: String): Pair<String, String> {
        val c = ErrorCodes.normalize(code)
        val own = codeDao.getNote(c, vehicleId)
        val general = if (ErrorCodes.isGeneric(c)) codeDao.getNote(c, "") else null
        val description = general?.description?.ifBlank { null } ?: own?.description.orEmpty()
        return description to own?.notes.orEmpty()
    }

    suspend fun saveCodeTexts(code: String, vehicleId: String, description: String, note: String) {
        val c = ErrorCodes.normalize(code)
        if (c.isEmpty()) return
        val t = now()
        if (ErrorCodes.isGeneric(c)) {
            if (description.isNotBlank()) {
                val g = codeDao.getNote(c, "")
                codeDao.upsertNote((g ?: CodeNote(code = c, vehicleId = "")).copy(description = description.trim(), updatedAt = t))
            }
            val own = codeDao.getNote(c, vehicleId)
            if (note.isNotBlank() || own != null) {
                codeDao.upsertNote((own ?: CodeNote(code = c, vehicleId = vehicleId)).copy(notes = note.trim(), updatedAt = t))
            }
        } else {
            val own = codeDao.getNote(c, vehicleId)
            if (description.isNotBlank() || note.isNotBlank() || own != null) {
                codeDao.upsertNote(
                    (own ?: CodeNote(code = c, vehicleId = vehicleId)).copy(description = description.trim(), notes = note.trim(), updatedAt = t)
                )
            }
        }
    }

    suspend fun saveCodeNote(n: CodeNote) = codeDao.upsertNote(n.copy(code = ErrorCodes.normalize(n.code), updatedAt = now()))
    suspend fun deleteCodeNote(id: String) = db.withTransaction { codeDao.deleteNote(id); tomb(TombKind.CODE_NOTE, listOf(id)) }

    // ---------- Обслуживание ----------
    /** Удаляет файлы, на которые больше нет ссылок (например, если форму закрыли без сохранения). */
    suspend fun cleanupOrphanPhotos() {
        val used = HashSet<String>()
        photoDao.getAll().forEach { used += it.fileName }
        documentPhotoDao.getAll().forEach { used += it.fileName }
        vehicleDao.getAll().forEach { v -> v.photoFile?.let { used += it } }
        photos.allFileNames().filter { it !in used }.forEach(photos::delete)
        photos.clearCameraCache()
        files?.let { fs ->
            val usedFiles = attachmentDao.getAll().map { it.fileName }.toHashSet()
            fs.allFileNames().filter { it !in usedFiles }.forEach(fs::delete)
        }
    }
}
