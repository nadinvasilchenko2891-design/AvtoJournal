package com.avtojournal.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Все идентификаторы — UUID-строки. Благодаря этому данные с разных устройств
 * можно объединять (импорт/синхронизация) без конфликтов номеров.
 */
fun newId(): String = UUID.randomUUID().toString()

fun now(): Long = System.currentTimeMillis()

@Serializable
enum class RecordType(val title: String) {
    SERVICE("ТО"),
    FUEL("Заправка"),
    REPAIR("Ремонт"),
    DIAG("Диагностика"),
    /** До 4.46.0 называлась «Запчасти» — в старых таблицах CSV это слово тоже понимаем. */
    PARTS("Покупка"),
    TIRES("Шины"),
    WASH("Мойка"),
    INSURANCE("Страховка"),
    FINE("Штраф"),
    OIL("Долив масла"),
    INSPECTION("Осмотр"),
    ACCIDENT("ДТП"),
    OTHER("Прочее"),
}

@Serializable
@Entity(tableName = "vehicles")
data class Vehicle(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val brand: String = "",
    val model: String = "",
    val year: Int? = null,
    val plate: String = "",
    val vin: String = "",
    /** Основное топливо (Бензин, Дизель...). */
    val fuelType: String = "",
    val initialOdometer: Int? = null,
    val photoFile: String? = null,
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    // ---- v2 ----
    /** Второе топливо (ГБО): "Газ". Пусто — машина на одном топливе. */
    val secondFuel: String = "",
    /** Через сколько дней без новых данных спрашивать пробег. 0 — не спрашивать. */
    val odometerPromptDays: Int = 14,
    /** Расход на основном топливе без ГБО, л/100 км — для расчёта экономии. */
    val baseConsumption: Double? = null,
    // ---- v3 ----
    /** Паспорт машины: список «поле — значение» в JSON (см. PassportField). */
    val passportJson: String = "",
    // ---- v4 ----
    /** Объём бака, л — для запаса хода и проверки «залито больше бака». */
    val tankVolume: Double? = null,
) {
    val isBiFuel: Boolean get() = secondFuel.isNotBlank()
    fun fuelName(kind: Int): String =
        if (kind == 1) secondFuel.ifBlank { "Газ" } else fuelType.ifBlank { "Топливо" }
}

@Serializable
@Entity(
    tableName = "records",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("vehicleId"), Index("date")],
)
data class CarRecord(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val type: RecordType,
    val title: String,
    /** Дата и время в миллисекундах. */
    val date: Long,
    val odometer: Int? = null,
    val cost: Double = 0.0,
    /** Литры — только для заправок. */
    val liters: Double? = null,
    /** СТО / магазин / АЗС. */
    val place: String = "",
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    // ---- v2 ----
    /** Заправка до полного бака (нужно для расчёта расхода). */
    val fullTank: Boolean = true,
    /** 0 — основное топливо, 1 — второе (газ). */
    val fuelKind: Int = 0,
    /** id пунктов регламента, выполненных в этой записи, через запятую. */
    val doneItemIds: String = "",
    // ---- v3 ----
    /** Стоимость работы (в основной валюте). null — старая запись без разделения. */
    val laborCost: Double? = null,
    /** Код иностранной валюты (MDL, EUR…). Пусто — основная валюта. */
    val currency: String = "",
    /** Сумма в иностранной валюте. */
    val amountOriginal: Double? = null,
    /** Курс: сколько единиц основной валюты за 1 единицу иностранной. */
    val rate: Double? = null,
    /** Диагностика: что сканировали (двигатель, АКПП, ABS…). */
    val diagSystem: String = "",
    /** Диагностика: чем сканировали (VCDS, ELM327…). */
    val diagTool: String = "",
    // ---- v4 ----
    /** Заправка: прошлую заправку забыли записать — расход за этот участок не считаем. */
    val missedPrevious: Boolean = false,
    /** Способ оплаты: «Наличные», «Карта»… Пусто — не указан. */
    val paymentMethod: String = "",
    // ---- v9: кто делал и где ----
    /** id мастера / СТО / АЗС в справочнике ([Place]). Название — в [place]. Пусто — ещё не связано. */
    val placeId: String = "",
    /** Моя точка, где это делали. Мастер переедет — в записи останется прежняя. */
    val pointId: String = "",
    /** Название той точки или адрес на тот день (текстом: точку могут удалить). */
    val placeWhere: String = "",
    /** Гарантия на работу действует до. */
    val workWarrantyUntil: Long? = null,
) {
    val isForeign: Boolean get() = currency.isNotBlank() && amountOriginal != null
    fun doneItems(): Set<String> = doneItemIds.split(',').filter { it.isNotBlank() }.toSet()
}

