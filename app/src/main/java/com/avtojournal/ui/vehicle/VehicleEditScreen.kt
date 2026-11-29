package com.avtojournal.ui.vehicle

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.avtojournal.data.CarRepository
import com.avtojournal.data.PhotoStorage
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.SectionTitle
import com.avtojournal.ui.appViewModel
import com.avtojournal.ui.parseInt
import com.avtojournal.ui.parseDouble
import com.avtojournal.ui.asInput
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi

data class VehicleForm(
    val name: String = "",
    val brand: String = "",
    val model: String = "",
    val year: String = "",
    val plate: String = "",
    val vin: String = "",
    val fuelType: String = "",
    val initialOdometer: String = "",
    val notes: String = "",
    val photoFile: String? = null,
    val hasLpg: Boolean = false,
    val secondFuel: String = "Газ",
    val baseConsumption: String = "",
    val askOdometer: Boolean = true,
    val odometerPromptDays: String = "14",
)

class VehicleEditViewModel(
    private val repo: CarRepository,
    private val photos: PhotoStorage,
    private val vehicleId: String?,
) : ViewModel() {
    var form by mutableStateOf(VehicleForm())
    var loaded by mutableStateOf(vehicleId == null)
        private set
    private var original: Vehicle? = null

    init {
        if (vehicleId != null) viewModelScope.launch {
            repo.getVehicle(vehicleId)?.let { v ->
                original = v
                form = VehicleForm(
                    name = v.name, brand = v.brand, model = v.model,
                    year = v.year?.toString().orEmpty(), plate = v.plate, vin = v.vin,
                    fuelType = v.fuelType, initialOdometer = v.initialOdometer?.toString().orEmpty(),
                    notes = v.notes, photoFile = v.photoFile,
                    hasLpg = v.isBiFuel, secondFuel = v.secondFuel.ifBlank { "Газ" },
                    baseConsumption = v.baseConsumption?.asInput().orEmpty(),
                    askOdometer = v.odometerPromptDays > 0,
                    odometerPromptDays = (if (v.odometerPromptDays > 0) v.odometerPromptDays else 14).toString(),
                )
            }
            loaded = true
        }
    }

    fun setPhoto(uri: Uri) = viewModelScope.launch {
        val name = photos.importFromUri(uri) ?: return@launch
        // если до этого выбрали другое фото, но ещё не сохранили — удаляем его
        val prev = form.photoFile
        if (prev != null && prev != original?.photoFile) photos.delete(prev)
        form = form.copy(photoFile = name)
    }

    fun removePhoto() {
        val prev = form.photoFile
        if (prev != null && prev != original?.photoFile) photos.delete(prev)
        form = form.copy(photoFile = null)
    }

    val canSave get() = form.name.isNotBlank()

    private var saving = false

    fun save(onDone: () -> Unit) = viewModelScope.launch {
        if (saving) return@launch
        saving = true
        val f = form
        val base = original ?: Vehicle(name = f.name)
        repo.saveVehicle(
            base.copy(
                name = f.name.trim(),
                brand = f.brand.trim(),
                model = f.model.trim(),
                year = parseInt(f.year),
                plate = f.plate.trim().uppercase(),
                vin = f.vin.trim().uppercase(),
                fuelType = f.fuelType.trim(),
                initialOdometer = parseInt(f.initialOdometer),
                notes = f.notes.trim(),
                photoFile = f.photoFile,
                secondFuel = if (f.hasLpg) f.secondFuel.trim().ifBlank { "Газ" } else "",
                baseConsumption = if (f.hasLpg) parseDouble(f.baseConsumption) else null,
                odometerPromptDays = if (f.askOdometer) (parseInt(f.odometerPromptDays) ?: 14).coerceAtLeast(1) else 0,
            )
        )
        onDone()
    }
}

