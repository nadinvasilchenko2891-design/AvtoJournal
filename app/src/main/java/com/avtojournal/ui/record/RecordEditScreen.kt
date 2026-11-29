package com.avtojournal.ui.record

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.avtojournal.data.CarRecord
import com.avtojournal.data.CarRepository
import com.avtojournal.data.Photo
import com.avtojournal.data.PhotoStorage
import com.avtojournal.data.RecordType
import com.avtojournal.data.newId
import com.avtojournal.data.now
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.PhotoThumb
import com.avtojournal.ui.PhotoViewerDialog
import com.avtojournal.ui.SectionTitle
import com.avtojournal.ui.appViewModel
import com.avtojournal.ui.asInput
import com.avtojournal.ui.icon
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
)

class RecordEditViewModel(
    private val repo: CarRepository,
    private val photoStorage: PhotoStorage,
    private val vehicleId: String,
    private val recordId: String?,
) : ViewModel() {
    var form by mutableStateOf(RecordForm())
    var loaded by mutableStateOf(recordId == null)
        private set
    var importing by mutableIntStateOf(0)
        private set

    /** Текущий список фото на экране (и сохранённые, и новые). */
    val photos = mutableStateListOf<Photo>()
    private var originalPhotos: List<Photo> = emptyList()
    private var original: CarRecord? = null
    private val id = recordId ?: newId()

    init {
        if (recordId != null) viewModelScope.launch {
            repo.getRecord(recordId)?.let { r ->
                original = r
                form = RecordForm(
                    type = r.type, title = r.title, date = r.date,
                    odometer = r.odometer?.toString().orEmpty(),
                    cost = if (r.cost == 0.0) "" else r.cost.asInput(),
                    liters = r.liters?.asInput().orEmpty(),
                    place = r.place, notes = r.notes,
                )
                originalPhotos = repo.getPhotos(recordId)
                photos.addAll(originalPhotos)
            }
            loaded = true
        }
    }

    fun addPhotos(uris: List<Uri>) = viewModelScope.launch {
        importing += uris.size
        for (u in uris) {
            photoStorage.importFromUri(u)?.let { photos.add(Photo(recordId = id, fileName = it)) }
            importing--
        }
    }

    fun removePhoto(p: Photo) {
        photos.remove(p)
        // новый, ещё не сохранённый файл можно удалить сразу
        if (originalPhotos.none { it.id == p.id }) photoStorage.delete(p.fileName)
    }

    fun file(p: Photo) = photoStorage.file(p.fileName)

    val canSave get() = loaded && importing == 0

    private var saving = false

    fun save(onDone: () -> Unit) = viewModelScope.launch {
        if (saving) return@launch
        saving = true
        val f = form
        val base = original ?: CarRecord(id = id, vehicleId = vehicleId, type = f.type, title = "", date = f.date)
        val record = base.copy(
            type = f.type,
            title = f.title.trim().ifBlank { f.type.title },
            date = f.date,
            odometer = parseInt(f.odometer),
            cost = parseDouble(f.cost) ?: 0.0,
            liters = if (f.type == RecordType.FUEL) parseDouble(f.liters) else null,
            place = f.place.trim(),
            notes = f.notes.trim(),
        )
        val added = photos.filter { p -> originalPhotos.none { it.id == p.id } }
        val removed = originalPhotos.filter { p -> photos.none { it.id == p.id } }
        repo.saveRecord(record, added, removed)
        onDone()
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        if (recordId != null) repo.deleteRecord(recordId)
        onDone()
    }
}

