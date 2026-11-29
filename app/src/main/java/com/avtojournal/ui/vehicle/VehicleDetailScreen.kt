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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.avtojournal.data.CarDocument
import com.avtojournal.data.CarRecord
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.DueStatus
import com.avtojournal.data.Maintenance
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.RecordType
import com.avtojournal.data.Reminder
import com.avtojournal.data.TireSet
import com.avtojournal.data.Vehicle
import com.avtojournal.data.now
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.PhotoViewerDialog
import com.avtojournal.ui.appViewModel
import com.avtojournal.ui.color
import com.avtojournal.ui.icon
import com.avtojournal.ui.parseInt
import com.avtojournal.ui.report.ReportDialog

private val TABS = listOf("Журнал", "Регламент", "Напоминания", "Документы", "Шины", "Запчасти", "Статистика")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleDetailScreen(
    vehicleId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecord: (String) -> Unit,
    onOpenDocument: (String?) -> Unit,
) {
    val container = LocalAppContainer.current
    val vm = appViewModel { VehicleDetailViewModel(it.repository, vehicleId) }
    val vehicle by vm.vehicle.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    val photoCounts by vm.photoCounts.collectAsStateWithLifecycle()
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val maintenance by vm.maintenance.collectAsStateWithLifecycle()
    val documents by vm.documents.collectAsStateWithLifecycle()
    val tires by vm.tires.collectAsStateWithLifecycle()
    val readings by vm.readings.collectAsStateWithLifecycle()
    val parts by vm.parts.collectAsStateWithLifecycle()
    val odo by vm.odometer.collectAsStateWithLifecycle()
    val currency by container.settings.currency.collectAsStateWithLifecycle()
    val unit by container.settings.distanceUnit.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    var showOdometer by remember { mutableStateOf(false) }
    var viewPhoto by remember { mutableStateOf(false) }
    var editReminder by remember { mutableStateOf<Reminder?>(null) }
    var editMaintenance by remember { mutableStateOf<MaintenanceItem?>(null) }
    var editTire by remember { mutableStateOf<TireSet?>(null) }

    val v = vehicle
    val estimated = odo.estimate()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching && tab == 0) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            placeholder = { Text("Поиск по журналу") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(v?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    if (tab == 0) {
                        IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                            Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "Поиск")
                        }
                    }
                    if (!searching) {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Меню") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Изменить авто") },
                                leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                onClick = { menu = false; onEdit() },
                            )
                            DropdownMenuItem(
                                text = { Text("PDF-отчёт (история)") },
                                leadingIcon = { Icon(Icons.Filled.PictureAsPdf, null) },
                                onClick = { menu = false; showReport = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Удалить авто") },
                                leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                onClick = { menu = false; confirmDelete = true },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            val label: String? = when (tab) {
                0 -> "Запись"
                1 -> "Пункт"
                2 -> "Напоминание"
                3 -> "Документ"
                4 -> "Комплект"
                else -> null
            }
            if (label != null) {
                ExtendedFloatingActionButton(
                    onClick = {
                        when (tab) {
                            0 -> onAddRecord()
                            1 -> editMaintenance = MaintenanceItem(vehicleId = vehicleId, title = "")
                            2 -> editReminder = Reminder(vehicleId = vehicleId, title = "")
                            3 -> onOpenDocument(null)
                            4 -> editTire = TireSet(vehicleId = vehicleId)
                        }
                        Unit
                    },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text(label) },
                )
            }
        },
    ) { padding ->
        if (v == null) return@Scaffold
        Column(Modifier.padding(padding).fillMaxSize()) {
            Header(
                v = v, odo = odo, estimated = estimated, unit = unit,
                attention = attentionCount(maintenance, documents, reminders, estimated),
                onPhoto = { if (v.photoFile != null) viewPhoto = true },
                onOdometer = { showOdometer = true },
            )
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                TABS.forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> JournalTab(records, photoCounts, parts, query, currency, unit, onOpenRecord)
                    1 -> MaintenanceTab(
                        items = maintenance, odometer = estimated, approx = odo.kmPerDay != null, unit = unit,
                        onEdit = { editMaintenance = it },
                        onToggle = { vm.saveMaintenance(it.copy(enabled = !it.enabled)) },
                        onTemplate = { vm.addTemplate() },
                    )
                    2 -> RemindersTab(reminders, estimated, unit, onToggle = { vm.toggleReminder(it) }, onEdit = { editReminder = it })
                    3 -> DocumentsTab(documents) { onOpenDocument(it) }
                    4 -> TiresTab(
                        tires, estimated, unit,
                        onEdit = { editTire = it },
                        onInstall = { vm.installTire(it) },
                        onRemove = { vm.removeTire(it) },
                    )
                    5 -> PartsTab(parts, currency, unit) { onOpenRecord(it) }
                    else -> StatsTab(v, records, readings, currency, unit)
                }
            }
        }
    }

    // ---------- диалоги ----------
    if (confirmDelete) {
        ConfirmDialog(
            title = "Удалить автомобиль?",
            text = "Будут удалены все записи, фотографии, документы и напоминания этого автомобиля. Это действие нельзя отменить.",
            onConfirm = { vm.deleteVehicle(onBack) },
            onDismiss = { confirmDelete = false },
        )
    }
    if (showOdometer) {
        OdometerDialog(
            current = odo.lastOdometer, unit = unit,
            onSave = { vm.addReading(it); showOdometer = false },
            onDismiss = { showOdometer = false },
        )
    }
    editReminder?.let { r ->
        ReminderDialog(
            initial = r, unit = unit,
            onSave = { vm.saveReminder(it); editReminder = null },
            onDelete = if (reminders.any { it.id == r.id }) ({ vm.deleteReminder(r.id); editReminder = null }) else null,
            onDismiss = { editReminder = null },
        )
    }
    editMaintenance?.let { m ->
        MaintenanceDialog(
            initial = m, unit = unit, currentOdometer = odo.lastOdometer,
            onSave = { vm.saveMaintenance(it); editMaintenance = null },
            onDelete = if (maintenance.any { it.id == m.id }) ({ vm.deleteMaintenance(m.id); editMaintenance = null }) else null,
            onDismiss = { editMaintenance = null },
        )
    }
    editTire?.let { t ->
        TireDialog(
            initial = t,
            onSave = { vm.saveTire(it); editTire = null },
            onDelete = if (tires.any { it.id == t.id }) ({ vm.deleteTire(t.id); editTire = null }) else null,
            onDismiss = { editTire = null },
        )
    }
    if (showReport && v != null) {
        ReportDialog(vehicle = v, onDismiss = { showReport = false })
    }
    val photoFile = v?.photoFile
    if (viewPhoto && photoFile != null) {
        PhotoViewerDialog(listOf(container.photos.file(photoFile)), 0) { viewPhoto = false }
    }
}

