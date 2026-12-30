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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Где бывает гарантия на работу мастера. */
val warrantyTypes = setOf(RecordType.REPAIR, RecordType.SERVICE, RecordType.TIRES, RecordType.DIAG, RecordType.OTHER)

@kotlinx.serialization.Serializable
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

/** Простая покупка (V39): всё о детали, кроме названия, цены и магазина — они в [RecordForm]. */
@kotlinx.serialization.Serializable
data class BuyForm(val qty: String = "1", val brand: String = "", val number: String = "", val warrantyUntil: Long? = null)

/** Всё, что вписано в форму (V41): сравнить «меняли ли что-то» и сохранить черновик. Новое поле формы — добавить сюда. */
@kotlinx.serialization.Serializable
data class RecordState(
    val form: RecordForm = RecordForm(),
    val doneItems: Set<String> = emptySet(),
    val resolved: Set<String> = emptySet(),
    val photos: List<Photo> = emptyList(),
    val parts: List<Part> = emptyList(),
    val draftParts: Set<String> = emptySet(),
    val partOrigin: Map<String, String> = emptyMap(),
    val attachments: List<Attachment> = emptyList(),
    val codes: List<CodeDraft> = emptyList(),
    val simple: Boolean = false,
    val many: Boolean = false,
    val titleAuto: Boolean = true,
    val buy: BuyForm = BuyForm(),
    val buyPart: Part? = null,
    val dest: Dest = Dest.CAR,
    val mixed: Set<String> = emptySet(),
    val stockPlace: String = "",
    val returnUntil: Long? = null,
    val here: com.avtojournal.data.MyPoint? = null,
    val startInGarage: Boolean = false,
    /** Деталь в открытом окне, ещё не добавленная кнопкой «Готово». */
    val typed: Part? = null,
)

private val stateJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Куда детали покупки (V40). */
enum class Dest(val title: String) { CAR("На машину"), GARAGE("В гараж"), MIX("По-разному") }