/** Быстрые подсказки названий по типу записи. */
private val suggestions = mapOf(
    RecordType.REPAIR to listOf("Замена колодок", "Ремонт подвески", "Замена ремня ГРМ", "Ремонт двигателя", "Электрика"),
    RecordType.SERVICE to listOf("Замена масла и фильтров", "ТО", "Замена воздушного фильтра", "Замена антифриза", "Развал-схождение"),
    RecordType.PARTS to listOf("Масло", "Фильтры", "Аккумулятор", "Свечи", "Щётки стеклоочистителя"),
    RecordType.FUEL to listOf("А-95", "А-92", "Дизель", "Газ"),
    RecordType.TIRES to listOf("Сезонная смена шин", "Новые шины", "Балансировка", "Ремонт прокола"),
    RecordType.INSURANCE to listOf("ОСАГО", "КАСКО", "Зелёная карта"),
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecordEditScreen(vehicleId: String, recordId: String?, onDone: () -> Unit) {
    val container = LocalAppContainer.current
    val vm = appViewModel { RecordEditViewModel(it.repository, it.photos, vehicleId, recordId) }
    val f = vm.form
    val currency = container.settings.currency.value
    val unit = container.settings.distanceUnit.value

    var confirmDelete by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }

    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) vm.addPhotos(listOf(Uri.parse(u)))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) vm.addPhotos(uris)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (recordId == null) "Новая запись" else "Запись") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    if (recordId != null) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Удалить") }
                    }
                    TextButton(onClick = { vm.save(onDone) }, enabled = vm.canSave) {
                        Icon(Icons.Filled.Check, null); Text(" Сохранить")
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
            SectionTitle("Тип")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecordType.entries.forEach { t ->
                    FilterChip(
                        selected = f.type == t,
                        onClick = { vm.form = f.copy(type = t) },
                        label = { Text(t.title) },
                        leadingIcon = { Icon(t.icon, null, Modifier.size(18.dp)) },
                    )
                }
            }

            SectionTitle("Что сделано")
            OutlinedTextField(
                value = f.title, onValueChange = { vm.form = f.copy(title = it) },
                label = { Text("Название работ / покупки") }, placeholder = { Text(f.type.title) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            suggestions[f.type]?.let { list ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    list.forEach { s ->
                        FilterChip(selected = f.title == s, onClick = { vm.form = f.copy(title = s) }, label = { Text(s) })
                    }
                }
            }

            SectionTitle("Когда")
            DateTimeRow(f.date, { vm.form = f.copy(date = it) })

            SectionTitle("Стоимость и пробег")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = f.cost, onValueChange = { vm.form = f.copy(cost = it.filter { c -> c.isDigit() || c == '.' || c == ',' }) },
                    label = { Text("Стоимость") }, suffix = { Text(currency) },
                    singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = f.odometer, onValueChange = { vm.form = f.copy(odometer = it.filter(Char::isDigit)) },
                    label = { Text("Пробег") }, suffix = { Text(unit) },
                    singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            if (f.type == RecordType.FUEL) {
                OutlinedTextField(
                    value = f.liters, onValueChange = { vm.form = f.copy(liters = it.filter { c -> c.isDigit() || c == '.' || c == ',' }) },
                    label = { Text("Литры") }, suffix = { Text("л") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                val l = parseDouble(f.liters); val c = parseDouble(f.cost)
                if (l != null && l > 0 && c != null) {
                    Text(
                        "Цена за литр: %.2f %s".format(c / l, currency),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            OutlinedTextField(
                value = f.place, onValueChange = { vm.form = f.copy(place = it) },
                label = { Text(if (f.type == RecordType.FUEL) "АЗС" else "СТО / магазин") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )

            SectionTitle("Фотографии (чеки, детали, заказ-наряд)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val u = container.photos.newCameraUri()
                    cameraUri = u.toString()
                    camera.launch(u)
                }) { Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp)); Text("  Камера") }
                OutlinedButton(onClick = {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp)); Text("  Галерея") }
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                vm.photos.forEachIndexed { i, p ->
                    PhotoThumb(vm.file(p), 100.dp, onClick = { viewerIndex = i }, onRemove = { vm.removePhoto(p) })
                }
                repeat(vm.importing) {
                    Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }

            SectionTitle("Заметки")
            OutlinedTextField(
                value = f.notes, onValueChange = { vm.form = f.copy(notes = it) },
                label = { Text("Подробности, номера деталей, гарантия...") },
                minLines = 3, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(40.dp))
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Удалить запись?",
            text = "Запись и её фотографии будут удалены.",
            onConfirm = { vm.delete(onDone) },
            onDismiss = { confirmDelete = false },
        )
    }
    viewerIndex?.let { idx ->
        PhotoViewerDialog(vm.photos.map { vm.file(it) }, idx) { viewerIndex = null }
    }
}