private fun attentionCount(
    maintenance: List<MaintenanceItem>,
    documents: List<CarDocument>,
    reminders: List<Reminder>,
    odometer: Int,
): Int {
    val t = now()
    val m = maintenance.count {
        val s = Maintenance.due(it, odometer, t).status
        s == DueStatus.SOON || s == DueStatus.OVERDUE
    }
    val d = documents.count { doc -> doc.expiryDate?.let { it - t <= doc.notifyDays * DAY_MS } ?: false }
    val r = reminders.count { rem ->
        !rem.done && ((rem.dueDate?.let { it - t <= 3 * DAY_MS } ?: false) ||
            (rem.dueOdometer?.let { it - odometer <= 500 } ?: false))
    }
    return m + d + r
}

@Composable
private fun Header(
    v: Vehicle,
    odo: OdometerInfo,
    estimated: Int,
    unit: String,
    attention: Int,
    onPhoto: () -> Unit,
    onOdometer: () -> Unit,
) {
    val container = LocalAppContainer.current
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clickable(onClick = onPhoto)) { VehiclePhoto(v, container.photos, 64.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val title = listOfNotNull(
                listOf(v.brand, v.model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null },
                v.year?.toString(),
            ).joinToString(" · ")
            if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                v.plate.ifBlank { null },
                listOf(v.fuelType, v.secondFuel).filter { it.isNotBlank() }.joinToString(" + ").ifBlank { null },
            ).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(onClick = onOdometer)) {
                Icon(Icons.Filled.Speed, null, Modifier.size(16.dp))
                Text(
                    if (odo.hasData) " ${Fmt.number(odo.lastOdometer)} $unit" else " пробег не указан",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                )
                if (odo.hasData && estimated - odo.lastOdometer >= 50) {
                    Text(
                        "  (сейчас ~${Fmt.number(estimated)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (attention > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                    Text(
                        " Требует внимания: $attention",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        TextButton(onClick = onOdometer) { Text("Пробег") }
    }
}

// ======================= Журнал =======================

@Composable
private fun JournalTab(
    records: List<CarRecord>,
    photoCounts: Map<String, Int>,
    parts: List<PartWithRecord>,
    query: String,
    currency: String,
    unit: String,
    onOpenRecord: (String) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf<RecordType?>(null) }
    val q = query.trim().lowercase()
    val partsByRecord = remember(parts) { parts.groupBy { it.part.recordId } }
    val filtered = records.filter { r ->
        (filter == null || r.type == filter) && (q.isEmpty() ||
            r.title.lowercase().contains(q) || r.notes.lowercase().contains(q) || r.place.lowercase().contains(q) ||
            partsByRecord[r.id].orEmpty().any { p ->
                p.part.name.lowercase().contains(q) || p.part.brand.lowercase().contains(q) ||
                    p.part.partNumber.lowercase().contains(q) || p.part.shop.lowercase().contains(q)
            })
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp), modifier = Modifier.fillMaxSize()) {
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
            item {
                EmptyHint(
                    if (q.isNotEmpty()) "Ничего не найдено по запросу «$query»."
                    else "Записей пока нет. Нажмите «Запись», чтобы добавить ремонт, ТО, заправку или другой расход."
                )
            }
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
                RecordRow(r, photoCounts[r.id] ?: 0, partsByRecord[r.id]?.size ?: 0, currency, unit) { onOpenRecord(r.id) }
            }
        }
    }
}

