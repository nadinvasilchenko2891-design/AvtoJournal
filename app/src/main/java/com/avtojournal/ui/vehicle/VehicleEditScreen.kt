package com.avtojournal.ui.vehicle

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.runtime.remember

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.border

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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.avtojournal.ui.kit.OutlinedButton
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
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
    val tankVolume: String = "",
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

    /** Характеристики: «Масло — 5W-30 VW 507.00», «Размер шин — 205/55 R16»… */
    val specs = androidx.compose.runtime.mutableStateListOf<com.avtojournal.data.PassportField>()
    private var initialForm = VehicleForm()
    private var initialSpecs = emptyList<com.avtojournal.data.PassportField>()

    /** Есть несохранённые изменения. */
    val dirty: Boolean get() = loaded && (form != initialForm || specs.toList() != initialSpecs)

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
                    tankVolume = v.tankVolume?.asInput().orEmpty(),
                )
                initialForm = form
                val sp = com.avtojournal.data.Passport.decode(v.passportJson)
                specs.addAll(sp)
                initialSpecs = sp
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

    /** «Не сохранять»: убрать только что снятое фото, если его не сохранили. */
    fun discard() {
        val p = form.photoFile
        if (p != null && p != original?.photoFile) photos.delete(p)
    }

    /** Импорт истории из CSV при добавлении машины (выполняется после сохранения). */
    var pendingImport by mutableStateOf<List<com.avtojournal.data.CsvRow>?>(null)
    var pendingName by mutableStateOf("")
    val isNew get() = vehicleId == null

    private var saving = false

    fun save(onDone: (String?) -> Unit) = viewModelScope.launch {
        if (saving) return@launch
        saving = true
        val f = form
        val base = original ?: Vehicle(name = f.name)
        val saved =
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
                tankVolume = parseDouble(f.tankVolume)?.takeIf { it > 0 },
                passportJson = com.avtojournal.data.Passport.encode(specs.toList()),
            )
        repo.saveVehicle(saved)
        val rows = pendingImport
        val msg = if (rows != null && rows.isNotEmpty()) {
            val (added, dup) = repo.importCsv(saved.id, rows)
            "Перенесено записей: $added" + if (dup > 0) " (повторов пропущено: $dup)" else ""
        } else null
        onDone(msg)
    }
}

