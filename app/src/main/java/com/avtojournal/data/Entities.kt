package com.avtojournal.data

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
    val fuelType: String = "",
    val initialOdometer: Int? = null,
    val photoFile: String? = null,
    val notes: String = "",
    val createdAt: Long = now(),
    val updatedAt: Long = now(),
)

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
)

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