@Serializable
@Entity(
    tableName = "photos",
    foreignKeys = [
        ForeignKey(
            entity = CarRecord::class,
            parentColumns = ["id"],
            childColumns = ["recordId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("recordId")],
)
data class Photo(
    @PrimaryKey val id: String = newId(),
    val recordId: String,
    /** Имя файла внутри папки фото приложения. */
    val fileName: String,
    val createdAt: Long = now(),
    // ---- v12 ----
    /** Чьё фото: id запчасти этой записи. Пусто (или запчасти уже нет) — чек и общие фото. */
    val partId: String = "",
)

@Serializable
@Entity(
    tableName = "reminders",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("vehicleId")],
)
data class Reminder(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val title: String,
    val dueDate: Long? = null,
    val dueOdometer: Int? = null,
    val done: Boolean = false,
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
)

// ======================= v2 =======================

/** Запчасть, купленная/установленная в рамках записи. */
@Serializable
@Entity(
    tableName = "parts",
    foreignKeys = [
        ForeignKey(
            entity = CarRecord::class,
            parentColumns = ["id"],
            childColumns = ["recordId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("recordId")],
)
data class Part(
    @PrimaryKey val id: String = newId(),
    val recordId: String,
    val name: String,
    /** Производитель. */
    val brand: String = "",
    /** Артикул / каталожный номер. */
    val partNumber: String = "",
    /** Магазин, где куплено. */
    val shop: String = "",
    /** Цена за всё количество. */
    val price: Double? = null,
    val quantity: Double? = null,
    val warrantyUntil: Long? = null,
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    // ---- v10 ----
    /** Взята со склада гаража ([StockItem]). Удалили запись — деталь сама снова лежит на складе. */
    val stockId: String = "",
)

/** Пункт регламента ТО: «масло — каждые 10 000 км или 12 месяцев, что раньше». */
@Serializable
@Entity(
    tableName = "maintenance_items",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("vehicleId")],
)
data class MaintenanceItem(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val title: String,
    val intervalKm: Int? = null,
    val intervalMonths: Int? = null,
    val enabled: Boolean = true,
    val lastDoneDate: Long? = null,
    val lastDoneOdometer: Int? = null,
    /** Предупреждать заранее за столько км. */
    val notifyKm: Int = 500,
    /** Предупреждать заранее за столько дней. */
    val notifyDays: Int = 7,
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    // ---- v3 ----
    /** Разовый пункт (бывшие «Напоминания»): срок по дате и/или пробегу, отмечается выполненным. */
    val oneTime: Boolean = false,
    val dueDate: Long? = null,
    val dueOdometer: Int? = null,
    val done: Boolean = false,
    /** Набор запчастей «как в прошлый раз» (JSON списка KitPart). */
    val kitJson: String = "",
)

/** Документ: страховка, техпаспорт, права... */
@Serializable
@Entity(
    tableName = "documents",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("vehicleId")],
)
data class CarDocument(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val type: String,
    val title: String = "",
    val number: String = "",
    val issueDate: Long? = null,
    val expiryDate: Long? = null,
    val notifyDays: Int = 14,
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
)

@Serializable
@Entity(
    tableName = "document_photos",
    foreignKeys = [
        ForeignKey(
            entity = CarDocument::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("documentId")],
)
data class DocumentPhoto(
    @PrimaryKey val id: String = newId(),
    val documentId: String,
    val fileName: String,
    val createdAt: Long = now(),
)

/** Комплект шин. */
@Serializable
@Entity(
    tableName = "tires",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("vehicleId")],
)
data class TireSet(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    /** SUMMER / WINTER / ALL */
    val season: String = "SUMMER",
    val brand: String = "",
    val model: String = "",
    val size: String = "",
    val dotYear: Int? = null,
    /** Где хранятся. */
    val storage: String = "",
    val treadMm: Double? = null,
    val installed: Boolean = false,
    val installedDate: Long? = null,
    val installedOdometer: Int? = null,
    /** Сколько км уже проехали на этом комплекте (без текущего сезона). */
    val kmDriven: Int = 0,
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
)

/** Отдельно введённое показание пробега (без записи о расходе). */
@Serializable
@Entity(
    tableName = "odometer_readings",
    foreignKeys = [
        ForeignKey(
            entity = Vehicle::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("vehicleId")],
)
data class OdometerReading(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val date: Long,
    val odometer: Int,
    val createdAt: Long = now(),
)

// ======================= v3 =======================

/** Справочник: СТО / мастер, магазин, АЗС. В записи — название и id (два Саши — два разных мастера). */
@Serializable
@Entity(tableName = "places")
data class Place(
    @PrimaryKey val id: String = newId(),
    val name: String,
    /** SERVICE / SHOP / FUEL */
    val kind: String = PlaceKind.SERVICE,
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
    /** Связь с точкой на общей карте (id с сервера, напр. «osm:node/123») и её координаты. */
    val mapId: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    // ---- v9 ----
    /** Моя точка, где мастер работает сейчас ([MyPoint]). Пусто — место не отмечено. */
    val pointId: String = "",
    /** Где работал раньше: список [PlaceMove] в JSON, по порядку переездов. */
    val movesJson: String = "",
)

/** Переезд мастера: работал в точке [pointId] («[name]») до [until]. */
@Serializable
data class PlaceMove(val pointId: String, val name: String, val until: Long)

/**
 * Моя точка на карте: гаражи, бокс, мойка… Видна только хозяину и на наш сервер НЕ отправляется
 * (решение владельца 26.12.2026). Хранится в базе телефона и попадает в копию, которую человек делает сам.
 */
@Serializable
@Entity(tableName = "my_points")
data class MyPoint(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val lat: Double,
    val lon: Double,
    val notes: String = "",
    /** id машин через запятую; пусто — для всех машин. */
    val vehicleIds: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
) {
    fun vehicles(): Set<String> = vehicleIds.split(',').filter { it.isNotBlank() }.toSet()
    fun visibleFor(vehicleId: String?): Boolean = vehicles().let { it.isEmpty() || vehicleId == null || vehicleId in it }
}

object PlaceKind {
    const val SERVICE = "SERVICE"
    const val SHOP = "SHOP"
    const val FUEL = "FUEL"
    val all = listOf(SERVICE, SHOP, FUEL)
    fun title(k: String) = when (k) {
        SHOP -> "Магазин"
        FUEL -> "АЗС"
        else -> "СТО / мастер"
    }
    fun plural(k: String) = when (k) {
        SHOP -> "Магазины"
        FUEL -> "АЗС"
        else -> "СТО"
    }
}

/** Прикреплённый файл (лог сканера, PDF, TXT…) к записи или документу. */
@Serializable
@Entity(tableName = "attachments", indices = [Index("ownerId")])
data class Attachment(
    @PrimaryKey val id: String = newId(),
    /** id записи или документа. */
    val ownerId: String,
    /** Имя файла во внутренней папке приложения. */
    val fileName: String,
    /** Исходное имя файла. */
    val originalName: String = "",
    val mimeType: String = "",
    val size: Long = 0,
    /** Что это: «Двигатель, до замены термостата». */
    val description: String = "",
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
) {
    val extension: String get() = originalName.substringAfterLast('.', "").uppercase().take(4)
}

/** Код ошибки, найденный в записи «Диагностика». */
@Serializable
@Entity(
    tableName = "record_codes",
    foreignKeys = [
        ForeignKey(
            entity = CarRecord::class,
            parentColumns = ["id"],
            childColumns = ["recordId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("recordId"), Index("code")],
)
data class RecordCode(
    @PrimaryKey val id: String = newId(),
    val recordId: String,
    val code: String,
    /** ACTIVE / CLEARED / PENDING */
    val status: String = CodeStatus.ACTIVE,
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
)

object CodeStatus {
    const val ACTIVE = "ACTIVE"
    const val PENDING = "PENDING"
    const val CLEARED = "CLEARED"
    val all = listOf(ACTIVE, PENDING, CLEARED)
    fun title(s: String) = when (s) {
        PENDING -> "периодический"
        CLEARED -> "удалён"
        else -> "активен"
    }
}

/**
 * Справочник кодов. vehicleId = "" — общее описание (для стандартных OBD-II кодов, одно на все машины);
 * vehicleId = id машины — описание/заметка только для этой машины.
 */
@Serializable
@Entity(tableName = "code_notes", indices = [Index("code")])
data class CodeNote(
    @PrimaryKey val id: String = newId(),
    val code: String,
    val vehicleId: String = "",
    val description: String = "",
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
)

/** Жалоба к мастеру: «стучит справа на кочках». Закрывается записью ремонта. */
@Serializable
@Entity(tableName = "complaints", indices = [Index("vehicleId")])
data class Complaint(
    @PrimaryKey val id: String = newId(),
    val vehicleId: String,
    val text: String,
    val date: Long = now(),
    val odometer: Int? = null,
    val resolved: Boolean = false,
    /** Запись, которой решили. */
    val resolvedRecordId: String? = null,
    val resolvedDate: Long? = null,
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
)

@Serializable
data class PassportField(val label: String, val value: String)

@Serializable
data class KitPart(
    val name: String,
    val brand: String = "",
    val partNumber: String = "",
    val quantity: Double? = null,
    val price: Double? = null,
    val shop: String = "",
)

// ======================= Вспомогательные =======================

/** Сводка по автомобилю для главного экрана. */
data class VehicleSummary(
    val vehicleId: String,
    val total: Double,
    val count: Int,
    val maxOdometer: Int?,
)

data class PhotoCount(
    val recordId: String,
    val cnt: Int,
)

/** Запчасть вместе с датой записи — для истории покупок. */
data class PartWithRecord(
    @Embedded val part: Part,
    val recordDate: Long,
    val recordOdometer: Int?,
    val recordTitle: String,
)

/** Код из записи вместе с данными записи — для истории кода. */
data class CodeWithRecord(
    @Embedded val code: RecordCode,
    val vehicleId: String,
    val recordDate: Long,
    val recordOdometer: Int?,
)

object TireSeason {
    const val SUMMER = "SUMMER"
    const val WINTER = "WINTER"
    const val ALL = "ALL"
    fun title(s: String) = when (s) {
        SUMMER -> "Летние"
        WINTER -> "Зимние"
        else -> "Всесезонные"
    }
}

val DocumentTypes = listOf(
    "Страховка (ОСАГО)",
    "КАСКО",
    "Зелёная карта",
    "Техпаспорт",
    "Водительские права",
    "Техосмотр",
    "Доверенность",
    "Другое",
)

/**
 * «Надгробие»: что и когда удалили. Нужно, чтобы при «Объединить» из старой копии
 * удалённое не возвращалось, а удалённое на другом телефоне — удалялось и здесь.
 */
@Serializable
@Entity(tableName = "tombstones")
data class Tombstone(
    @PrimaryKey val id: String,
    val kind: String,
    val deletedAt: Long = now(),
)

object TombKind {
    const val VEHICLE = "vehicle"
    const val RECORD = "record"
    const val PHOTO = "photo"
    const val PART = "part"
    const val MAINTENANCE = "maintenance"
    const val DOCUMENT = "document"
    const val DOC_PHOTO = "doc_photo"
    const val TIRE = "tire"
    const val READING = "reading"
    const val PLACE = "place"
    const val POINT = "point"
    const val STOCK = "stock"
    const val STOCK_OUT = "stock_out"
    const val GARAGE = "garage"
    const val ATTACHMENT = "attachment"
    const val CODE = "code"
    const val CODE_NOTE = "code_note"
    const val COMPLAINT = "complaint"
}
