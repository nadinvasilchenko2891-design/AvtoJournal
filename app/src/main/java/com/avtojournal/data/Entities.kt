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
    REPAIR("Ремонт"),
    SERVICE("ТО"),
    PARTS("Запчасти"),
    FUEL("Заправка"),
    TIRES("Шины"),
    WASH("Мойка"),
    INSURANCE("Страховка"),
    FINE("Штраф"),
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
) {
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
