package com.avtojournal.ui.vehicle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.avtojournal.data.CarRepository
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.Vehicle
import com.avtojournal.data.TireSet
import com.avtojournal.data.now
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class VehicleDetailViewModel(private val repo: CarRepository, val vehicleId: String) : ViewModel() {
    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initial)

    val vehicle = repo.observeVehicle(vehicleId).state(null)
    val records = repo.observeRecords(vehicleId).state(emptyList())
    val photoCounts = repo.observePhotoCounts(vehicleId).state(emptyMap())
    val maintenance = repo.observeMaintenance(vehicleId).state(emptyList())
    val documents = repo.observeDocuments(vehicleId).state(emptyList())
    val tires = repo.observeTires(vehicleId).state(emptyList())
    val readings = repo.observeReadings(vehicleId).state(emptyList())
    val parts = repo.observeParts(vehicleId).state(emptyList())
    val complaints = repo.observeComplaints(vehicleId).state(emptyList())

    val odometer: StateFlow<OdometerInfo> = combine(repo.observeVehicle(vehicleId), repo.observeRecords(vehicleId), repo.observeReadings(vehicleId)) { v, r, o ->
        OdometerInfo.compute(v, r, o)
    }.state(OdometerInfo(0, now(), null, 0L))

    fun deleteVehicle(onDone: () -> Unit) = viewModelScope.launch { repo.deleteVehicle(vehicleId); onDone() }

    fun saveVehicle(v: Vehicle) = viewModelScope.launch { repo.saveVehicle(v) }

    // пробег
    fun deleteReading(id: String) = viewModelScope.launch { repo.deleteReading(id) }
    fun addReading(odometer: Int) = viewModelScope.launch { repo.addReading(vehicleId, odometer) }

    // регламент
    fun saveMaintenance(item: MaintenanceItem) = viewModelScope.launch { repo.saveMaintenance(item) }
    fun deleteMaintenance(id: String) = viewModelScope.launch { repo.deleteMaintenance(id) }
    fun addTemplate() = viewModelScope.launch { vehicle.value?.let { repo.addMaintenanceTemplate(it) } }

    // жалобы к мастеру
    fun saveComplaint(c: com.avtojournal.data.Complaint) = viewModelScope.launch { repo.saveComplaint(c) }
    fun deleteComplaint(id: String) = viewModelScope.launch { repo.deleteComplaint(id) }

    /** Быстрая запись «Долив масла». */
    fun addOil(liters: Double, cost: Double, odometer: Int?) = viewModelScope.launch {
        repo.saveRecord(
            com.avtojournal.data.CarRecord(
                vehicleId = vehicleId, type = com.avtojournal.data.RecordType.OIL, title = "Долив масла",
                date = now(), odometer = odometer, cost = cost, liters = liters,
            ),
            emptyList(), emptyList(), emptyList(), emptyList(),
        )
    }

    /** Осмотр перед дорогой → запись в журнал; замечания — в жалобы мастеру. */
    fun saveInspection(checked: Int, problems: List<String>, comment: String, toComplaints: Boolean, odometer: Int?) = viewModelScope.launch {
        val t = now()
        repo.saveRecord(
            com.avtojournal.data.CarRecord(
                vehicleId = vehicleId, type = com.avtojournal.data.RecordType.INSPECTION,
                title = com.avtojournal.data.Inspection.title(problems.size),
                notes = com.avtojournal.data.Inspection.notes(checked, problems, comment), date = t, odometer = odometer,
            ),
            emptyList(), emptyList(), emptyList(), emptyList(),
        )
        if (toComplaints) problems.forEach { p ->
            repo.saveComplaint(com.avtojournal.data.Complaint(vehicleId = vehicleId, text = "Осмотр: $p", date = t, odometer = odometer))
        }
    }

    /** Запись «ДТП» с фото и данными второго участника. */
    fun saveAccident(f: com.avtojournal.data.AccidentForm, photoNames: List<String>, odometer: Int?) = viewModelScope.launch {
        val r = com.avtojournal.data.CarRecord(
            vehicleId = vehicleId, type = com.avtojournal.data.RecordType.ACCIDENT,
            title = com.avtojournal.data.Accident.title(f), notes = com.avtojournal.data.Accident.notes(f),
            date = now(), odometer = odometer,
        )
        repo.saveRecord(r, photoNames.map { com.avtojournal.data.Photo(recordId = r.id, fileName = it) }, emptyList(), emptyList(), emptyList())
    }

    // шины
    fun saveTire(t: TireSet) = viewModelScope.launch { repo.saveTire(t) }
    fun deleteTire(id: String) = viewModelScope.launch { repo.deleteTire(id) }
    fun installTire(t: TireSet) = viewModelScope.launch { repo.installTire(t, odometer.value.lastOdometer.takeIf { it > 0 }) }
    fun removeTire(t: TireSet) = viewModelScope.launch { repo.removeTire(t, odometer.value.lastOdometer.takeIf { it > 0 }) }
}
