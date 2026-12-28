package com.avtojournal.ui.record

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.avtojournal.data.AppSettings
import com.avtojournal.data.Attachment
import com.avtojournal.data.AttachmentStorage
import com.avtojournal.data.CarRecord
import com.avtojournal.data.CarRepository
import com.avtojournal.data.CodeDraft
import com.avtojournal.data.CodeWithRecord
import com.avtojournal.data.ErrorCodes
import com.avtojournal.data.CheckIssue
import com.avtojournal.data.Checks
import com.avtojournal.data.FillReport
import com.avtojournal.data.FillReports
import com.avtojournal.data.Installed
import com.avtojournal.data.KitPart
import com.avtojournal.data.Kits
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.Part
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.Photo
import com.avtojournal.data.PhotoStorage
import com.avtojournal.data.Place
import com.avtojournal.data.RecordType
import com.avtojournal.data.Vehicle
import com.avtojournal.data.newId
import com.avtojournal.data.now
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.asInput
import com.avtojournal.ui.parseDouble
import com.avtojournal.ui.parseInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Где бывает гарантия на работу мастера. */
val warrantyTypes = setOf(RecordType.REPAIR, RecordType.SERVICE, RecordType.TIRES, RecordType.DIAG, RecordType.OTHER)

data class RecordForm(
    val type: RecordType = RecordType.SERVICE,
    val title: String = "",
    val date: Long = now(),
    val odometer: String = "",
    /** «Сумма», а если есть запчасти — «Работа». В валюте записи. */
    val amount: String = "",
    val liters: String = "",
    val place: String = "",
    val notes: String = "",
    val fullTank: Boolean = true,
    val fuelKind: Int = 0,
    /** "" — основная валюта. */
    val currency: String = "",
    val rate: String = "",
    val diagSystem: String = "",
    val diagTool: String = "",
    val missedPrevious: Boolean = false,
    val paymentMethod: String = "",
    /** Выбранный мастер / АЗС. Пусто — найдём по названию при сохранении. */
    val placeId: String = "",
    /** «Новый» / «Другой Саша»: завести мастера, даже если тёзка уже есть. */
    val newPlace: Boolean = false,
    val workWarrantyUntil: Long? = null,
)

/** Откуда взята дата записи: из снимка, с напечатанного чека, неизвестна (на фото её нет). */
enum class DateSource { PHOTO, RECEIPT, UNKNOWN }