private val fuelTypes = listOf("Бензин", "Дизель", "Газ/бензин", "Гибрид", "Электро")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VehicleEditScreen(vehicleId: String?, onDone: () -> Unit) {
    val container = LocalAppContainer.current
    val vm = appViewModel { VehicleEditViewModel(it.repository, it.photos, vehicleId) }
    val f = vm.form

    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) vm.setPhoto(Uri.parse(u))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.setPhoto(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (vehicleId == null) "Новый автомобиль" else "Редактирование") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                },
                actions = {
                    TextButton(onClick = { vm.save(onDone) }, enabled = vm.canSave && vm.loaded) {
                        Icon(Icons.Filled.Check, null)
                        Text(" Сохранить")
                    }
                },
            )
        },
    ) { padding ->
        if (!vm.loaded) return@Scaffold
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                VehiclePhoto(Vehicle(name = "", photoFile = f.photoFile), container.photos, 96.dp)
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = {
                        val u = container.photos.newCameraUri()
                        cameraUri = u.toString()
                        camera.launch(u)
                    }) {
                        Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp)); Text("  Камера")
                    }
                    OutlinedButton(onClick = {
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp)); Text("  Галерея")
                    }
                    if (f.photoFile != null) TextButton(onClick = vm::removePhoto) { Text("Убрать фото") }
                }
            }

            SectionTitle("Основное")
            OutlinedTextField(
                value = f.name, onValueChange = { vm.form = f.copy(name = it) },
                label = { Text("Название *") }, placeholder = { Text("Например: Моя Октавия") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = f.brand, onValueChange = { vm.form = f.copy(brand = it) },
                    label = { Text("Марка") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                OutlinedTextField(
                    value = f.model, onValueChange = { vm.form = f.copy(model = it) },
                    label = { Text("Модель") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = f.year, onValueChange = { vm.form = f.copy(year = it.filter(Char::isDigit).take(4)) },
                    label = { Text("Год") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    value = f.plate, onValueChange = { vm.form = f.copy(plate = it) },
                    label = { Text("Гос. номер") }, singleLine = true, modifier = Modifier.weight(1.4f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
            }
            OutlinedTextField(
                value = f.vin, onValueChange = { vm.form = f.copy(vin = it.take(17)) },
                label = { Text("VIN") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            )
            OutlinedTextField(
                value = f.initialOdometer,
                onValueChange = { vm.form = f.copy(initialOdometer = it.filter(Char::isDigit)) },
                label = { Text("Пробег при добавлении") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                suffix = { Text(container.settings.distanceUnit.value) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )

            SectionTitle("Основное топливо")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fuelTypes.forEach { t ->
                    FilterChip(
                        selected = f.fuelType == t,
                        onClick = { vm.form = f.copy(fuelType = if (f.fuelType == t) "" else t) },
                        label = { Text(t) },
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { vm.form = f.copy(hasLpg = !f.hasLpg) }.padding(top = 8.dp),
            ) {
                Text("Установлено ГБО (второе топливо)", modifier = Modifier.weight(1f))
                Switch(checked = f.hasLpg, onCheckedChange = { vm.form = f.copy(hasLpg = it) })
            }
            if (f.hasLpg) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = f.secondFuel, onValueChange = { vm.form = f.copy(secondFuel = it) },
                        label = { Text("Второе топливо") }, singleLine = true, modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = f.baseConsumption,
                        onValueChange = { vm.form = f.copy(baseConsumption = it.filter { c -> c.isDigit() || c == '.' || c == ',' }) },
                        label = { Text("Расход без ГБО") }, suffix = { Text("л/100") }, singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                Text(
                    "«Расход без ГБО» — сколько машина ест на основном топливе. Нужен для оценки экономии от газа.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionTitle("Напоминание обновить пробег")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { vm.form = f.copy(askOdometer = !f.askOdometer) },
            ) {
                Text("Спрашивать пробег, если давно не вносил данные", modifier = Modifier.weight(1f))
                Switch(checked = f.askOdometer, onCheckedChange = { vm.form = f.copy(askOdometer = it) })
            }
            if (f.askOdometer) {
                OutlinedTextField(
                    value = f.odometerPromptDays,
                    onValueChange = { vm.form = f.copy(odometerPromptDays = it.filter(Char::isDigit).take(3)) },
                    label = { Text("Через сколько дней спрашивать") }, suffix = { Text("дней") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Text(
                    "Придёт уведомление с полем ввода — пробег можно вписать прямо в шторке.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionTitle("Заметки")
            OutlinedTextField(
                value = f.notes, onValueChange = { vm.form = f.copy(notes = it) },
                label = { Text("Заметки") }, minLines = 3, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}
