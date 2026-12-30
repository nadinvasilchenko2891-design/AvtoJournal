package com.avtojournal.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Код ошибки в форме записи: код, статус, описание и заметка. */
@kotlinx.serialization.Serializable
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
    private val drafts: DraftStore? = null,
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
    private val pointDao = db.pointDao()
    private val garageDao = db.garageDao()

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
        val used = garageDao.observeUses().first().filter { it.vehicleId == id }
        db.withTransaction {
            // детали со склада остались на этой машине: на полку они не возвращаются
            if (used.isNotEmpty()) garageDao.upsertOuts(used.map { StockOut(itemId = it.stockId, kind = OutKind.CAR, quantity = it.qty, date = it.recordDate, note = v.name) })
            garageDao.getItems().filter { id in it.vehicles() }.let { list ->
                if (list.isNotEmpty()) garageDao.upsertItems(list.map { it.copy(vehicleIds = (it.vehicles() - id).joinToString(","), updatedAt = now()) })
            }
            garageDao.getEntries().filter { it.vehicleId == id }.let { list ->
                if (list.isNotEmpty()) garageDao.upsertEntries(list.map { it.copy(vehicleId = "", updatedAt = now()) })
            }
            if (attachments.isNotEmpty()) attachmentDao.deleteAll(attachments)
            complaintDao.deleteByVehicle(id)
            vehicleDao.delete(v) // всё остальное удалится каскадно
            // точка была только для этой машины — чтобы не пропала с карты, показываем для всех
            pointDao.getAll().filter { id in it.vehicles() }.forEach {
                pointDao.upsert(it.copy(vehicleIds = (it.vehicles() - id).joinToString(","), updatedAt = now()))
            }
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
            // мастер, магазин, АЗС попадают в справочник сами; запись связывается с ними по id
            val kind = Places.kindFor(record.type)
            val placeId = if (record.place.isBlank()) "" else record.placeId.ifBlank { ensurePlace(record.place, kind) }
            val was = recordDao.get(record.id)
            // сменили мастера — место прежнего к этой записи уже не относится
            val rec = if (was != null && was.placeId != placeId && was.pointId == record.pointId && was.placeWhere == record.placeWhere)
                record.copy(pointId = "", placeWhere = "") else record
            val (pointId, where) = when {
                placeId.isBlank() -> "" to ""
                rec.pointId.isNotBlank() || rec.placeWhere.isNotBlank() -> rec.pointId to rec.placeWhere
                else -> placeDao.get(placeId)?.let { MyMasters.whereAt(it, pointDao.getAll(), rec.date) } ?: ("" to "")
            }
            recordDao.upsert(rec.copy(placeId = placeId, pointId = pointId, placeWhere = where, updatedAt = now()))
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
                            lastDoneOdometer = if (newer) record.odometer ?: doneWithoutOdometer(item, record) else item.lastDoneOdometer,
                            kitJson = if (kit != null && kit.isNotEmpty() && newer) Kits.encode(kit) else item.kitJson,
                            updatedAt = now(),
                        )
                    )
                }
            }

            parts.forEach { ensurePlace(it.shop, PlaceKind.SHOP) }
        }
        removedPhotos.forEach { photos.delete(it.fileName) }
        removedAttachments.forEach { files?.delete(it.fileName) }
    }

    /**
     * Работу отметили, а пробег не вписали (поле больше не подставляется, V42). Старый lastDoneOdometer оставил бы пункт
     * «просроченным» сразу после замены — берём последний ВПИСАННЫЙ пробег на день записи: напомним чуть раньше, но не соврём.
     */
    private suspend fun doneWithoutOdometer(item: MaintenanceItem, record: CarRecord): Int? {
        if (item.intervalKm == null || (item.lastDoneDate == record.date && item.lastDoneOdometer != null)) return item.lastDoneOdometer
        val known = OdometerInfo.compute(
            vehicleDao.get(record.vehicleId)?.let { v -> if (v.createdAt > record.date) v.copy(initialOdometer = null) else v },
            recordDao.getByVehicle(record.vehicleId).filter { it.date <= record.date },
            odometerDao.getByVehicle(record.vehicleId).filter { it.date <= record.date },
        ).lastOdometer.takeIf { it > 0 }
        return listOfNotNull(known, item.lastDoneOdometer).maxOrNull()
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
        drafts?.get(id)?.let(::dropDraft)
    }

    /** Удалить черновик вместе с тем, что для него сняли. Фото готовой записи не трогаем. */
    fun dropDraft(d: Draft) {
        drafts?.remove(d.id)
        d.newPhotos.forEach(photos::delete)
        d.newFiles.forEach { files?.delete(it) }
    }

    /** Импорт записей из CSV в машину. Возвращает (добавлено, пропущено повторов). */
    suspend fun importCsv(vehicleId: String, rows: List<CsvRow>): Pair<Int, Int> {
        val (recs, dup) = CsvImport.toRecords(rows, vehicleId, recordDao.getByVehicle(vehicleId))
        db.withTransaction {
            recs.forEach { recordDao.upsert(it.copy(placeId = ensurePlace(it.place, Places.kindFor(it.type)))) }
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

    /** Одно масло в плане каждой машины: см. [Maintenance.mergeOil]. Повторный запуск ничего не меняет. */
    suspend fun mergeOilItems() {
        for (v in getVehicles()) db.withTransaction {
            val m = Maintenance.mergeOil(maintenanceDao.getByVehicle(v.id)) ?: return@withTransaction
            maintenanceDao.upsert(m.keep.copy(updatedAt = now()))
            if (m.remove.isEmpty()) return@withTransaction
            val gone = m.remove.map { it.id }.toSet()
            // записи помнят, какие пункты сделаны, — переводим отметку на оставшийся пункт, остальное в записи не трогаем
            recordDao.upsertAll(recordDao.getByVehicle(v.id).filter { r -> r.doneItems().any { it in gone } }
                .map { r -> r.copy(doneItemIds = r.doneItems().map { if (it in gone) m.keep.id else it }.distinct().joinToString(",")) })
            m.remove.forEach { deleteMaintenance(it.id) }
        }
    }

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

    /** Убрать ошибочно вписанный пробег. Надгробие — чтобы «Объединить» из старой копии его не вернуло. */
    suspend fun deleteReading(id: String) {
        odometerDao.delete(id)
        tomb(TombKind.READING, listOf(id))
    }

    suspend fun odometerInfo(vehicleId: String): OdometerInfo =
        OdometerInfo.compute(vehicleDao.get(vehicleId), recordDao.getByVehicle(vehicleId), odometerDao.getByVehicle(vehicleId))

    // ---------- Справочник мест ----------
    fun observePlaces(): Flow<List<Place>> = placeDao.observeAll()
    suspend fun getPlaces(): List<Place> = placeDao.getAll()

    /** Сколько раз место встречается: по id (записи) и по названию (запчасти, старые записи). Читать — [Places.uses]. */
    suspend fun placeUsage(): Map<String, Int> {
        val m = HashMap<String, Int>()
        (placeDao.usedInRecords() + placeDao.usedInParts()).forEach { u ->
            val k = u.placeId.ifBlank { u.name.trim().lowercase() }
            m[k] = (m[k] ?: 0) + u.cnt
        }
        return m
    }

    /** Мастер из формы записи: id готового или только что заведённого. [another] — «Другой Саша», даже если тёзка уже есть. */
    suspend fun placeIdFor(name: String, kind: String, another: Boolean): String = db.withTransaction {
        if (another) Place(name = name.trim(), kind = kind).also { placeDao.upsert(it) }.id else ensurePlace(name, kind)
    }

    /** id места с таким названием; нет такого — создаёт. */
    private suspend fun ensurePlace(name: String, kind: String): String {
        val n = name.trim()
        if (n.isEmpty()) return ""
        Places.byName(placeDao.getAll(), n, kind)?.let { return it.id }
        return Place(name = n, kind = kind).also { placeDao.upsert(it) }.id
    }

    /** Добавляет в справочник все места, которые уже встречаются в истории. */
    suspend fun collectPlacesFromHistory() {
        db.withTransaction {
            val known = placeDao.getAll().map { it.name.trim().lowercase() }.toHashSet()
            // записи с id уже связаны: удалённое из справочника место само не возвращается
            val uses = placeDao.usedInRecords().filter { it.placeId.isBlank() } + placeDao.usedInParts()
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
            // записи из старых версий и старых копий: связываем с местом по id
            val all = placeDao.getAll()
            recordDao.getAll().filter { it.placeId.isBlank() && it.place.isNotBlank() }.forEach { r ->
                Places.byName(all, r.place, Places.kindFor(r.type))?.let { placeDao.bindRecord(r.id, it.id) }
            }
        }
    }

    /** Сохранить место; при переименовании название меняется и во всех старых записях. */
    suspend fun savePlace(p: Place) {
        db.withTransaction {
            val old = placeDao.get(p.id)
            val t = now()
            if (old != null && old.name != p.name.trim()) {
                placeDao.moveRecords(p.id, p.id, p.name.trim(), t)
                // у запчастей магазин — текстом; если так зовут ещё кого-то, чужое не трогаем
                if (placeDao.getAll().none { it.id != p.id && it.name.equals(old.name, ignoreCase = true) })
                    { placeDao.renameInParts(old.name, p.name.trim(), t); garageDao.renameShop(old.name, p.name.trim(), t) }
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
                mapId = mp.id, lat = mp.lat, lon = mp.lon, pointId = "",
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
            var k = keep
            others.filter { it.id != keep.id }.forEach { o ->
                placeDao.moveRecords(o.id, keep.id, keep.name, t)
                if (!o.name.equals(keep.name, ignoreCase = true)) { placeDao.renameInParts(o.name, keep.name, t); garageDao.renameShop(o.name, keep.name, t) }
                placeDao.delete(o.id)
                tomb(TombKind.PLACE, listOf(o.id))
                k = MyMasters.absorb(k, o)
            }
            if (k != keep) placeDao.upsert(k.copy(updatedAt = t))
        }
    }

    // ---------- Мой гараж ----------
    fun observeGarage(): Flow<GarageSnapshot> =
        combine(garageDao.observeItems(), garageDao.observeOuts(), garageDao.observeUses(), garageDao.observeEntries()) { i, o, u, e -> GarageSnapshot(i, o, u, e) }
    fun observeAllTires(): Flow<List<TireSet>> = tireDao.observeAll()

    /** Положить на склад или изменить; купленное из списка «Купить» [boughtFrom] оттуда уходит. */
    suspend fun saveStock(item: StockItem, boughtFrom: String? = null) {
        val old = garageDao.getItem(item.id)
        db.withTransaction {
            garageDao.upsertItems(listOf(item.copy(updatedAt = now())))
            ensurePlace(item.shop, PlaceKind.SHOP)
            if (boughtFrom != null) { garageDao.deleteEntry(boughtFrom); tomb(TombKind.GARAGE, listOf(boughtFrom)) }
        }
        (old?.allFiles().orEmpty() - item.allFiles().toSet()).forEach(photos::delete)
    }

    /** «Ещё не поставили?» (V39): покупка одной детали целиком на склад. null — нечего убирать, см. [partsToStock]. */
    suspend fun recordToStock(recordId: String): StockItem? {
        val parts = partDao.getByRecord(recordId)
        return if (parts.size > 1) null else partsToStock(recordId, parts.map { it.id }.toSet()).singleOrNull()
    }

    /**
     * Детали покупки [partIds] переезжают из записи машины на склад гаража, каждая отдельно (V39–V40). Общая сумма та же:
     * была трата машины, стала трата гаража. Уходит всё — запись удаляется, а пробег дня покупки остаётся в истории.
     * Деталь забирает СВОИ фото и копию чека. Файлы получают новые имена: на втором телефоне удаление записи
     * или фото стирает файлы со старыми. Пустой ответ — переносить нельзя: есть работа, пункты Плана, деталь и так
     * со склада или (уходит всё) к записи прикреплён файл, а на складе хранятся только фото.
     */
    suspend fun partsToStock(recordId: String, partIds: Set<String>, location: String = "", returnUntil: Long? = null): List<StockItem> {
        val rec = recordDao.get(recordId) ?: return emptyList()
        val parts = partDao.getByRecord(recordId)
        val moving = parts.filter { it.id in partIds }
        val rest = parts - moving.toSet()
        if (rec.type != RecordType.PARTS || rec.doneItems().isNotEmpty() || moving.any { it.stockId.isNotBlank() }) return emptyList()
        if (parts.isNotEmpty() && ((rec.laborCost ?: 0.0) > 0 || moving.isEmpty())) return emptyList()
        if (rest.isEmpty() && attachmentDao.getByOwner(recordId).isNotEmpty()) return emptyList()
        val all = photoDao.getByRecord(recordId).sortedBy { it.createdAt }
        val common = all.filter { p -> parts.none { it.id == p.partId } }
        fun item(part: Part?): StockItem {
            val name = part?.name?.ifBlank { null } ?: rec.title
            val price = if (parts.size <= 1) rec.cost else part?.price ?: 0.0
            val rate = rec.rate?.takeIf { it > 0 } ?: 1.0
            val own = all.filter { part != null && it.partId == part.id }
            // деталь одна, и фото никто не делил — все они её
            val (mine, receipt) = if (parts.size <= 1 && own.isEmpty()) common to emptyList() else own to common
            return StockItem(
                name = name, brand = part?.brand.orEmpty(), partNumber = part?.partNumber.orEmpty(),
                price = price, quantity = part?.quantity?.takeIf { it > 0 } ?: 1.0, unit = PartUnits.of(name),
                shop = rec.place.ifBlank { part?.shop.orEmpty() }, boughtAt = rec.date, vehicleIds = rec.vehicleId,
                location = location.trim(), returnUntil = returnUntil,
                notes = listOf(
                    rec.notes, part?.notes.orEmpty(),
                    if (rec.isForeign) "Цена: ${Math.round(price / rate * 100) / 100.0} ${rec.currency}" else "",
                    if (rec.paymentMethod.isBlank()) "" else "Оплата: ${rec.paymentMethod}",
                ).filter { it.isNotBlank() }.joinToString("\n"),
                warrantyUntil = part?.warrantyUntil,
                receiptPhotos = receipt.mapNotNull { photos.copy(it.fileName) }.joinToString(","),
            ).withPhotos(mine.mapNotNull { photos.copy(it.fileName) })
        }
        val items = if (parts.isEmpty()) listOf(item(null)) else moving.map { item(it) }
        val gone = all.filter { p -> moving.any { it.id == p.partId } }
        db.withTransaction {
            garageDao.upsertItems(items)
            if (rest.isEmpty()) {
                rec.odometer?.let { addReading(rec.vehicleId, it, rec.date) }
                deleteRecord(recordId)
            } else {
                val cost = Math.round((rec.cost - items.sumOf { it.price }) * 100) / 100.0
                val names = parts.map { it.name }
                recordDao.upsert(
                    rec.copy(
                        title = if (Purchase.isAuto(rec.title, names)) Purchase.title(rest.map { it.name }) else rec.title,
                        cost = cost, amountOriginal = if (rec.isForeign) cost / (rec.rate?.takeIf { it > 0 } ?: 1.0) else null, updatedAt = now(),
                    )
                )
                partDao.deleteAll(moving)
                photoDao.deleteAll(gone)
                tomb(TombKind.PART, moving.map { it.id })
                tomb(TombKind.PHOTO, gone.map { it.id })
            }
        }
        if (rest.isNotEmpty()) gone.forEach { photos.delete(it.fileName) }
        return items
    }

    /** Удалить деталь совсем (вписали по ошибке): из трат она тоже исчезает. В записях машин запчасть остаётся. */
    suspend fun deleteStock(id: String) {
        val item = garageDao.getItem(id) ?: return
        db.withTransaction {
            val outs = garageDao.getOuts().filter { it.itemId == id }
            outs.forEach { garageDao.deleteOut(it.id) }
            garageDao.deleteItem(id)
            tomb(TombKind.STOCK_OUT, outs.map { it.id })
            tomb(TombKind.STOCK, listOf(id))
        }
        item.allFiles().forEach(photos::delete)
    }

    suspend fun saveStockOut(o: StockOut) = garageDao.upsertOuts(listOf(o.copy(updatedAt = now())))
    suspend fun deleteStockOut(id: String) = db.withTransaction { garageDao.deleteOut(id); tomb(TombKind.STOCK_OUT, listOf(id)) }
    suspend fun saveEntry(e: GarageEntry, boughtFrom: String? = null) = db.withTransaction {
        garageDao.upsertEntries(listOf(e.copy(title = e.title.trim(), updatedAt = now())))
        if (boughtFrom != null) { garageDao.deleteEntry(boughtFrom); tomb(TombKind.GARAGE, listOf(boughtFrom)) }
    }
    suspend fun deleteEntry(id: String) = db.withTransaction { garageDao.deleteEntry(id); tomb(TombKind.GARAGE, listOf(id)) }

    // ---------- Мои точки и мастера ----------
    fun observePoints(): Flow<List<MyPoint>> = pointDao.observeAll()
    suspend fun getPoints(): List<MyPoint> = pointDao.getAll()

    /** Сохранить точку; новое название видно и у мастеров, и в их прошлых местах. */
    suspend fun savePoint(p: MyPoint) = pointDao.upsert(p.copy(name = p.name.trim(), updatedAt = now()))

    /** Удалить точку. Мастера остаются со всей историей, в записях остаётся название места. */
    suspend fun deletePoint(id: String) = db.withTransaction {
        val point = pointDao.get(id) ?: return@withTransaction
        val t = now()
        placeDao.getAll().filter { it.pointId == id }.forEach {
            placeDao.fixWhere(it.id, id, point.name, t)
            placeDao.upsert(it.copy(pointId = "", address = it.address.ifBlank { point.name }, updatedAt = t))
        }
        pointDao.delete(id)
        tomb(TombKind.POINT, listOf(id))
    }

    /** Мастер теперь работает в точке [to] (null — пока неизвестно где). Старые записи остаются на старом месте. */
    suspend fun movePlace(placeId: String, to: MyPoint?) = db.withTransaction {
        val p = placeDao.get(placeId) ?: return@withTransaction
        if (to != null && p.pointId == to.id) return@withTransaction
        if (to != null) pointDao.upsert(to)
        val from = pointDao.get(p.pointId)
        val fromName = from?.name ?: p.address
        if (fromName.isNotBlank()) placeDao.fixWhere(p.id, from?.id.orEmpty(), fromName, now())
        placeDao.upsert(MyMasters.move(p, fromName, to, now()).copy(updatedAt = now()))
    }

    /** «Это разные люди»: выбранные записи — новому мастеру (название может быть таким же). */
    suspend fun splitPlace(from: Place, recordIds: List<String>, newName: String): Place = db.withTransaction {
        val p = Place(name = newName.trim(), kind = from.kind)
        placeDao.upsert(p)
        recordIds.chunked(500).forEach { placeDao.assignRecords(it, p.id, p.name, now()) }
        p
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
    suspend fun cleanupOrphanPhotos(olderThanMs: Long = 0) {
        val used = HashSet<String>()
        // машины больше нет — и её черновик не нужен
        drafts?.all?.value?.filter { vehicleDao.get(it.vehicleId) == null }?.forEach(::dropDraft)
        val kept = drafts?.all?.value.orEmpty()
        kept.forEach { used += it.newPhotos }
        // при запуске: камера могла только что вернуть снимок в ещё не сохранённую форму — свежее не трогаем
        val edge = now() - olderThanMs
        fun old(f: java.io.File) = olderThanMs == 0L || f.lastModified() < edge
        photoDao.getAll().forEach { used += it.fileName }
        documentPhotoDao.getAll().forEach { used += it.fileName }
        vehicleDao.getAll().forEach { v -> v.photoFile?.let { used += it } }
        garageDao.getItems().forEach { i -> used += i.allFiles() }
        photos.allFileNames().filter { it !in used && old(photos.file(it)) }.forEach(photos::delete)
        photos.clearCameraCache(olderThanMs)
        files?.let { fs ->
            val usedFiles = attachmentDao.getAll().map { it.fileName }.toHashSet()
            kept.forEach { usedFiles += it.newFiles }
            fs.allFileNames().filter { it !in usedFiles && old(fs.file(it)) }.forEach(fs::delete)
        }
    }
}
