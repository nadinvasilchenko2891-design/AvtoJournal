package com.avtojournal.ui.record

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.avtojournal.data.CarRecord
import com.avtojournal.data.CarRepository
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.Part
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.Photo
import com.avtojournal.data.PhotoStorage
import com.avtojournal.data.RecordType
import com.avtojournal.data.Vehicle
import com.avtojournal.data.newId
import com.avtojournal.data.now
import com.avtojournal.ui.asInput
import com.avtojournal.ui.parseDouble
import com.avtojournal.ui.parseInt
import kotlinx.coroutines.launch

data class RecordForm(
    val type: RecordType = RecordType.REPAIR,
    val title: String = "",
    val date: Long = now(),
    val odometer: String = "",
    val cost: String = "",
    val liters: String = "",
    val place: String = "",
    val notes: String = "",
    val fullTank: Boolean = true,
    val fuelKind: Int = 0,
)

class RecordEditViewModel(
    private val repo: CarRepository,
    private val photoStorage: PhotoStorage,
    private val vehicleId: String,
    private val recordId: String?,
    private val copyFromId: String?,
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

    /** Текущий список фото на экране (и сохранённые, и новые). */
    val photos = mutableStateListOf<Photo>()
    private var originalPhotos: List<Photo> = emptyList()

    val parts = mutableStateListOf<Part>()
    private var originalParts: List<Part> = emptyList()

    /** Для истории цен. */
    private var history: List<CarRecord> = emptyList()
    private var partHistory: List<PartWithRecord> = emptyList()

    private var original: CarRecord? = null
    val id = recordId ?: newId()
    val isNew get() = original == null

    init {
        viewModelScope.launch {
            vehicle = repo.getVehicle(vehicleId)
            maintenanceItems = repo.getMaintenance(vehicleId)
            history = repo.getRecords(vehicleId).filter { it.id != recordId }
            partHistory = repo.getPartsByVehicle(vehicleId).filter { it.part.recordId != recordId }

            val src = when {
                recordId != null -> repo.getRecord(recordId)
                copyFromId != null -> repo.getRecord(copyFromId)
                else -> null
            }
            if (src != null) {
                val isCopy = recordId == null
                if (!isCopy) original = src
                form = RecordForm(
                    type = src.type, title = src.title,
                    date = if (isCopy) now() else src.date,
                    odometer = if (isCopy) "" else src.odometer?.toString().orEmpty(),
                    cost = if (src.cost == 0.0) "" else src.cost.asInput(),
                    liters = src.liters?.asInput().orEmpty(),
                    place = src.place,
                    notes = if (isCopy) "" else src.notes,
                    fullTank = src.fullTank,
                    fuelKind = src.fuelKind,
                )
                if (!isCopy) {
                    originalPhotos = repo.getPhotos(src.id)
                    photos.addAll(originalPhotos)
                    originalParts = repo.getParts(src.id)
                    parts.addAll(originalParts)
                    doneItems = src.doneItems()
                }
            } else {
                // новая запись: для заправки подставим вид топлива последней заправки
                history.firstOrNull { it.type == RecordType.FUEL }?.let { form = form.copy(fuelKind = it.fuelKind) }
            }
            loaded = true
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

    // ---------- запчасти ----------
    fun savePart(p: Part) {
        val i = parts.indexOfFirst { it.id == p.id }
        if (i >= 0) parts[i] = p else parts.add(p.copy(recordId = id))
    }

    fun removePart(p: Part) {
        parts.removeAll { it.id == p.id }
    }

    val partsTotal: Double get() = parts.sumOf { it.price ?: 0.0 }

    /** Подсказки для полей запчасти (уже вводившиеся значения). */
    fun knownShops(): List<String> =
        (partHistory.map { it.part.shop } + history.map { it.place }).filter { it.isNotBlank() }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(8)

    /** Последние покупки такой же запчасти. */
    fun partPriceHistory(name: String): List<PartWithRecord> {
        val n = name.trim().lowercase()
        if (n.length < 3) return emptyList()
        return partHistory.filter { it.part.name.trim().lowercase() == n }.take(3)
    }

    /** Прошлые такие же работы — для сравнения цены. */
    fun priceHistory(): List<CarRecord> {
        val t = form.title.trim().lowercase()
        if (t.length < 3 || form.type == RecordType.FUEL) return emptyList()
        return history.filter { it.type == form.type && it.title.trim().lowercase() == t && it.cost > 0 }.take(3)
    }

    fun lastFuelPrice(): Double? {
        val f = history.firstOrNull { it.type == RecordType.FUEL && it.fuelKind == form.fuelKind && (it.liters ?: 0.0) > 0 && it.cost > 0 }
            ?: return null
        return f.cost / (f.liters ?: return null)
    }

    // ---------- регламент ----------
    fun toggleItem(itemId: String) {
        doneItems = if (itemId in doneItems) doneItems - itemId else doneItems + itemId
    }

    val canSave get() = loaded && importing == 0
    private var saving = false

    fun save(onDone: () -> Unit) = viewModelScope.launch {
        if (saving) return@launch
        saving = true
        val f = form
        val base = original ?: CarRecord(id = id, vehicleId = vehicleId, type = f.type, title = "", date = f.date)
        val isFuel = f.type == RecordType.FUEL
        val record = base.copy(
            type = f.type,
            title = f.title.trim().ifBlank { f.type.title },
            date = f.date,
            odometer = parseInt(f.odometer),
            cost = parseDouble(f.cost) ?: 0.0,
            liters = if (isFuel) parseDouble(f.liters) else null,
            place = f.place.trim(),
            notes = f.notes.trim(),
            fullTank = if (isFuel) f.fullTank else true,
            fuelKind = if (isFuel) f.fuelKind else 0,
            doneItemIds = if (isFuel) "" else doneItems.joinToString(","),
        )
        val addedPhotos = photos.filter { p -> originalPhotos.none { it.id == p.id } }
        val removedPhotos = originalPhotos.filter { p -> photos.none { it.id == p.id } }
        val removedParts = originalParts.filter { p -> parts.none { it.id == p.id } }
        repo.saveRecord(record, addedPhotos, removedPhotos, parts.toList(), removedParts)
        onDone()
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        if (recordId != null) repo.deleteRecord(recordId)
        onDone()
    }
}