private val fuelTypes = listOf("Бензин", "Дизель", "Газ/бензин", "Гибрид", "Электро")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VehicleEditScreen(vehicleId: String?, focus: String? = null, onDone: () -> Unit) {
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
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var csvPreview by remember { mutableStateOf<com.avtojournal.data.CsvParsed?>(null) }
    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val p = com.avtojournal.ui.settings.readCsv(ctx, uri)
            if (p == null || p.rows.isEmpty()) {
                android.widget.Toast.makeText(ctx, "В файле не найдено записей", android.widget.Toast.LENGTH_LONG).show()
            } else csvPreview = p
        }
    }
    var askLeave by remember { mutableStateOf(false) }
    fun leave() { if (vm.dirty) askLeave = true else onDone() }
    androidx.activity.compose.BackHandler(enabled = vm.dirty) { askLeave = true }
    val tankFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val specsFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(vm.loaded) {
        if (vm.loaded) {
            kotlinx.coroutines.delay(300)
            runCatching {
                when (focus) {
                    PassportFocus.TANK -> tankFocus.requestFocus()
                    PassportFocus.SPECS -> specsFocus.requestFocus()
                }
            }
        }
    }
    val buzz = com.avtojournal.ui.kit.rememberSavedBuzz()
    fun done(msg: String?) {
        buzz()
        if (msg != null) android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show()
        onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (vehicleId == null) Text("Новый автомобиль")
                    else Column {
                        Text("Паспорт автомобиля")
                        Text("Изменение", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = ::leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                },
                actions = {
                    if (vehicleId != null) TextButton(onClick = { vm.discard(); onDone() }) { Text("Отмена") }
                },
            )
        },
        bottomBar = { com.avtojournal.ui.SaveBar("Сохранить", vm.canSave && vm.loaded) { vm.save(::done) } },
    ) { padding ->
        if (!vm.loaded) return@Scaffold
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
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
                value = f.name, onValueChange = { vm.form = vm.form.copy(name = it) },
                label = { Text("Название *") }, placeholder = { Text("Например: Моя Октавия") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = f.brand, onValueChange = { vm.form = vm.form.copy(brand = it) },
                    label = { Text("Марка") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                OutlinedTextField(
                    value = f.model, onValueChange = { vm.form = vm.form.copy(model = it) },
                    label = { Text("Модель") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
            }
            com.avtojournal.ui.SuggestionList(f.brand, com.avtojournal.data.CarModels.brands) {
                vm.form = vm.form.copy(brand = it.substringBefore(" ("))
            }
            val models = com.avtojournal.data.CarModels.models(f.brand)
            if (models.isNotEmpty() && f.model.isBlank()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    models.forEach { m -> FilterChip(selected = false, onClick = { vm.form = vm.form.copy(model = m) }, label = { Text(m) }) }
                }
            } else {
                com.avtojournal.ui.SuggestionList(f.model, models) { vm.form = vm.form.copy(model = it) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = f.year, onValueChange = { vm.form = vm.form.copy(year = it.filter(Char::isDigit).take(4)) },
                    label = { Text("Год") }, singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    value = f.plate, onValueChange = { vm.form = vm.form.copy(plate = it) },
                    label = { Text("Гос. номер") }, singleLine = true, modifier = Modifier.weight(1.4f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
            }
            OutlinedTextField(
                value = f.vin, onValueChange = { vm.form = vm.form.copy(vin = it.take(17)) },
                label = { Text("VIN") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            )
            OutlinedTextField(
                value = f.initialOdometer,
                onValueChange = { vm.form = vm.form.copy(initialOdometer = it.filter(Char::isDigit)) },
                label = { Text("Пробег при добавлении") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                suffix = { Text(container.settings.distanceUnit.value) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )

            SectionTitle("Топливо и бак")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fuelTypes.forEach { t ->
                    FilterChip(
                        selected = f.fuelType == t,
                        onClick = { vm.form = vm.form.copy(fuelType = if (vm.form.fuelType == t) "" else t) },
                        label = { Text(t) },
                    )
                }
            }

            OutlinedTextField(
                value = f.tankVolume,
                onValueChange = { vm.form = vm.form.copy(tankVolume = it.filter { c -> c.isDigit() || c == '.' || c == ',' }) },
                label = { Text("Объём бака") }, suffix = { Text("л") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(tankFocus),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                supportingText = { Text("Нужен для запаса хода и проверки «залито больше бака»") },
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { vm.form = vm.form.copy(hasLpg = !vm.form.hasLpg) }.padding(top = 8.dp),
            ) {
                Text("Установлено ГБО (второе топливо)", modifier = Modifier.weight(1f))
                Switch(checked = f.hasLpg, onCheckedChange = { vm.form = vm.form.copy(hasLpg = it) })
            }
            if (f.hasLpg) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = f.secondFuel, onValueChange = { vm.form = vm.form.copy(secondFuel = it) },
                        label = { Text("Второе топливо") }, singleLine = true, modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = f.baseConsumption,
                        onValueChange = { vm.form = vm.form.copy(baseConsumption = it.filter { c -> c.isDigit() || c == '.' || c == ',' }) },
                        label = { Text("Расход без ГБО", maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Visible) }, suffix = { Text("л/100") }, singleLine = true,
                        modifier = Modifier.weight(1.35f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                Text(
                    "«Расход без ГБО» — сколько машина ест на основном топливе. Нужен для оценки экономии от газа.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionTitle("Характеристики")
            SpecsEditor(vm.specs, specsFocus)

            SectionTitle("Напоминание обновить пробег")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { vm.form = vm.form.copy(askOdometer = !vm.form.askOdometer) },
            ) {
                Text("Спрашивать пробег, если давно не вносил данные", modifier = Modifier.weight(1f))
                Switch(checked = f.askOdometer, onCheckedChange = { vm.form = vm.form.copy(askOdometer = it) })
            }
            if (f.askOdometer) {
                OutlinedTextField(
                    value = f.odometerPromptDays,
                    onValueChange = { vm.form = vm.form.copy(odometerPromptDays = it.filter(Char::isDigit).take(3)) },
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
                value = f.notes, onValueChange = { vm.form = vm.form.copy(notes = it) },
                label = { Text("Заметки") }, minLines = 3, modifier = Modifier.fillMaxWidth(),
            )
            if (vm.isNew) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .clickable { csvPicker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "*/*")) }
                        .padding(12.dp)
                ) {
                    Text("Уже вели учёт в другом приложении?", fontWeight = FontWeight.SemiBold)
                    val rows = vm.pendingImport
                    if (rows == null) {
                        Text(
                            "Загрузите CSV из Drivvo, Fuelio или своей таблицы — история перенесётся после сохранения.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text("Импорт из файла", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                    } else {
                        Text(
                            "Файл выбран: ${rows.size} записей (${com.avtojournal.ui.settings.csvSummary(rows)}). Перенесутся после сохранения.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = { vm.pendingImport = null }) { Text("Отменить импорт") }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
    csvPreview?.let { p ->
        val names = p.vehicleNames
        if (names.size < 2) {
            androidx.compose.runtime.LaunchedEffect(p) { vm.pendingImport = p.rows; csvPreview = null }
        } else {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { csvPreview = null },
                title = { Text("Какую машину переносим?") },
                text = {
                    Column {
                        names.forEach { n ->
                            Text(
                                "$n — ${p.rows.count { it.vehicleName == n }} записей",
                                modifier = Modifier.fillMaxWidth().clickable {
                                    vm.pendingImport = p.rows.filter { it.vehicleName == n }
                                    if (vm.form.name.isBlank()) vm.form = vm.form.copy(name = n)
                                    csvPreview = null
                                }.padding(vertical = 12.dp),
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { csvPreview = null }) { Text("Отмена") } },
            )
        }
    }
    if (askLeave) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text("Вы внесли изменения") },
            text = { Text("Сохранить их перед выходом?") },
            confirmButton = {
                TextButton(enabled = vm.canSave, onClick = { askLeave = false; vm.save(::done) }) { Text("Сохранить изменения") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { askLeave = false }) { Text("Остаться") }
                    TextButton(onClick = { askLeave = false; vm.discard(); onDone() }) {
                        Text("Не сохранять", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
        )
    }
}

/** Характеристики: заполненные строки + быстрые подсказки + своё поле. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpecsEditor(specs: androidx.compose.runtime.snapshots.SnapshotStateList<com.avtojournal.data.PassportField>, focus: androidx.compose.ui.focus.FocusRequester) {
    specs.forEachIndexed { i, f ->
        OutlinedTextField(
            value = f.value, onValueChange = { specs[i] = f.copy(value = it) },
            label = { Text(f.label) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            trailingIcon = {
                IconButton(onClick = { specs.removeAt(i) }) { Icon(Icons.Filled.Close, "Убрать «${f.label}»") }
            },
        )
    }
    val unused = com.avtojournal.data.Passport.suggestedLabels.filter { l -> specs.none { it.label == l } }
    if (unused.isNotEmpty()) {
        Text("Добавить строку:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            unused.forEach { l -> FilterChip(selected = false, onClick = { specs.add(com.avtojournal.data.PassportField(l, "")) }, label = { Text(l) }) }
        }
    }
    var custom by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            custom, { custom = it }, label = { Text("Своя строка (название)") }, singleLine = true,
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        TextButton(enabled = custom.isNotBlank(), onClick = { specs.add(com.avtojournal.data.PassportField(custom.trim(), "")); custom = "" }) { Text("Добавить") }
    }
}