class RecordEditViewModel(
    private val repo: CarRepository,
    private val photoStorage: PhotoStorage,
    val files: AttachmentStorage,
    private val settings: AppSettings,
    private val vehicleId: String,
    private val recordId: String?,
    private val copyFromId: String?,
    private val initialType: String? = null,
    /** Поставить со склада: «id:сколько». */
    private val fromStock: String? = null,
    /** «＋» → Покупка → «В гараж, на склад». */
    garageFirst: Boolean = false,
    /** id новой записи: экран помнит его, даже если Android закрыл приложение, пока открыта камера. */
    formId: String = newId(),
    private val drafts: com.avtojournal.data.DraftStore? = null,
) : ViewModel() {
    var startInGarage by mutableStateOf(garageFirst)
        private set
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

    /** Пробег: последний известный — для подсказки под полем и предупреждения. */
    var lastOdometer by mutableIntStateOf(0)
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
    val id = recordId ?: formId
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
            // пробег не подставляем: записываем только то, что человек увидел на приборе (V42)
            fromStock?.let { s ->
                val item = garage.items.firstOrNull { it.id == s.substringBefore(':') } ?: return@let
                form = form.copy(title = item.name)
                takeFromStock(item, (s.substringAfter(':').toDoubleOrNull() ?: 1.0).coerceAtMost(garage.left(item)))
            }
            choosePurchaseForm()
            initial = snapshot()
            drafts?.get(id)?.takeIf { it.vehicleId == vehicleId }?.let { d ->
                runCatching { stateJson.decodeFromString(RecordState.serializer(), d.state) }.getOrNull()?.let { restore(it); resumed = true }
            }
            loaded = true
            // запоминаем набранное, пока человек пишет
            androidx.compose.runtime.snapshotFlow { snapshot() }.collectLatest { kotlinx.coroutines.delay(400); keepDraft() }
        }
    }

    // ---------- набранное не теряется (V41) ----------
    /** Форма, какой её открыли. */
    private var initial by mutableStateOf<RecordState?>(null)
    /** Сохранили или отказались — черновик больше не нужен. */
    private var finished by mutableStateOf(false)
    /** Форма открыта из черновика. */
    var resumed by mutableStateOf(false)
        private set
    /** Что сейчас вписано в окне детали и с чего оно началось. */
    private var typedPart by mutableStateOf<Part?>(null)
    private var typedStart: Part? = null

    /** Окно детали сообщает, что в нём вписано; первое сообщение — исходное состояние. */
    fun typing(p: Part) {
        if (typedStart?.id != p.id) typedStart = p
        typedPart = p
    }
    private fun typedNow(): Part? = typedPart?.takeIf { editPart?.id == it.id && it != typedStart }

    private fun snapshot() = RecordState(
        form, doneItems, resolved, photos.toList(), parts.toList(), draftParts, partOrigin.toMap(), attachments.toList(), codes.toList(),
        simple, many, titleAuto, buy, buyPart, dest, mixed, stockPlace, returnUntil, herePoint, startInGarage, typedNow(),
    )

    private fun restore(s: RecordState) {
        form = s.form; doneItems = s.doneItems; resolved = s.resolved
        photos.clear(); photos.addAll(s.photos.filter { photoStorage.file(it.fileName).exists() })
        parts.clear(); parts.addAll(s.parts); draftParts = s.draftParts
        partOrigin.clear(); partOrigin.putAll(s.partOrigin)
        attachments.clear(); attachments.addAll(s.attachments.filter { files.file(it.fileName).exists() })
        codes.clear(); codes.addAll(s.codes)
        simple = s.simple; many = s.many; titleAuto = s.titleAuto; buy = s.buy; buyPart = s.buyPart
        dest = s.dest; mixed = s.mixed; stockPlace = s.stockPlace; returnUntil = s.returnUntil
        herePoint = s.here; startInGarage = s.startInGarage
        s.typed?.let { t ->
            // окно детали откроется снова с вписанным; «не изменено» для него — то, что было до набора
            typedStart = parts.firstOrNull { it.id == t.id } ?: Part(id = t.id, recordId = id, name = "")
            typedPart = t; editPart = t
        }
    }

    /** Есть что терять. */
    val dirty: Boolean get() = loaded && !finished && (importing > 0 || snapshot() != initial)

    private fun newPhotoFiles() = photos.filter { p -> originalPhotos.none { it.id == p.id } }.map { it.fileName }
    private fun newFileNames() = attachments.filter { a -> originalAttachments.none { it.id == a.id } }.map { it.fileName }

    /** «Покупка: фильтр масляный, масло 5W-30» — для вопроса и карточки на Главной. */
    fun headline(): String = finalTitle().let { t ->
        if (t.isBlank() || t.equals(form.type.title, ignoreCase = true)) form.type.title
        else "${form.type.title}: " + if (t.getOrNull(1)?.isLowerCase() == true) t.replaceFirstChar { it.lowercaseChar() } else t
    }

    /** Запомнить набранное сейчас же (экран уходит с глаз). Файл маленький — пишем сразу, без очереди: черновик не вернётся после «Сохранить». */
    fun keepDraft() {
        if (!loaded || finished) return
        val store = drafts ?: return
        val s = snapshot()
        if (s == initial) { store.remove(id); return }
        runCatching {
            store.save(
                com.avtojournal.data.Draft(
                    id = id, vehicleId = vehicleId, recordId = original?.id, savedAt = now(), type = form.type.name, title = headline(),
                    amount = total, currency = form.currency, photos = photos.size, newPhotos = newPhotoFiles(), newFiles = newFileNames(),
                    state = stateJson.encodeToString(RecordState.serializer(), s),
                )
            )
        }
    }

    private fun closeDraft() { finished = true; drafts?.remove(id) }

    /** «Не сохранять»: только что снятое не нужно, готовая запись остаётся прежней. */
    fun discard() {
        val p = newPhotoFiles(); val f = newFileNames()
        closeDraft()
        p.forEach(photoStorage::delete); f.forEach(files::delete)
    }

    override fun onCleared() { keepDraft() }

    // ---------- простая покупка (V39) ----------
    /** Покупка одной детали: цена в «Сумме», остальное в [buy]; в подробной форме — null и список [parts]. */
    var simple by mutableStateOf(false)
        private set
    /** Покупка нескольких деталей (V40): магазин, дата и оплата общие, детали списком. */
    var many by mutableStateOf(false)
        private set
    /** Название составляется из деталей; false — человек назвал покупку сам. */
    var titleAuto by mutableStateOf(true)
        private set
    /** Открытое окно детали. Здесь, а не на экране: камера может пересоздать экран. */
    var editPart by mutableStateOf<Part?>(null)
    var buy by mutableStateOf(BuyForm())
    private var buyPart: Part? = null

    /** Показать простой формой, если ничего не потеряется ([com.avtojournal.data.Purchase]). */
    private fun trySimple() {
        val p = parts.singleOrNull()
        if (form.type != RecordType.PARTS || parts.size > 1 || doneItems.isNotEmpty() || resolved.isNotEmpty() || codes.isNotEmpty()) return
        if (p != null && (p.stockId.isNotBlank() || p.notes.isNotBlank())) return
        val s = com.avtojournal.data.Purchase.simple(form.title, form.place, parseDouble(form.amount) ?: 0.0, p?.name, p?.brand.orEmpty(), p?.shop.orEmpty()) ?: return
        buyPart = p
        buy = BuyForm(p?.quantity?.asInput() ?: "1", s.brand, p?.partNumber.orEmpty(), p?.warrantyUntil)
        form = form.copy(
            title = s.name, place = s.shop, placeId = if (s.shop == form.place) form.placeId else "",
            amount = if (p != null) p.price?.asInput().orEmpty() else form.amount,
        )
        parts.clear()
        simple = true
    }

    /** Какой формой показать покупку: одна деталь, список или подробная (если иначе что-то потеряется). */
    private fun choosePurchaseForm() {
        trySimple()
        if (simple || form.type != RecordType.PARTS || parts.isEmpty()) return
        if (doneItems.isNotEmpty() || resolved.isNotEmpty() || codes.isNotEmpty() || (parseDouble(form.amount) ?: 0.0) > 0 || parts.any { it.stockId.isNotBlank() }) return
        val shop = com.avtojournal.data.Purchase.commonShop(form.place, parts.map { it.shop }) ?: return
        titleAuto = com.avtojournal.data.Purchase.isAuto(form.title, parts.map { it.name })
        form = form.copy(place = shop, placeId = if (shop == form.place) form.placeId else "", amount = "")
        many = true
    }

    /** «+ Ещё деталь»: форма одной детали становится списком. Прикреплённые фото остаются у первой детали. */
    fun addMore() {
        if (simple) {
            val p = boughtPart()
            if (photos.none { it.partId == p.id }) photos.indices.forEach { photos[it] = photos[it].copy(partId = p.id) }
            parts.add(p)
            simple = false; buyPart = null; buy = BuyForm()
            form = form.copy(amount = "")
            many = true; titleAuto = true
        }
        typedPart = null; typedStart = null
        editPart = Part(recordId = id, name = "", quantity = 1.0)
    }

    /** Закрыли окно детали. Новую так и не добавили — её фото не нужны; осталась одна — снова простая форма. */
    fun closePart() {
        val p = editPart ?: return
        editPart = null; typedPart = null; typedStart = null
        if (parts.none { it.id == p.id }) photos.filter { it.partId == p.id }.forEach { removePhoto(it) }
        if (many && titleAuto && parts.size <= 1) {
            form = form.copy(title = parts.firstOrNull()?.name.orEmpty())
            many = false
            choosePurchaseForm()
            // в простой форме переключателя может не быть — невидимого «в гараж» не оставляем
            if (simple && dest != Dest.CAR) dest = if (startInGarage && isNew) Dest.GARAGE else Dest.CAR
        }
    }

    /** Фото детали; "" — чек и общие. */
    fun photosOf(partId: String): List<Photo> =
        if (partId.isNotEmpty()) photos.filter { it.partId == partId } else photos.filter { p -> parts.none { it.id == p.partId } && p.partId != editPart?.id }

    fun givePhoto(p: Photo, partId: String) {
        val i = photos.indexOfFirst { it.id == p.id }
        if (i >= 0) photos[i] = photos[i].copy(partId = partId)
    }

    private fun boughtPart(): Part = (buyPart ?: Part(recordId = id, name = "")).copy(
        name = form.title.trim().ifBlank { RecordType.PARTS.title }, brand = buy.brand.trim(), partNumber = buy.number.trim(),
        shop = form.place.trim(), price = parseDouble(form.amount), quantity = parseDouble(buy.qty)?.takeIf { it > 0 } ?: 1.0,
        warrantyUntil = buy.warrantyUntil,
    )

    /** Сменили тип: вписанное о детали переходит в запчасти и обратно. */
    fun changeType(t: RecordType) {
        if (t == form.type) return
        if (simple) {
            if (buyPart != null || buy != BuyForm()) { parts.add(boughtPart()); form = form.copy(amount = "") }
            simple = false; buyPart = null; buy = BuyForm()
        }
        if (many) { form = form.copy(title = finalTitle()); many = false }
        form = form.copy(type = t)
        choosePurchaseForm()
    }

    private fun finalTitle() = if (many && titleAuto) com.avtojournal.data.Purchase.title(parts.map { it.name }) else form.title.trim()

    // ---------- куда детали: на машину, в гараж или по-разному (V40) ----------
    var dest by mutableStateOf(if (startInGarage) Dest.GARAGE else Dest.CAR)
        private set
    private var mixed by mutableStateOf<Set<String>>(emptySet())
    /** «Где лежит» и «можно вернуть» — для всех деталей, что уходят в гараж. */
    var stockPlace by mutableStateOf("")
    var returnUntil by mutableStateOf<Long?>(null)

    fun chooseDest(d: Dest) {
        if (d == Dest.MIX && dest != Dest.MIX) mixed = if (dest == Dest.GARAGE) parts.map { it.id }.toSet() else emptySet()
        dest = d
    }
    fun togglePart(id: String) { mixed = if (id in mixed) mixed - id else mixed + id }
    fun inGarage(partId: String): Boolean = many && (dest == Dest.GARAGE || dest == Dest.MIX && partId in mixed)

    /** Сколько деталей уйдёт в гараж при сохранении. */
    val toGarage: Int get() = if (many) parts.count { inGarage(it.id) } else if (simple && dest == Dest.GARAGE) 1 else 0
    val toCar: Int get() = (if (simple) 1 else parts.size) - toGarage
    val garageSum: Double get() = if (simple) total else parts.filter { inGarage(it.id) }.sumOf { it.price ?: 0.0 }

    /** «Ещё не поставили?» — есть что убрать на склад: сохранённая покупка одной детали. */
    val canStock: Boolean get() = original?.type == RecordType.PARTS && form.type == RecordType.PARTS && !many &&
        (simple || (parts.size == 1 && parts[0].stockId.isBlank() && doneItems.isEmpty() && (parseDouble(form.amount) ?: 0.0) == 0.0))

    /** Сохранить, что вписано, и убрать деталь на склад; [onDone] — id детали. */
    fun moveToStock(onDone: (String) -> Unit) = viewModelScope.launch {
        if (saving || !canStock) return@launch
        saving = true
        persist()
        closeDraft()
        val item = repo.recordToStock(id)
        saving = false
        // переход между экранами — только в главном потоке (CLAUDE.md)
        if (item != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { onDone(item.id) }
    }

    /** Пробег для сохранения: в новой покупке поля «Пробег» нет. */
    private fun odometerToSave(): Int? = if ((simple || many) && isNew) null else parseInt(form.odometer)

    /** Пробег меньше последнего. Для записи задним числом это нормально. */
    fun odometerTooLow(odo: Int?): Boolean =
        isNew && odo != null && lastOdometer > 0 && odo < lastOdometer && form.date >= (odoInfo?.lastDate ?: 0L) - com.avtojournal.data.DAY_MS

    // ---------- фото ----------
    fun addPhotos(uris: List<Uri>, partId: String = "") = viewModelScope.launch {
        importing += uris.size
        // камера вернулась раньше, чем форма прочитала базу
        androidx.compose.runtime.snapshotFlow { loaded }.first { it }
        for (u in uris) {
            photoStorage.importFromUri(u)?.let { photos.add(Photo(recordId = id, fileName = it, partId = partId)) }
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
        androidx.compose.runtime.snapshotFlow { loaded }.first { it }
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

    /** Удалить деталь вместе с её фото. */
    fun deletePart(p: Part) {
        photos.filter { it.partId == p.id }.forEach { removePhoto(it) }
        removePart(p)
    }

    fun removePart(p: Part) {
        parts.removeAll { it.id == p.id }
        draftParts = draftParts - p.id
        partOrigin.remove(p.id)
    }

    val partsTotal: Double get() = parts.sumOf { it.price ?: 0.0 }
    val total: Double get() = (parseDouble(form.amount) ?: 0.0) + (if (parts.isEmpty()) 0.0 else partsTotal)

    /** Подсказки названия детали: свои (частые выше), потом готовые. */
    fun partHints(query: String): List<String> = com.avtojournal.data.TitleHints.find(query, allPartNames, RecordType.PARTS.name)
    /** Сколько такая деталь стоила в прошлый раз — в валюте записи. */
    fun lastPartCost(name: String): Double? {
        val n = Installed.key(name)
        val price = partHistory.firstOrNull { Installed.key(it.part.name) == n && (it.part.price ?: 0.0) > 0 }?.part?.price ?: return null
        return if (form.currency.isBlank()) price else null
    }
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

    /** Подсказки к «Что сделали» / «Что купили». У покупки свои — детали по одной, а не «Фильтр, масло, свечи». */
    fun titleHints(query: String): List<String> {
        val titles = history.filter { it.type == form.type }.map { it.title }
        val own = if (form.type == RecordType.PARTS) allPartNames + titles.filter { ',' !in it } else titles
        return com.avtojournal.data.TitleHints.find(query, own, form.type.name)
    }

    /** Последняя цена такой же работы — для подсказки при наборе. */
    fun lastCostFor(title: String): Double? =
        (if (form.type == RecordType.PARTS) lastPartCost(title) else null) ?: history.firstOrNull { it.title.trim().equals(title.trim(), ignoreCase = true) && it.cost > 0 }?.cost

    // ---------- АЗС по геолокации ----------
    var nearStation by mutableStateOf<Pair<com.avtojournal.data.MapPlace, Int>?>(null)
    private var stationChecked = false

    /** Новая заправка: ближайшая АЗС до 300 м подставляется сама и связывается с картой (там появится ваша цена). */
    fun detectStation(lat: Double, lon: Double) {
        if (stationChecked || !isNew || form.type != RecordType.FUEL) return
        stationChecked = true
        viewModelScope.launch {
            val found = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.avtojournal.data.MapApi().nearby(lat, lon, 0.3, listOf("fuel"))
                }
            }.getOrNull().orEmpty()
            val best = found.map { it to com.avtojournal.data.MapLogic.distanceM(lat, lon, it.lat, it.lon).toInt() }
                .filter { it.second <= 300 }.minByOrNull { it.second } ?: return@launch
            nearStation = best
            if (form.place.isBlank()) useStation(best.first, auto = true)
        }
    }

    fun useStation(mp: com.avtojournal.data.MapPlace, auto: Boolean = false) {
        viewModelScope.launch {
            val existing = com.avtojournal.data.MapLogic.linkedPlace(mp, places)
                ?: places.firstOrNull { it.name.equals(com.avtojournal.data.MapLogic.title(mp), ignoreCase = true) }
            val p = if (existing?.mapId == mp.id) existing else repo.linkMapPlace(mp, existing)
            places = places.filter { it.id != p.id } + p
            val clean = !dirty
            form = form.copy(place = p.name, placeId = p.id)
            // АЗС подставилась сама, человек ещё ничего не вписал — спрашивать «сохранить?» не о чем
            if (auto && clean) initial = snapshot()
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
            type = f.type, date = f.date, odometer = odometerToSave(),
            liters = parseDouble(f.liters), cost = total * rate, fuelKind = f.fuelKind,
            isNew = isNew, info = info, history = history, tankVolume = vehicle?.tankVolume,
            fmt = { Fmt.number(it) }, money = { Fmt.money2(it, settings.currency.value) },
        ) + listOfNotNull(
            maintenanceItems.firstOrNull { it.id in doneItems && !it.oneTime && it.intervalKm != null }
                ?.takeIf { odometerToSave() == null }
                ?.let { CheckIssue(com.avtojournal.data.CheckField.ODOMETER, "Пробег не вписан. Следующий срок («${it.title}») посчитаем от последнего известного пробега — напомним раньше, чем нужно.") },
        )
    }

    fun save(onDone: (FillReport?) -> Unit) = viewModelScope.launch {
        if (saving) return@launch
        saving = true
        val away = toGarage > 0
        val picked = parts.filter { inGarage(it.id) }.map { it.id }.toSet()
        val report = persist()
        closeDraft()
        if (away) repo.partsToStock(id, if (picked.isEmpty()) repo.getParts(id).map { it.id }.toSet() else picked, stockPlace, returnUntil)
        // переход между экранами — только в главном потоке (CLAUDE.md)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { onDone(report) }
    }

    private suspend fun persist(): FillReport? {
        val f = form
        val bought = if (simple) listOf(boughtPart()) else if (many) parts.map { it.copy(shop = f.place.trim()) } else parts.toList()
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
        val hasParts = bought.isNotEmpty() && !isFuel
        val amount = if (simple) 0.0 else parseDouble(f.amount) ?: 0.0
        val totalOriginal = amount + if (hasParts) bought.sumOf { it.price ?: 0.0 } else 0.0
        if (foreign) settings.setLastRate(f.currency, rate)

        val doneRegular = doneItems.filter { idd -> maintenanceItems.any { it.id == idd && !it.oneTime } }
        val record = base.copy(
            type = f.type,
            title = finalTitle().ifBlank { f.type.title },
            date = f.date,
            odometer = odometerToSave(),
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
        val savedParts = if (isFuel) emptyList() else bought.map { it.copy(price = it.price?.let { p -> round2(p * rate) }) }
        val kits = HashMap<String, List<KitPart>>()
        doneRegular.forEach { itemId ->
            val own = savedParts.filter { partOrigin[it.id] == itemId }
            val free = if (doneRegular.size == 1) savedParts.filter { it.id !in partOrigin } else emptyList()
            val kit = (own + free).map { Kits.fromPart(it) }
            if (kit.isNotEmpty()) kits[itemId] = kit
        }
        // новые и те, что отнесли к другой детали; детали нет — фото общее
        val addedPhotos = photos.map { p -> if (p.partId.isNotEmpty() && savedParts.none { it.id == p.partId }) p.copy(partId = "") else p }
            .filter { it !in originalPhotos }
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
        return if (isFuel) FillReports.build(repo.getRecords(vehicleId), record) else null
    }

    private fun round2(v: Double) = Math.round(v * 100) / 100.0

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        finished = true
        if (recordId != null) repo.deleteRecord(recordId)
        onDone()
    }
}
