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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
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


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleDetailScreen(
    vehicleId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddRecord: () -> Unit,
    onOpenRecord: (String) -> Unit,
    onOpenDocument: (String?) -> Unit,
    onNavSettings: () -> Unit,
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
    val slotNames by container.settings.navSlots.collectAsStateWithLifecycle()
    val slots = CarSection.slots(slotNames)

    var sectionName by rememberSaveable { mutableStateOf(CarSection.JOURNAL.name) }
    val section = CarSection.of(sectionName) ?: CarSection.JOURNAL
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
    val activeReminders = reminders.count { !it.done }

    fun select(s: CarSection) {
        sectionName = s.name
        if (s != CarSection.JOURNAL) { searching = false; query = "" }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching && section == CarSection.JOURNAL) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            placeholder = { Text("Поиск по журналу") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (section == CarSection.JOURNAL) {
                        Text(v?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Column {
                            Text(section.title, maxLines = 1)
                            Text(
                                v?.name ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    if (section == CarSection.JOURNAL) {
                        IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                            Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "Поиск")
                        }
                    }
                    if (!searching) {
                        IconButton(onClick = { menu = true }) {
                            BadgedBox(badge = {
                                if (activeReminders > 0 && CarSection.REMINDERS !in slots) Badge { Text("$activeReminders") }
                            }) { Icon(Icons.Filled.Menu, "Ещё") }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            CarBottomBar(slots = slots, selected = section, onSelect = { select(it) }, onAdd = onAddRecord)
        },
    ) { padding ->
        if (v == null) return@Scaffold
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (section) {
                CarSection.JOURNAL -> JournalTab(
                    vehicle = v, odo = odo, estimated = estimated,
                    soon = soonItems(maintenance, documents, reminders, estimated, unit),
                    records = records, photoCounts = photoCounts, parts = parts, query = query,
                    currency = currency, unit = unit,
                    onPhoto = { if (v.photoFile != null) viewPhoto = true },
                    onOdometer = { showOdometer = true },
                    onOpenRecord = onOpenRecord,
                    onSoon = { select(it) },
                )
                CarSection.MAINTENANCE -> MaintenanceTab(
                    items = maintenance, odometer = estimated, approx = odo.kmPerDay != null, unit = unit,
                    onEdit = { editMaintenance = it },
                    onToggle = { vm.saveMaintenance(it.copy(enabled = !it.enabled)) },
                    onTemplate = { vm.addTemplate() },
                    onAdd = { editMaintenance = MaintenanceItem(vehicleId = vehicleId, title = "") },
                )
                CarSection.REMINDERS -> RemindersTab(
                    reminders, estimated, unit,
                    onToggle = { vm.toggleReminder(it) },
                    onEdit = { editReminder = it },
                    onAdd = { editReminder = Reminder(vehicleId = vehicleId, title = "") },
                )
                CarSection.DOCUMENTS -> DocumentsTab(documents, onAdd = { onOpenDocument(null) }) { onOpenDocument(it) }
                CarSection.TIRES -> TiresTab(
                    tires, estimated, unit,
                    onEdit = { editTire = it },
                    onInstall = { vm.installTire(it) },
                    onRemove = { vm.removeTire(it) },
                    onAdd = { editTire = TireSet(vehicleId = vehicleId) },
                )
                CarSection.PARTS -> PartsTab(parts, currency, unit) { onOpenRecord(it) }
                CarSection.STATS -> StatsTab(v, records, readings, currency, unit)
            }
        }
    }

    // ---------- меню ☰ ----------
    if (menu) {
        ModalBottomSheet(
            onDismissRequest = { menu = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(Modifier.padding(bottom = 24.dp)) {
                val others = CarSection.entries.filter { it !in slots }
                if (others.isNotEmpty()) {
                    MenuHeader("Разделы")
                    others.forEach { s ->
                        MenuRow(s.icon, s.title, badge = if (s == CarSection.REMINDERS && activeReminders > 0) "$activeReminders" else null) {
                            menu = false; select(s)
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
                MenuHeader("Действия")
                MenuRow(Icons.Filled.PictureAsPdf, "PDF-отчёт для продажи") { menu = false; showReport = true }
                MenuRow(Icons.Filled.Speed, "Обновить пробег") { menu = false; showOdometer = true }
                MenuRow(Icons.Filled.Edit, "Изменить автомобиль") { menu = false; onEdit() }
                MenuRow(Icons.Filled.Dashboard, "Настроить нижнюю панель", accent = true) { menu = false; onNavSettings() }
                MenuRow(Icons.Filled.Delete, "Удалить автомобиль", danger = true) { menu = false; confirmDelete = true }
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

@Composable
private fun MenuHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    text: String,
    badge: String? = null,
    accent: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val color = when {
        danger -> MaterialTheme.colorScheme.error
        accent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color)
        Text(
            text,
            color = color,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f).padding(start = 16.dp),
        )
        if (badge != null) {
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) { Text(badge, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

/** Что скоро нужно сделать: самые срочные пункты регламента, документы и напоминания. */
private data class SoonItem(val title: String, val value: String, val overdue: Boolean, val section: CarSection, val order: Int)

private fun soonItems(
    maintenance: List<MaintenanceItem>,
    documents: List<CarDocument>,
    reminders: List<Reminder>,
    odometer: Int,
    unit: String,
): List<SoonItem> {
    val t = now()
    val list = ArrayList<SoonItem>()
    maintenance.forEach { m ->
        val d = Maintenance.due(m, odometer, t)
        if (d.status == DueStatus.SOON || d.status == DueStatus.OVERDUE) {
            val km = d.kmLeft
            val days = d.daysLeft
            val value = when {
                km != null && km <= 0 -> "просрочено"
                days != null && days < 0 -> "просрочено"
                km != null && (days == null || km <= m.notifyKm) -> "~${Fmt.number(km)} $unit"
                days != null -> "$days дн."
                else -> ""
            }
            list += SoonItem(m.title, value, d.status == DueStatus.OVERDUE, CarSection.MAINTENANCE, if (d.status == DueStatus.OVERDUE) 0 else 2)
        }
    }
    documents.forEach { doc ->
        val exp = doc.expiryDate ?: return@forEach
        val days = Math.floorDiv(exp - t, DAY_MS).toInt()
        if (days <= doc.notifyDays) {
            list += SoonItem(doc.title.ifBlank { doc.type }, if (days >= 0) "$days дн." else "истёк", days < 0, CarSection.DOCUMENTS, if (days < 0) 0 else 1)
        }
    }
    reminders.filter { !it.done }.forEach { r ->
        val byDate = r.dueDate?.let { it - t <= 3 * DAY_MS } ?: false
        val byKm = r.dueOdometer?.let { it - odometer <= 500 } ?: false
        if (byDate || byKm) list += SoonItem(r.title, "пора", false, CarSection.REMINDERS, 3)
    }
    return list.sortedBy { it.order }
}

@Composable
private fun JournalTab(
    vehicle: Vehicle,
    odo: OdometerInfo,
    estimated: Int,
    soon: List<SoonItem>,
    records: List<CarRecord>,
    photoCounts: Map<String, Int>,
    parts: List<PartWithRecord>,
    query: String,
    currency: String,
    unit: String,
    onPhoto: () -> Unit,
    onOdometer: () -> Unit,
    onOpenRecord: (String) -> Unit,
    onSoon: (CarSection) -> Unit,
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
    val container = LocalAppContainer.current

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        if (q.isEmpty()) {
            // ---- карточка пробега ----
            item(key = "hero") {
                Row(
                    Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.clickable(onClick = onPhoto)) { VehiclePhoto(vehicle, container.photos, 56.dp) }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Пробег", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            if (odo.hasData) "${Fmt.number(odo.lastOdometer)} $unit" else "не указан",
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        )
                        val sub = listOfNotNull(
                            if (odo.hasData && estimated - odo.lastOdometer >= 50) "сейчас ~${Fmt.number(estimated)}" else null,
                            vehicle.plate.ifBlank { null },
                        ).joinToString(" · ")
                        if (sub.isNotBlank()) {
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Button(
                        onClick = onOdometer,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) { Text("Обновить", fontWeight = FontWeight.SemiBold) }
                }
            }
            // ---- «Скоро» ----
            if (soon.isNotEmpty()) {
                item(key = "soon") {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        soon.take(2).forEach { s -> SoonCard(s, Modifier.weight(1f)) { onSoon(s.section) } }
                        if (soon.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        item(key = "filters") {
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
                    else "Записей пока нет. Нажмите «+» внизу, чтобы добавить ремонт, ТО, заправку или другой расход."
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
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp)) {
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
private fun SoonCard(s: SoonItem, modifier: Modifier, onClick: () -> Unit) {
    val bg = if (s.overdue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer
    val fg = if (s.overdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(s.title, color = fg, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(s.value, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RecordRow(r: CarRecord, photos: Int, parts: Int, currency: String, unit: String, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).background(r.type.color.copy(alpha = 0.15f), RoundedCornerShape(12.dp)),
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
    onAdd: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item { AddRowButton("Добавить напоминание", onAdd, Modifier.padding(16.dp)) }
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