@Composable
private fun RecordRow(r: CarRecord, photos: Int, parts: Int, currency: String, unit: String, onClick: () -> Unit) {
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
                    val l = r.liters
                    if (r.type == RecordType.FUEL && l != null) append(" · ${Fmt.decimal(l)} л")
                    if (parts > 0) append(" · запчастей: $parts")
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

// ======================= Напоминания =======================

@Composable
private fun RemindersTab(
    reminders: List<Reminder>,
    odo: Int,
    unit: String,
    onToggle: (Reminder) -> Unit,
    onEdit: (Reminder) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp), modifier = Modifier.fillMaxSize()) {
        if (reminders.isEmpty()) {
            item {
                EmptyHint(
                    "Разовые напоминания: «купить щётки», «записаться на СТО»… по дате или пробегу. " +
                        "Регулярное обслуживание удобнее вести во вкладке «Регламент»."
                )
            }
        }
        items(reminders, key = { it.id }) { r -> ReminderRow(r, odo, unit, onToggle = { onToggle(r) }, onClick = { onEdit(r) }) }
    }
}

@Composable
private fun ReminderRow(r: Reminder, odo: Int, unit: String, onToggle: () -> Unit, onClick: () -> Unit) {
    val dueDate = r.dueDate
    val dueOdo = r.dueOdometer
    val overdue = !r.done && (
        (dueDate != null && dueDate < System.currentTimeMillis()) || (dueOdo != null && odo >= dueOdo)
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
                dueDate?.let { "до ${Fmt.date(it)}" },
                dueOdo?.let { "на ${Fmt.number(it)} $unit" + if (odo > 0 && !r.done) " (осталось ~${Fmt.number(it - odo)})" else "" },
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
fun EmptyHint(text: String) {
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
    var date by remember { mutableStateOf(initial.dueDate ?: (System.currentTimeMillis() + 30L * DAY_MS)) }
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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

@Composable
private fun OdometerDialog(current: Int, unit: String, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val value = parseInt(text)
    val tooLow = value != null && current > 0 && value < current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Текущий пробег") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current > 0) Text("Последний известный: ${Fmt.number(current)} $unit", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    text, { text = it.filter(Char::isDigit) },
                    label = { Text("Пробег с приборной панели") }, suffix = { Text(unit) }, singleLine = true,
                    isError = tooLow,
                    supportingText = { if (tooLow) Text("Меньше последнего известного") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Text(
                    "Чем чаще вы обновляете пробег, тем точнее напоминания о ТО.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = value != null && value > 0 && !tooLow, onClick = { if (value != null) onSave(value) }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