class RecordEditViewModel(
    private val repo: CarRepository,
    private val photoStorage: PhotoStorage,
    val files: AttachmentStorage,
    private val settings: AppSettings,
    private val vehicleId: String,
    private val recordId: String?,
    private val copyFromId: String?,
    private val initialType: String? = null,
    private val voiceText: String? = null,
    /** Поставить со склада: «id:сколько». */
    private val fromStock: String? = null,
) : ViewModel() {
    var form by mutableStateOf(RecordForm())
    var loaded by mutableStateOf(false)
        private set
    var importing by mutableIntStateOf(0)
        private set
    var vehicle by mutableStateOf<Vehicle?>(null)
        private set
    var maintenanceItems by mutableStateOf<List<MaintenanceItem>>(emptyList())
        private set
    var doneItems by mutableStateOf<Set<String>>(emptySet())
        private set
    var places by mutableStateOf<List<Place>>(emptyList())
        private set
    var placeUsage by mutableStateOf<Map<String, Int>>(emptyMap())
        private set
    var points by mutableStateOf<List<com.avtojournal.data.MyPoint>>(emptyList())
        private set
    /** Записи всех машин — чтобы у мастера было видно, чем он занимается. */
    var allRecords by mutableStateOf<List<CarRecord>>(emptyList())
        private set
    // ---------- склад ----------
    private var garage by mutableStateOf(com.avtojournal.data.GarageSnapshot())

    /** Сколько лежит, если не считать эту запись, минус то, что в ней уже взято. */
    fun stockLeft(i: com.avtojournal.data.StockItem): Double {
        val other = garage.copy(uses = garage.uses.filter { it.recordId != id }).left(i)
        return com.avtojournal.data.GarageSnapshot.round3(other - parts.filter { it.stockId == i.id }.sumOf { it.quantity ?: 1.0 }).coerceAtLeast(0.0)
    }
    /** Что лежит и подходит этой машине. */
    fun stockForCar(): List<com.avtojournal.data.StockItem> = garage.items.filter { it.fits(vehicleId) && stockLeft(it) > 0 }
    /** Из них — о чём эта работа. */
    fun stockMatching(): List<com.avtojournal.data.StockItem> =
        com.avtojournal.data.StockLogic.matching(stockForCar(), form.title, maintenanceItems.filter { it.id in doneItems }.map { it.title })

    fun takeFromStock(i: com.avtojournal.data.StockItem, qty: Double) {
        val rate = if (form.currency.isNotBlank()) parseDouble(form.rate)?.takeIf { it > 0 } ?: 1.0 else 1.0
        // такая же деталь подставилась «как в прошлый раз» — вместо неё берём настоящую, со склада
        parts.filter { it.id in draftParts && Installed.key(it.name) == Installed.key(i.name) }.forEach { removePart(it) }
        val same = parts.firstOrNull { it.stockId == i.id }
        if (same != null) {
            val q = com.avtojournal.data.GarageSnapshot.round3((same.quantity ?: 1.0) + qty)
            savePart(same.copy(quantity = q, price = round2(i.unitCost * q / rate)))
        } else com.avtojournal.data.StockLogic.toPart(i, qty, id).let { p -> parts.add(p.copy(price = p.price?.let { round2(it / rate) })) }
    }
    val hasStockParts get() = parts.any { it.stockId.isNotBlank() }

    /** «Я сейчас у него»: где работает выбранный мастер. Сохраняется вместе с записью. */
    var herePoint by mutableStateOf<com.avtojournal.data.MyPoint?>(null)
        private set

    fun typeMaster(text: String) { form = form.copy(place = text, placeId = "", newPlace = false); herePoint = null }
    fun pickMaster(p: Place) { form = form.copy(place = p.name, placeId = p.id, newPlace = false); herePoint = null }
    fun newMaster(name: String) { form = form.copy(place = name, placeId = "", newPlace = true); herePoint = null }
    fun setHere(p: com.avtojournal.data.MyPoint) { herePoint = p }

    /** Где делали: у старой записи — место на тот день, у новой — нынешнее место мастера. */
    fun masterWhere(): String {
        herePoint?.let { return it.name }
        val o = original
        if (o != null && o.placeId == form.placeId && o.placeWhere.isNotBlank()) return points.firstOrNull { it.id == o.pointId }?.name ?: o.placeWhere
        val p = places.firstOrNull { it.id == form.placeId } ?: return ""
        return com.avtojournal.data.MyMasters.whereAt(p, points, form.date).second
    }

    /** Пробег: последний известный и оценка «сейчас» — для подстановки и предупреждения. */
    var lastOdometer by mutableIntStateOf(0)
        private set
    var prefilledOdometer by mutableStateOf<String?>(null)
        private set

    val photos = mutableStateListOf<Photo>()
    private var originalPhotos: List<Photo> = emptyList()

    /** Цены запчастей — в валюте записи. */
    val parts = mutableStateListOf<Part>()
    private var originalParts: List<Part> = emptyList()
    /** Запчасти, подставленные из набора «как в прошлый раз» и ещё не проверенные. */
    var draftParts by mutableStateOf<Set<String>>(emptySet())
        private set
    /** id запчасти → id пункта регламента, из набора которого она пришла. */
    private val partOrigin = HashMap<String, String>()

    val attachments = mutableStateListOf<Attachment>()
    private var originalAttachments: List<Attachment> = emptyList()
    /** Только что добавленный файл — сразу открываем окно описания. */
    var justAdded by mutableStateOf<Attachment?>(null)

    val codes = mutableStateListOf<CodeDraft>()

    /** Открытые жалобы машины и те, что решает эта запись. */
    var complaints by mutableStateOf<List<com.avtojournal.data.Complaint>>(emptyList())
        private set
    var resolved by mutableStateOf<Set<String>>(emptySet())
        private set
    fun toggleComplaint(id: String) { resolved = if (id in resolved) resolved - id else resolved + id }
    private var codeHistory: List<CodeWithRecord> = emptyList()

    private var history: List<CarRecord> = emptyList()
    private var odoInfo: com.avtojournal.data.OdometerInfo? = null
    private var partHistory: List<PartWithRecord> = emptyList()
    private var allPartNames: List<String> = emptyList()
    private var allBrands: List<String> = emptyList()

    private var original: CarRecord? = null
    val id = recordId ?: newId()
    val isNew get() = original == null

    init {
        viewModelScope.launch {
            vehicle = repo.getVehicle(vehicleId)
            // объём бака могли указать в паспорте прямо из формы — подхватываем
            viewModelScope.launch { repo.observeVehicle(vehicleId).collect { v -> if (v != null) vehicle = v } }
            maintenanceItems = repo.getMaintenance(vehicleId)
            history = repo.getRecords(vehicleId).filter { it.id != recordId }
            partHistory = repo.getPartsByVehicle(vehicleId).filter { it.part.recordId != recordId }
            codeHistory = repo.getCodeHistory(vehicleId).filter { it.code.recordId != recordId }
            places = repo.getPlaces()
            placeUsage = repo.placeUsage()
            points = repo.getPoints()
            allRecords = repo.observeAllRecords().first()
            garage = repo.observeGarage().first()
            val mine = if (recordId != null) repo.getComplaintsByRecord(recordId) else emptyList()
            complaints = mine + repo.getOpenComplaints(vehicleId).filter { o -> mine.none { it.id == o.id } }
            resolved = mine.map { it.id }.toSet()
            val allParts = repo.getAllParts()
            allPartNames = allParts.map { it.name.trim() }.filter { it.isNotEmpty() }
                .groupingBy { it.lowercase() }.eachCount().let { counts ->
                    allParts.map { it.name.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
                        .sortedByDescending { counts[it.lowercase()] ?: 0 }
                }
            allBrands = allParts.map { it.brand.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

            val info = repo.odometerInfo(vehicleId)
            odoInfo = info
            lastOdometer = info.lastOdometer

            val src = when {
                recordId != null -> repo.getRecord(recordId)
                copyFromId != null -> repo.getRecord(copyFromId)
                else -> null
            }
            if (src != null) {
                val isCopy = recordId == null
                if (!isCopy) original = src
                val rate = if (src.isForeign) src.rate ?: 1.0 else 1.0
                val srcParts = repo.getParts(src.id)
                val partsSumMain = srcParts.sumOf { it.price ?: 0.0 }
                val amountMain = if (srcParts.isNotEmpty() && !isCopy)
                    src.laborCost ?: (src.cost - partsSumMain).coerceAtLeast(0.0)
                else src.cost
                form = RecordForm(
                    type = src.type, title = src.title,
                    date = if (isCopy) now() else src.date,
                    odometer = if (isCopy) "" else src.odometer?.toString().orEmpty(),
                    amount = (amountMain / rate).takeIf { it > 0 }?.asInput().orEmpty(),
                    liters = src.liters?.asInput().orEmpty(),
                    place = src.place,
                    placeId = src.placeId,
                    workWarrantyUntil = if (isCopy) null else src.workWarrantyUntil,
                    notes = if (isCopy) "" else src.notes,
                    fullTank = src.fullTank,
                    fuelKind = src.fuelKind,
                    currency = if (src.isForeign) src.currency else "",
                    rate = if (src.isForeign) (src.rate ?: 1.0).asInput() else "",
                    diagSystem = src.diagSystem,
                    diagTool = src.diagTool,
                    missedPrevious = if (isCopy) false else src.missedPrevious,
                    paymentMethod = src.paymentMethod,
                )
                if (!isCopy) {
                    originalPhotos = repo.getPhotos(src.id)
                    photos.addAll(originalPhotos)
                    originalParts = srcParts
                    parts.addAll(srcParts.map { it.copy(price = it.price?.let { p -> p / rate }) })
                    originalAttachments = repo.getAttachments(src.id)
                    attachments.addAll(originalAttachments)
                    doneItems = src.doneItems()
                    repo.getCodes(src.id).forEach { c ->
                        val (d, n) = repo.codeTexts(c.code, vehicleId)
                        codes.add(CodeDraft(code = c.code, status = c.status, description = d, note = n, id = c.id))
                    }
                }
            } else {
                // новая запись: тип из окна «+», для заправки — вид топлива последней заправки
                initialType?.let { t -> RecordType.entries.firstOrNull { it.name == t } }?.let { form = form.copy(type = it) }
                history.firstOrNull { it.type == RecordType.FUEL }?.let { form = form.copy(fuelKind = it.fuelKind) }
            }
            if (original == null && info.hasData) {
                val est = info.estimate().toString()
                prefilledOdometer = est
                form = form.copy(odometer = est)
            }
            fromStock?.let { s ->
                val item = garage.items.firstOrNull { it.id == s.substringBefore(':') } ?: return@let
                form = form.copy(title = item.name)
                takeFromStock(item, (s.substringAfter(':').toDoubleOrNull() ?: 1.0).coerceAtMost(garage.left(item)))
            }
            autoDate = form.date
            loaded = true
            voiceText?.let { applyVoice(it) }
        }
    }

    // ---------- голос и фото ----------
    /** Поля, заполненные из речи или с фото — подсвечиваются. */
    var filled by mutableStateOf<Set<String>>(emptySet())
        private set
    var heard by mutableStateOf<String?>(null)
        private set

    fun applyVoice(text: String) {
        val r = com.avtojournal.data.VoiceParser.parse(text, places.map { it.name }, vehicle?.isBiFuel == true, lastOdometer)
        heard = text
        val keys = HashSet<String>()
        var f = form
        r.type?.let { f = f.copy(type = it) }
        r.amount?.let { f = f.copy(amount = it.asInput()); keys += "amount" }
        r.odometer?.let { f = f.copy(odometer = it.toString()); keys += "odometer" }
        r.liters?.let { f = f.copy(liters = it.asInput()); keys += "liters" }
        r.place?.let { f = f.copy(place = it, placeId = "", newPlace = false); keys += "place" }
        r.fuelKind?.let { f = f.copy(fuelKind = it) }
        r.fullTank?.let { f = f.copy(fullTank = it) }
        r.title?.let { f = f.copy(title = it); keys += "title" }
        form = f
        r.currency?.let { if (it.isNotBlank()) setCurrency(it) else if (form.currency.isNotBlank()) setCurrency("") }
        filled = keys
        if (r.odometer != null) prefilledOdometer = null
    }

    /** Дата, которую поставило само приложение. Человек поменял её — больше не трогаем. */
    private var autoDate by mutableStateOf(0L)
    private var dateSource by mutableStateOf<DateSource?>(null)
    /** Откуда дата в «Когда»; null — поставлена как обычно или человек поменял её сам. */
    val dateNote: DateSource? get() = dateSource.takeIf { form.date == autoDate }
    /** Фото старое — пробег на тот день знает только человек. */
    var askOdometer by mutableStateOf(false)
        private set

    /** Пробег меньше последнего. Для записи задним числом это нормально. */
    fun odometerTooLow(odo: Int?): Boolean =
        isNew && odo != null && lastOdometer > 0 && odo < lastOdometer && form.date >= (odoInfo?.lastDate ?: 0L) - com.avtojournal.data.DAY_MS

    private fun applyPhotoDate(taken: Long?, source: DateSource = DateSource.PHOTO) {
        if (!isNew || form.date != autoDate) return
        if (taken == null) { if (dateSource == null) dateSource = DateSource.UNKNOWN; return }
        autoDate = taken
        dateSource = source
        form = form.copy(date = taken)
        if (com.avtojournal.data.PhotoDate.isElsewhere(taken)) { stationOff = true; dropStation() }
        if (com.avtojournal.data.PhotoDate.isOld(taken)) {
            askOdometer = true
            if (prefilledOdometer != null && form.odometer == prefilledOdometer) form = form.copy(odometer = "")
            prefilledOdometer = null
        }
    }

    /** Фото одометра / колонки / чека (камера или галерея): распознать цифры, подставить и приложить фото к записи. */
    fun applyScan(uri: Uri, kind: String, ctx: android.content.Context, fromGallery: Boolean = false, onMessage: (String) -> Unit) = viewModelScope.launch {
        // Android мог закрыть приложение, пока открыта камера или галерея: ждём, пока форма загрузится заново
        androidx.compose.runtime.snapshotFlow { loaded }.first { it }
        if (kind != "odometer") form = form.copy(type = RecordType.FUEL)
        if (fromGallery) applyPhotoDate(photoStorage.takenAt(uri))
        val text = com.avtojournal.input.Ocr.read(ctx, uri)
        photoStorage.importFromUri(uri)?.let { photos.add(Photo(recordId = id, fileName = it)) }
        if (text.isNullOrBlank()) {
            onMessage(if (fromGallery) "Цифры не распознаны — впишите вручную. Фото приложено к записи." else "Не удалось распознать. Проверьте, что установлены сервисы Google Play, и снимите ближе.")
            return@launch
        }
        if (kind == "odometer") {
            val odo = com.avtojournal.data.ScanParser.odometer(
                text, if (form.date < (odoInfo?.lastDate ?: 0L)) com.avtojournal.data.PhotoDate.odometerBefore(history, form.date) else lastOdometer,
            )
            if (odo != null) {
                form = form.copy(odometer = odo.toString()); filled = filled + "odometer"; prefilledOdometer = null
                onMessage("Пробег с фото: ${Fmt.number(odo)} — проверьте")
            } else onMessage("Пробег на фото не найден — впишите вручную")
        } else {
            val r = com.avtojournal.data.ScanParser.fuel(text, lastFuelPrice(), vehicle?.tankVolume)
            // на чеке напечатано, когда заправились, — это точнее даты снимка; только что купленное не трогаем
            com.avtojournal.data.ScanParser.receiptDate(text)?.let {
                if (dateSource != null || com.avtojournal.data.PhotoDate.isElsewhere(it)) applyPhotoDate(it, DateSource.RECEIPT)
            }
            var f = form
            val keys = HashSet<String>()
            r.liters?.let { f = f.copy(liters = it.asInput()); keys += "liters" }
            r.sum?.let { f = f.copy(amount = it.asInput()); keys += "amount" }
            form = f
            filled = filled + keys
            onMessage(
                if (keys.isEmpty()) "Цифры не распознаны — впишите вручную. Фото приложено к записи."
                else "С фото: " + listOfNotNull(r.liters?.let { "${Fmt.decimal(it)} л" }, r.sum?.let { Fmt.decimal(it) }).joinToString(", ") + " — проверьте"
            )
        }
    }

    // ---------- фото ----------
    fun addPhotos(uris: List<Uri>) = viewModelScope.launch {
        importing += uris.size
        for (u in uris) {
            photoStorage.importFromUri(u)?.let { photos.add(Photo(recordId = id, fileName = it)) }
            importing--
        }
    }

    fun removePhoto(p: Photo) {
        photos.remove(p)
        if (originalPhotos.none { it.id == p.id }) photoStorage.delete(p.fileName)
    }

    fun file(p: Photo) = photoStorage.file(p.fileName)

    // ---------- файлы ----------
    fun addFiles(uris: List<Uri>) = viewModelScope.launch {
        importing += uris.size
        var last: Attachment? = null
        for (u in uris) {
            files.importFromUri(u, id)?.let { attachments.add(it); last = it }
            importing--
        }
        if (uris.size == 1) justAdded = last
    }

    fun saveAttachment(a: Attachment) {
        val i = attachments.indexOfFirst { it.id == a.id }
        if (i >= 0) attachments[i] = a
    }

    fun removeAttachment(a: Attachment) {
        attachments.removeAll { it.id == a.id }
        if (originalAttachments.none { it.id == a.id }) files.delete(a.fileName)
    }

    // ---------- запчасти ----------
    fun savePart(edited: Part) {
        val i = parts.indexOfFirst { it.id == edited.id }
        var p = edited
        // со склада нельзя взять больше, чем лежит; поменяли количество — пересчитываем цену
        val stock = garage.items.firstOrNull { it.id == p.stockId }
        if (stock != null && i >= 0) {
            val was = parts[i]
            val max = com.avtojournal.data.GarageSnapshot.round3(stockLeft(stock) + (was.quantity ?: 1.0))
            val q = (p.quantity ?: 1.0).coerceAtMost(max)
            val rate = if (form.currency.isNotBlank()) parseDouble(form.rate)?.takeIf { it > 0 } ?: 1.0 else 1.0
            p = p.copy(quantity = q, price = if (p.price == was.price && q != (was.quantity ?: 1.0)) round2(stock.unitCost * q / rate) else p.price)
        }
        if (i >= 0) parts[i] = p else parts.add(p.copy(recordId = id))
        draftParts = draftParts - p.id
    }

    fun removePart(p: Part) {
        parts.removeAll { it.id == p.id }
        draftParts = draftParts - p.id
        partOrigin.remove(p.id)
    }

    val partsTotal: Double get() = parts.sumOf { it.price ?: 0.0 }
    val total: Double get() = (parseDouble(form.amount) ?: 0.0) + (if (parts.isEmpty()) 0.0 else partsTotal)

    fun partNameSuggestions(): List<String> = allPartNames
    fun brandSuggestions(): List<String> = allBrands

    /** Подсказки магазинов: справочник + история. */
    fun knownShops(): List<String> =
        (places.filter { it.kind == com.avtojournal.data.PlaceKind.SHOP }.map { it.name } +
            partHistory.map { it.part.shop }).filter { it.isNotBlank() }.distinctBy { it.lowercase() }

    /** Последние покупки такой же запчасти. */
    fun partPriceHistory(name: String): List<PartWithRecord> {
        val n = Installed.key(name)
        if (n.length < 3) return emptyList()
        return partHistory.filter { Installed.key(it.part.name) == n }.take(3)
    }

    /** Если такая же запчасть была куплена недавно и гарантия ещё действует. */
    fun warrantyFor(name: String): PartWithRecord? = Installed.underWarranty(partHistory, name, form.date)

    /** Прошлые такие же работы — для сравнения цены. */
    fun priceHistory(): List<CarRecord> {
        val t = form.title.trim().lowercase()
        if (t.length < 3 || form.type == RecordType.FUEL) return emptyList()
        return history.filter { it.type == form.type && it.title.trim().lowercase() == t && it.cost > 0 }.take(3)
    }

    /** Названия, которые уже вводили для этого типа записи. */
    fun titleHistory(): List<String> = history.filter { it.type == form.type }.map { it.title }

    /** Последняя цена такой же работы — для подсказки при наборе. */
    fun lastCostFor(title: String): Double? =
        history.firstOrNull { it.title.trim().equals(title.trim(), ignoreCase = true) && it.cost > 0 }?.cost

    // ---------- АЗС по геолокации ----------
    var nearStation by mutableStateOf<Pair<com.avtojournal.data.MapPlace, Int>?>(null)
    private var stationChecked = false
    /** Фото снято раньше и в другом месте: АЗС рядом с телефоном не подставляем. */
    var stationOff by mutableStateOf(false)
        private set

    /** Новая заправка: ближайшая АЗС до 300 м подставляется сама и связывается с картой (там появится ваша цена). */
    fun detectStation(lat: Double, lon: Double) {
        if (stationOff || stationChecked || !isNew || form.type != RecordType.FUEL) return
        stationChecked = true
        viewModelScope.launch {
            val found = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.avtojournal.data.MapApi().nearby(lat, lon, 0.3, listOf("fuel"))
                }
            }.getOrNull().orEmpty()
            val best = found.map { it to com.avtojournal.data.MapLogic.distanceM(lat, lon, it.lat, it.lon).toInt() }
                .filter { it.second <= 300 }.minByOrNull { it.second } ?: return@launch
            if (stationOff) return@launch
            nearStation = best
            if (form.place.isBlank()) useStation(best.first)
        }
    }

    fun useStation(mp: com.avtojournal.data.MapPlace) {
        viewModelScope.launch {
            val existing = com.avtojournal.data.MapLogic.linkedPlace(mp, places)
                ?: places.firstOrNull { it.name.equals(com.avtojournal.data.MapLogic.title(mp), ignoreCase = true) }
            val p = if (existing?.mapId == mp.id) existing else repo.linkMapPlace(mp, existing)
            places = places.filter { it.id != p.id } + p
            if (stationOff) return@launch
            form = form.copy(place = p.name, placeId = p.id)
        }
    }

    fun dropStation() {
        val st = nearStation ?: return
        nearStation = null
        if (form.place.isNotBlank() && places.any { it.mapId == st.first.id && it.name == form.place }) form = form.copy(place = "", placeId = "")
    }

    fun lastFuelPrice(): Double? {
        val f = history.firstOrNull { it.type == RecordType.FUEL && it.fuelKind == form.fuelKind && (it.liters ?: 0.0) > 0 && it.cost > 0 }
            ?: return null
        return f.cost / (f.liters ?: return null)
    }

    // ---------- валюта ----------
    fun setCurrency(code: String) {
        val rate = if (code.isBlank()) "" else settings.lastRate(code)?.asInput().orEmpty()
        form = form.copy(currency = code, rate = rate)
    }

    // ---------- регламент и наборы ----------
    fun toggleItem(itemId: String) {
        if (itemId in doneItems) {
            doneItems = doneItems - itemId
            // убираем нетронутые запчасти из набора этого пункта
            val remove = parts.filter { it.id in draftParts && partOrigin[it.id] == itemId }
            remove.forEach { removePart(it) }
        } else {
            doneItems = doneItems + itemId
            val item = maintenanceItems.firstOrNull { it.id == itemId } ?: return
            val kit = Kits.decode(item.kitJson)
            val have = parts.map { Installed.key(it.name) }.toSet()
            val add = kit.filter { Installed.key(it.name) !in have }.map { Kits.toPart(it, id) }
            val rate = if (form.currency.isNotBlank()) parseDouble(form.rate) ?: 1.0 else 1.0
            add.forEach { p ->
                parts.add(p.copy(price = p.price?.let { it / rate }))
                partOrigin[p.id] = itemId
            }
            draftParts = draftParts + add.map { it.id }
        }
    }

    // ---------- коды ошибок ----------
    suspend fun lookupCode(code: String): Pair<String, String> = repo.codeTexts(code, vehicleId)

    /** «Встречался 2 раза · первый 14.11.2026». */
    fun codeHistoryText(code: String): String? {
        val c = ErrorCodes.normalize(code)
        val list = codeHistory.filter { it.code.code == c }
        if (list.isEmpty()) return null
        return "Раньше встречался: ${list.size} раз · первый ${Fmt.date(list.minOf { it.recordDate })}"
    }

    fun saveCode(d: CodeDraft) {
        val norm = d.copy(code = ErrorCodes.normalize(d.code))
        val i = codes.indexOfFirst { it.id == d.id }
        if (i >= 0) codes[i] = norm else codes.add(norm)
    }

    fun removeCode(d: CodeDraft) { codes.removeAll { it.id == d.id } }

    // ---------- сохранение ----------
    val canSave get() = loaded && importing == 0
    private var saving = false

    /** Подозрительные цифры — показываем перед сохранением. */
    fun checks(): List<CheckIssue> {
        val f = form
        val info = odoInfo ?: return emptyList()
        val foreign = f.currency.isNotBlank()
        val rate = if (foreign) parseDouble(f.rate)?.takeIf { it > 0 } ?: 1.0 else 1.0
        return Checks.record(
            type = f.type, date = f.date, odometer = parseInt(f.odometer),
            liters = parseDouble(f.liters), cost = total * rate, fuelKind = f.fuelKind,
            isNew = isNew, info = info, history = history, tankVolume = vehicle?.tankVolume,
            fmt = { Fmt.number(it) }, money = { Fmt.money2(it, settings.currency.value) },
        )
    }

    fun save(onDone: (FillReport?) -> Unit) = viewModelScope.launch {
        if (saving) return@launch
        saving = true
        val f = form
        // мастер: выбранный, новый или найденный по имени; «Я сейчас у него» — отмечаем, где он работает
        val placeKind = com.avtojournal.data.Places.kindFor(f.type)
        val placeId = when {
            f.place.isBlank() -> ""
            f.placeId.isNotBlank() -> f.placeId
            else -> repo.placeIdFor(f.place, placeKind, another = f.newPlace)
        }
        val here = herePoint
        if (here != null && placeId.isNotBlank()) repo.movePlace(placeId, here)
        val base = original ?: CarRecord(id = id, vehicleId = vehicleId, type = f.type, title = "", date = f.date)
        val isFuel = f.type == RecordType.FUEL
        val foreign = f.currency.isNotBlank()
        val rate = if (foreign) parseDouble(f.rate)?.takeIf { it > 0 } ?: 1.0 else 1.0
        val hasParts = parts.isNotEmpty() && !isFuel
        val amount = parseDouble(f.amount) ?: 0.0
        val totalOriginal = amount + if (hasParts) partsTotal else 0.0
        if (foreign) settings.setLastRate(f.currency, rate)

        val doneRegular = doneItems.filter { idd -> maintenanceItems.any { it.id == idd && !it.oneTime } }
        val record = base.copy(
            type = f.type,
            title = f.title.trim().ifBlank { f.type.title },
            date = f.date,
            odometer = parseInt(f.odometer),
            cost = round2(totalOriginal * rate),
            laborCost = if (hasParts) round2(amount * rate) else null,
            currency = if (foreign) f.currency else "",
            amountOriginal = if (foreign) totalOriginal else null,
            rate = if (foreign) rate else null,
            liters = if (isFuel || f.type == RecordType.OIL) parseDouble(f.liters) else null,
            place = f.place.trim(),
            placeId = placeId,
            pointId = if (here != null) here.id else base.pointId,
            placeWhere = if (here != null) here.name else base.placeWhere,
            workWarrantyUntil = if (f.type in warrantyTypes) f.workWarrantyUntil else null,
            notes = f.notes.trim(),
            fullTank = if (isFuel) f.fullTank else true,
            fuelKind = if (isFuel) f.fuelKind else 0,
            doneItemIds = if (isFuel) "" else doneItems.joinToString(","),
            diagSystem = if (f.type == RecordType.DIAG) f.diagSystem.trim() else "",
            diagTool = if (f.type == RecordType.DIAG) f.diagTool.trim() else "",
            missedPrevious = isFuel && f.missedPrevious,
            paymentMethod = f.paymentMethod,
        )
        val savedParts = if (isFuel) emptyList() else parts.map { it.copy(price = it.price?.let { p -> round2(p * rate) }) }
        val kits = HashMap<String, List<KitPart>>()
        doneRegular.forEach { itemId ->
            val own = savedParts.filter { partOrigin[it.id] == itemId }
            val free = if (doneRegular.size == 1) savedParts.filter { it.id !in partOrigin } else emptyList()
            val kit = (own + free).map { Kits.fromPart(it) }
            if (kit.isNotEmpty()) kits[itemId] = kit
        }
        val addedPhotos = photos.filter { p -> originalPhotos.none { it.id == p.id } }
        val removedPhotos = originalPhotos.filter { p -> photos.none { it.id == p.id } }
        val removedParts = originalParts.filter { p -> savedParts.none { it.id == p.id } }
        val removedAtt = originalAttachments.filter { a -> attachments.none { it.id == a.id } }
        repo.saveRecord(
            record, addedPhotos, removedPhotos, savedParts, removedParts,
            codes = if (f.type == RecordType.DIAG || codes.isNotEmpty() || original != null) codes.toList() else null,
            attachments = attachments.toList(),
            removedAttachments = removedAtt,
            kits = kits,
            resolvedComplaints = resolved,
        )
        onDone(if (isFuel) FillReports.build(repo.getRecords(vehicleId), record) else null)
    }

    private fun round2(v: Double) = Math.round(v * 100) / 100.0

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        if (recordId != null) repo.deleteRecord(recordId)
        onDone()
    }
}
