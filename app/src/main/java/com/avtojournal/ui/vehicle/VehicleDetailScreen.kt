package com.avtojournal.ui.vehicle

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.avtojournal.data.CarRecord
import com.avtojournal.data.CarRepository
import com.avtojournal.data.RecordType
import com.avtojournal.data.Reminder
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.PhotoViewerDialog
import com.avtojournal.ui.appViewModel
import com.avtojournal.ui.color
import com.avtojournal.ui.icon
import com.avtojournal.ui.parseInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

class VehicleDetailViewModel(private val repo: CarRepository, val vehicleId: String) : ViewModel() {
    val vehicle = repo.observeVehicle(vehicleId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val records = repo.observeRecords(vehicleId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val photoCounts = repo.observePhotoCounts(vehicleId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val reminders = repo.observeReminders(vehicleId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun deleteVehicle(onDone: () -> Unit) = viewModelScope.launch { repo.deleteVehicle(vehicleId); onDone() }
    fun saveReminder(r: Reminder) = viewModelScope.launch { repo.saveReminder(r) }
    fun deleteReminder(id: String) = viewModelScope.launch { repo.deleteReminder(id) }
    fun toggleReminder(r: Reminder) = viewModelScope.launch { repo.setReminderDone(r, !r.done) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleDetailScreen(
    vehicleId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecord: (String) -> Unit,
) {
    val container = LocalAppContainer.current
    val vm = appViewModel { VehicleDetailViewModel(it.repository, vehicleId) }
    val vehicle by vm.vehicle.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    val photoCounts by vm.photoCounts.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val currency by container.settings.currency.collectAsStateWithLifecycle()
    val unit by container.settings.distanceUnit.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf<RecordType?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editReminder by remember { mutableStateOf<Reminder?>(null) }
    var viewPhoto by remember { mutableStateOf(false) }

    val v = vehicle
    val currentOdo = maxOf(records.mapNotNull { it.odometer }.maxOrNull() ?: 0, v?.initialOdometer ?: 0)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(v?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Изменить") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Удалить") }
                },
            )
        },
        floatingActionButton = {
            if (tab == 0) {
                ExtendedFloatingActionButton(
                    onClick = onAddRecord, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Запись") },
                )
            } else {
                ExtendedFloatingActionButton(
                    onClick = { editReminder = Reminder(vehicleId = vehicleId, title = "") },
                    icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Напоминание") },
                )
            }
        },
    ) { padding ->
        if (v == null) return@Scaffold
        val filtered = if (filter == null) records else records.filter { it.type == filter }

        LazyColumn(
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 96.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { Header(v, currentOdo, unit) { if (v.photoFile != null) viewPhoto = true } }
            item { Stats(records, currency) }
            item {
                TabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 8.dp)) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Журнал (${records.size})") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = {
                        val active = reminders.count { !it.done }
                        Text("Напоминания" + if (active > 0) " ($active)" else "")
                    })
                }
            }
            if (tab == 0) {
                item {
                    val usedTypes = RecordType.entries.filter { t -> records.any { it.type == t } }
                    if (usedTypes.size > 1) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item { FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("Все") }) }
                            items(usedTypes) { t ->
                                FilterChip(
                                    selected = filter == t,
                                    onClick = { filter = if (filter == t) null else t },
                                    label = { Text(t.title) },
                                    leadingIcon = { Icon(t.icon, null, Modifier.size(18.dp)) },
                                )
                            }
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    item { EmptyHint("Записей пока нет. Нажмите «Запись», чтобы добавить ремонт, ТО, заправку или другой расход.") }
                }
                var lastMonth = ""
                filtered.forEach { r ->
                    val month = Fmt.month(r.date)
                    if (month != lastMonth) {
                        lastMonth = month
                        val sum = filtered.filter { Fmt.month(it.date) == month }.sumOf { it.cost }
                        item(key = "m_$month") {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
                                Text(month, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Text(Fmt.money(sum, currency), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                    item(key = r.id) {
                        RecordRow(r, photoCounts[r.id] ?: 0, currency, unit) { onOpenRecord(r.id) }
                    }
                }
            } else {
                if (reminders.isEmpty()) {
                    item { EmptyHint("Добавьте напоминание: замена масла, страховка, техосмотр — по дате или пробегу.") }
                }
                items(reminders, key = { it.id }) { r ->
                    ReminderRow(r, currentOdo, unit, onToggle = { vm.toggleReminder(r) }, onClick = { editReminder = r })
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Удалить автомобиль?",
            text = "Будут удалены все записи, фотографии и напоминания этого автомобиля. Это действие нельзя отменить.",
            onConfirm = { vm.deleteVehicle(onBack) },
            onDismiss = { confirmDelete = false },
        )
    }
    editReminder?.let { r ->
        ReminderDialog(
            initial = r,
            unit = unit,
            onSave = { vm.saveReminder(it); editReminder = null },
            onDelete = if (reminders.any { it.id == r.id }) ({ vm.deleteReminder(r.id); editReminder = null }) else null,
            onDismiss = { editReminder = null },
        )
    }
    val photoFile = v?.photoFile
    if (viewPhoto && photoFile != null) {
        PhotoViewerDialog(listOf(container.photos.file(photoFile)), 0) { viewPhoto = false }
    }
}

@Composable
private fun Header(v: Vehicle, odo: Int, unit: String, onPhoto: () -> Unit) {
    val container = LocalAppContainer.current
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clickable(onClick = onPhoto)) { VehiclePhoto(v, container.photos, 96.dp) }
        Spacer(Modifier.width(16.dp))
        Column {
            val title = listOf(v.brand, v.model).filter { it.isNotBlank() }.joinToString(" ")
            if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium)
            val sub = listOfNotNull(v.year?.toString(), v.fuelType.ifBlank { null }).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium)
            if (v.plate.isNotBlank()) Text(v.plate, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            if (v.vin.isNotBlank()) Text("VIN: ${v.vin}", style = MaterialTheme.typography.bodySmall)
            if (odo > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Speed, null, Modifier.size(16.dp))
                    Text(" ${Fmt.number(odo)} $unit", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    if (v.notes.isNotBlank()) {
        Text(
            v.notes,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun Stats(records: List<CarRecord>, currency: String) {
    val year = Calendar.getInstance().get(Calendar.YEAR)
    val cal = Calendar.getInstance()
    val total = records.sumOf { it.cost }
    val thisYear = records.filter { cal.timeInMillis = it.date; cal.get(Calendar.YEAR) == year }.sumOf { it.cost }
    val byType = records.groupBy { it.type }.mapValues { e -> e.value.sumOf { it.cost } }
        .filterValues { it > 0 }.toList().sortedByDescending { it.second }

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row {
                StatCell("Всего потрачено", Fmt.money(total, currency), Modifier.weight(1f))
                StatCell("За $year год", Fmt.money(thisYear, currency), Modifier.weight(1f))
            }
            if (byType.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                byType.forEach { (type, sum) ->
                    val share = if (total > 0) (sum / total).toFloat() else 0f
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Box(Modifier.size(10.dp).background(type.color, CircleShape))
                        Text(" ${type.title}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(110.dp))
                        Box(Modifier.weight(1f).height(8.dp).background(MaterialTheme.colorScheme.surface, CircleShape)) {
                            Box(Modifier.fillMaxWidth(share).height(8.dp).background(type.color, CircleShape))
                        }
                        Text(
                            Fmt.money(sum, currency),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 8.dp).width(96.dp),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun RecordRow(r: CarRecord, photos: Int, currency: String, unit: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).background(r.type.color.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(r.type.icon, null, tint = r.type.color, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title.ifBlank { r.type.title }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(Fmt.dateTime(r.date))
                    r.odometer?.let { append(" · ${Fmt.number(it)} $unit") }
                    if (r.place.isNotBlank()) append(" · ${r.place}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.money(r.cost, currency), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (photos > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Photo, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(" $photos", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(r: Reminder, odo: Int, unit: String, onToggle: () -> Unit, onClick: () -> Unit) {
    val overdue = !r.done && (
        (r.dueDate != null && r.dueDate < System.currentTimeMillis()) ||
            (r.dueOdometer != null && odo >= r.dueOdometer)
        )
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = r.done, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f)) {
            Text(
                r.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (r.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            val parts = listOfNotNull(
                r.dueDate?.let { "до ${Fmt.date(it)}" },
                r.dueOdometer?.let { "на ${Fmt.number(it)} $unit" + if (odo > 0 && !r.done) " (осталось ${Fmt.number(it - odo)})" else "" },
            )
            if (parts.isNotEmpty()) {
                Text(
                    parts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (overdue) Icon(Icons.Filled.Notifications, "Пора", tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(end = 8.dp))
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(24.dp),
    )
}

@Composable
private fun ReminderDialog(
    initial: Reminder,
    unit: String,
    onSave: (Reminder) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initial.title) }
    var useDate by remember { mutableStateOf(initial.dueDate != null) }
    var date by remember { mutableStateOf(initial.dueDate ?: (System.currentTimeMillis() + 30L * 24 * 3600 * 1000)) }
    var odo by remember { mutableStateOf(initial.dueOdometer?.toString().orEmpty()) }
    var notes by remember { mutableStateOf(initial.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onDelete == null) "Новое напоминание" else "Напоминание") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Что сделать") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(useDate, { useDate = it })
                    Text("По дате")
                }
                if (useDate) DateTimeRow(date, { date = it }, showTime = false)
                OutlinedTextField(
                    odo, { odo = it.filter(Char::isDigit) },
                    label = { Text("На пробеге") }, suffix = { Text(unit) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                )
                OutlinedTextField(notes, { notes = it }, label = { Text("Заметки") })
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Удалить напоминание", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    onSave(
                        initial.copy(
                            title = title.trim(),
                            dueDate = if (useDate) date else null,
                            dueOdometer = parseInt(odo),
                            notes = notes.trim(),
                        )
                    )
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

