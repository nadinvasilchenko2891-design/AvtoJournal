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

    // шины
    fun saveTire(t: TireSet) = viewModelScope.launch { repo.saveTire(t) }
    fun deleteTire(id: String) = viewModelScope.launch { repo.deleteTire(id) }
    fun installTire(t: TireSet) = viewModelScope.launch { repo.installTire(t, odometer.value.lastOdometer.takeIf { it > 0 }) }
    fun removeTire(t: TireSet) = viewModelScope.launch { repo.removeTire(t, odometer.value.lastOdometer.takeIf { it > 0 }) }
}
