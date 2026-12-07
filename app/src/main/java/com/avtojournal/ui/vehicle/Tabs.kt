package com.avtojournal.ui.vehicle

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.avtojournal.data.CarDocument
import com.avtojournal.data.Installed
import com.avtojournal.data.Kits
import com.avtojournal.ui.ConfirmDialog
import androidx.compose.ui.text.style.TextDecoration
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.DueStatus
import com.avtojournal.data.Maintenance
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.TireSeason
import com.avtojournal.data.TireSet
import com.avtojournal.data.now
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.asInput
import com.avtojournal.ui.parseDouble
import com.avtojournal.ui.parseInt

@Composable
fun statusColor(s: DueStatus): Color = when (s) {
    DueStatus.OVERDUE -> MaterialTheme.colorScheme.error
    DueStatus.SOON -> Color(0xFFEF6C00)
    DueStatus.OK -> Color(0xFF2E7D32)
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

// ======================= Регламент =======================

@Composable
fun MaintenanceTab(
    items: List<MaintenanceItem>,
    odometer: Int,
    approx: Boolean,
    unit: String,
    onEdit: (MaintenanceItem) -> Unit,
    onToggle: (MaintenanceItem) -> Unit,
    onToggleDone: (MaintenanceItem) -> Unit,
    onTemplate: () -> Unit,
    onAdd: () -> Unit,
    onAddOnce: () -> Unit,
    recommended: List<com.avtojournal.data.Recommended> = emptyList(),
    onRecommended: (com.avtojournal.data.Recommended) -> Unit = {},
) {
    val t = now()
    val order = mapOf(DueStatus.OVERDUE to 0, DueStatus.SOON to 1, DueStatus.OK to 2, DueStatus.UNKNOWN to 3, DueStatus.DISABLED to 4, DueStatus.DONE to 5)
    val regular = items.filter { !it.oneTime }.map { it to Maintenance.due(it, odometer, t) }.sortedWith(
        compareBy<Pair<MaintenanceItem, com.avtojournal.data.DueInfo>> { order[it.second.status] ?: 9 }
            .thenBy { it.second.kmLeft ?: Int.MAX_VALUE }
    )
    val once = items.filter { it.oneTime }.map { it to Maintenance.due(it, odometer, t) }.sortedWith(
        compareBy<Pair<MaintenanceItem, com.avtojournal.data.DueInfo>> { order[it.second.status] ?: 9 }
            .thenBy { it.first.dueDate ?: Long.MAX_VALUE }
    )
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddRowButton("Добавить пункт", onAdd, Modifier.weight(1f))
                AddRowButton("Один раз", onAddOnce, Modifier.weight(0.8f))
            }
        }
        if (recommended.isNotEmpty()) item { RecommendedCards(recommended, onRecommended) }
        if (items.isEmpty()) {
            item {
                EmptyHint(
                    "Регламент — это регулярные работы: масло, фильтры, ГРМ… Для каждой задаётся интервал " +
                        "в км и/или месяцах — напомнит то, что наступит раньше. Отмечайте выполненные работы в записи журнала, " +
                        "и следующий срок посчитается сам. «Один раз» — разовые дела: купить щётки, записаться на СТО."
                )
            }
        }
        if (regular.isNotEmpty()) item { GroupTitle("Регулярно") }
        items(regular, key = { it.first.id }) { (item, due) ->
            Row(
                Modifier.fillMaxWidth().clickable { onEdit(item) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.bodyLarge)
                    val interval = listOfNotNull(
                        item.intervalKm?.let { "${Fmt.number(it)} $unit" },
                        item.intervalMonths?.let { "$it мес." },
                    ).joinToString(" или ")
                    if (interval.isNotBlank()) {
                        Text("Каждые $interval", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(dueText(item, due, approx, unit), style = MaterialTheme.typography.bodySmall, color = statusColor(due.status))
                    val kit = Kits.decode(item.kitJson)
                    if (kit.isNotEmpty()) {
                        Text(
                            "Набор: " + kit.joinToString(" · ") { listOf(it.name, it.brand, it.partNumber).filter { s -> s.isNotBlank() }.joinToString(" ") },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                        )
                    }
                }
                Switch(checked = item.enabled, onCheckedChange = { onToggle(item) })
            }
        }
        if (once.isNotEmpty()) item { GroupTitle("Один раз") }
        items(once, key = { it.first.id }) { (item, due) ->
            Row(
                Modifier.fillMaxWidth().clickable { onEdit(item) }.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = item.done, onCheckedChange = { onToggleDone(item) })
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title, style = MaterialTheme.typography.bodyLarge,
                        color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        textDecoration = if (item.done) TextDecoration.LineThrough else null,
                    )
                    val parts = listOfNotNull(
                        item.dueDate?.let { "до ${Fmt.date(it)}" },
                        item.dueOdometer?.let { "на ${Fmt.number(it)} $unit" + if (odometer > 0 && !item.done) " (осталось ~${Fmt.number(it - odometer)})" else "" },
                    )
                    if (parts.isNotEmpty()) {
                        Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = statusColor(due.status))
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = onTemplate, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text(if (regular.isEmpty()) "Добавить типовой регламент" else "Добавить недостающие типовые пункты")
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 2.dp),
    )
}

private fun dueText(item: MaintenanceItem, due: com.avtojournal.data.DueInfo, approx: Boolean, unit: String): String {
    val a = if (approx) "~" else ""
    return when (due.status) {
        DueStatus.DISABLED -> "Отключено"
        DueStatus.DONE -> "Выполнено"
        DueStatus.UNKNOWN -> if (item.lastDoneDate == null && item.lastDoneOdometer == null)
            "Не отмечено, когда делали в последний раз" else "Недостаточно данных для расчёта"
        else -> {
            val parts = ArrayList<String>()
            due.kmLeft?.let { parts += if (it > 0) "осталось $a${Fmt.number(it)} $unit" else "просрочено на $a${Fmt.number(-it)} $unit" }
            due.daysLeft?.let { parts += if (it >= 0) "через $it дн." else "просрочено на ${-it} дн." }
            val next = listOfNotNull(
                due.dueOdometer?.let { "${Fmt.number(it)} $unit" },
                due.dueDate?.let { Fmt.date(it) },
            ).joinToString(" / ")
            "Следующее: $next — ${parts.joinToString(", ")}"
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaintenanceDialog(
    initial: MaintenanceItem,
    unit: String,
    currentOdometer: Int,
    onSave: (MaintenanceItem) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
    parts: List<PartWithRecord> = emptyList(),
) {
    var title by remember { mutableStateOf(initial.title) }
    var km by remember { mutableStateOf(initial.intervalKm?.toString().orEmpty()) }
    var months by remember { mutableStateOf(initial.intervalMonths?.toString().orEmpty()) }
    var notifyKm by remember { mutableStateOf(initial.notifyKm.toString()) }
    var notifyDays by remember { mutableStateOf(initial.notifyDays.toString()) }
    var hasLast by remember { mutableStateOf(initial.lastDoneDate != null || initial.lastDoneOdometer != null) }
    var lastDate by remember { mutableStateOf(initial.lastDoneDate ?: now()) }
    var lastOdo by remember { mutableStateOf((initial.lastDoneOdometer ?: currentOdometer.takeIf { it > 0 })?.toString().orEmpty()) }
    var enabled by remember { mutableStateOf(initial.enabled) }
    var notes by remember { mutableStateOf(initial.notes) }
    var oneTime by remember { mutableStateOf(initial.oneTime) }
    var useDate by remember { mutableStateOf(initial.dueDate != null || (initial.oneTime && initial.dueOdometer == null)) }
    var dueDate by remember { mutableStateOf(initial.dueDate ?: (now() + 30L * DAY_MS)) }
    var dueOdo by remember { mutableStateOf(initial.dueOdometer?.toString().orEmpty()) }
    var done by remember { mutableStateOf(initial.done) }
    var kit by remember { mutableStateOf(Kits.decode(initial.kitJson)) }
    var askDelete by remember { mutableStateOf(false) }
    val num = KeyboardOptions(keyboardType = KeyboardType.Number)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onDelete == null) "Пункт регламента" else "Изменить пункт") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !oneTime, onClick = { oneTime = false }, label = { Text("Регулярно") })
                    FilterChip(selected = oneTime, onClick = { oneTime = true }, label = { Text("Один раз") })
                }
                OutlinedTextField(
                    title, { title = it },
                    label = { Text(if (oneTime) "Что сделать" else "Работа") },
                    placeholder = { Text(if (oneTime) "Купить щётки" else "Замена масла") }, singleLine = true,
                )
                if (oneTime) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { useDate = !useDate }) {
                        Checkbox(useDate, { useDate = it })
                        Text("К дате")
                    }
                    if (useDate) DateTimeRow(dueDate, { dueDate = it }, showTime = false)
                    OutlinedTextField(
                        dueOdo, { dueOdo = it.filter(Char::isDigit) },
                        label = { Text("К пробегу") }, suffix = { Text(unit) }, singleLine = true, keyboardOptions = num,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { done = !done }) {
                        Checkbox(done, { done = it })
                        Text("Выполнено")
                    }
                } else {
                    Text("Интервал (что наступит раньше):", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(km, { km = it.filter(Char::isDigit) }, label = { Text("Каждые, $unit") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                        OutlinedTextField(months, { months = it.filter(Char::isDigit) }, label = { Text("Мес.") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(0.7f))
                    }
                    Text("Предупредить заранее за:", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(notifyKm, { notifyKm = it.filter(Char::isDigit) }, label = { Text(unit) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                        OutlinedTextField(notifyDays, { notifyDays = it.filter(Char::isDigit) }, label = { Text("дней") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(0.7f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(hasLast, { hasLast = it })
                        Text("Последний раз делали")
                    }
                    if (hasLast) {
                        DateTimeRow(lastDate, { lastDate = it }, showTime = false)
                        OutlinedTextField(lastOdo, { lastOdo = it.filter(Char::isDigit) }, label = { Text("На пробеге") }, suffix = { Text(unit) }, singleLine = true, keyboardOptions = num)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(enabled, { enabled = it })
                        Text("  Напоминать")
                    }
                    // ---- набор запчастей «как в прошлый раз» ----
                    Text("Набор запчастей", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Подставляется в запись, когда вы отмечаете этот пункт. Обновляется сам по последней записи.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    kit.forEachIndexed { i, k ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                listOf(k.name, k.brand, k.partNumber).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { kit = kit.toMutableList().also { it.removeAt(i) } }) { Text("Убрать") }
                        }
                    }
                    val candidates = parts.distinctBy { Installed.key(it.part.name) }
                        .filter { c -> kit.none { Installed.key(it.name) == Installed.key(c.part.name) } }.take(6)
                    if (candidates.isNotEmpty()) {
                        Text("Добавить из истории:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            candidates.forEach { c ->
                                FilterChip(selected = false, onClick = { kit = kit + Kits.fromPart(c.part) }, label = { Text(c.part.name) })
                            }
                        }
                    }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Заметки") })
                if (onDelete != null) {
                    TextButton(onClick = { askDelete = true }) { Text("Удалить пункт", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && (oneTime || parseInt(km) != null || parseInt(months) != null),
                onClick = {
                    onSave(
                        if (oneTime) initial.copy(
                            title = title.trim(), oneTime = true,
                            dueDate = if (useDate) dueDate else null,
                            dueOdometer = parseInt(dueOdo),
                            done = done, enabled = true,
                            notifyDays = 3, notifyKm = 500,
                            notes = notes.trim(),
                        ) else initial.copy(
                            title = title.trim(),
                            oneTime = false,
                            intervalKm = parseInt(km),
                            intervalMonths = parseInt(months),
                            notifyKm = parseInt(notifyKm) ?: 500,
                            notifyDays = parseInt(notifyDays) ?: 7,
                            lastDoneDate = if (hasLast) lastDate else null,
                            lastDoneOdometer = if (hasLast) parseInt(lastOdo) else null,
                            enabled = enabled,
                            kitJson = Kits.encode(kit),
                            notes = notes.trim(),
                        )
                    )
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askDelete && onDelete != null) {
        ConfirmDialog(title = "Удалить пункт?", text = "«$title» будет удалён из регламента.", onConfirm = onDelete, onDismiss = { askDelete = false })
    }
}

// ======================= Документы =======================

@Composable
fun DocumentsTab(documents: List<CarDocument>, onAdd: () -> Unit, onOpen: (String) -> Unit) {
    val t = now()
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item { AddRowButton("Добавить документ", onAdd, Modifier.padding(16.dp)) }
        if (documents.isEmpty()) {
            item {
                EmptyHint(
                    "Храните здесь страховку, техпаспорт, права, «зелёную карту» — с фото и сроком действия. " +
                        "Приложение напомнит заранее, когда срок подходит к концу."
                )
            }
        }
        items(documents, key = { it.id }) { d ->
            val exp = d.expiryDate
            val days = exp?.let { Math.floorDiv(it - t, DAY_MS).toInt() }
            val status = when {
                days == null -> DueStatus.UNKNOWN
                days < 0 -> DueStatus.OVERDUE
                days <= d.notifyDays -> DueStatus.SOON
                else -> DueStatus.OK
            }
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(d.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Description, null, tint = statusColor(status), modifier = Modifier.size(32.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(d.title.ifBlank { d.type }, style = MaterialTheme.typography.bodyLarge)
                    if (d.title.isNotBlank() && d.title != d.type) {
                        Text(d.type, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (d.number.isNotBlank()) Text("№ ${d.number}", style = MaterialTheme.typography.bodySmall)
                    if (exp != null && days != null) {
                        Text(
                            "Действует до ${Fmt.date(exp)} — " +
                                if (days >= 0) "осталось $days дн." else "истёк ${-days} дн. назад",
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColor(status),
                        )
                    } else {
                        Text("Бессрочный", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ======================= Шины =======================

@Composable
fun TiresTab(
    tires: List<TireSet>,
    odometer: Int,
    unit: String,
    onEdit: (TireSet) -> Unit,
    onInstall: (TireSet) -> Unit,
    onRemove: (TireSet) -> Unit,
    onAdd: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item { AddRowButton("Добавить комплект", onAdd) }
        if (tires.isEmpty()) {
            item { EmptyHint("Добавьте комплекты шин: сезон, размер, где хранятся, остаток протектора. При переобувке нажмите «Поставить» — пробег на каждом комплекте посчитается сам.") }
        }
        items(tires, key = { it.id }) { t ->
            val installedOdo = t.installedOdometer
            val current = if (t.installed && installedOdo != null && odometer > installedOdo) odometer - installedOdo else 0
            Card(
                onClick = { onEdit(t) },
                modifier = Modifier.fillMaxWidth(),
                colors = if (t.installed) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                else CardDefaults.cardColors(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            TireSeason.title(t.season) + (if (t.installed) " · на машине" else ""),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (t.installed) TextButton(onClick = { onRemove(t) }) { Text("Снять") }
                        else TextButton(onClick = { onInstall(t) }) { Text("Поставить") }
                    }
                    val name = listOf(t.brand, t.model, t.size).filter { it.isNotBlank() }.joinToString(" · ")
                    if (name.isNotBlank()) Text(name, style = MaterialTheme.typography.bodyMedium)
                    val info = listOfNotNull(
                        t.dotYear?.let { "год выпуска $it" },
                        t.treadMm?.let { "протектор ${Fmt.decimal(it)} мм" },
                        "пробег ~${Fmt.number(t.kmDriven + current)} $unit",
                    ).joinToString(" · ")
                    Text(info, style = MaterialTheme.typography.bodySmall)
                    val installedDate = t.installedDate
                    if (t.installed && installedDate != null) {
                        Text("Стоят с ${Fmt.date(installedDate)}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (!t.installed && t.storage.isNotBlank()) {
                        Text("Хранятся: ${t.storage}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TireDialog(initial: TireSet, onSave: (TireSet) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var season by remember { mutableStateOf(initial.season) }
    var brand by remember { mutableStateOf(initial.brand) }
    var model by remember { mutableStateOf(initial.model) }
    var size by remember { mutableStateOf(initial.size) }
    var year by remember { mutableStateOf(initial.dotYear?.toString().orEmpty()) }
    var storage by remember { mutableStateOf(initial.storage) }
    var tread by remember { mutableStateOf(initial.treadMm?.asInput().orEmpty()) }
    var notes by remember { mutableStateOf(initial.notes) }
    var askDelete by remember { mutableStateOf(false) }
    if (askDelete && onDelete != null) {
        ConfirmDialog(title = "Удалить комплект?", text = "Комплект шин будет удалён.", onConfirm = onDelete, onDismiss = { askDelete = false })
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onDelete == null) "Новый комплект шин" else "Комплект шин") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(TireSeason.SUMMER, TireSeason.WINTER, TireSeason.ALL).forEach { s ->
                        FilterChip(selected = season == s, onClick = { season = s }, label = { Text(TireSeason.title(s)) })
                    }
                }
                OutlinedTextField(brand, { brand = it }, label = { Text("Производитель") }, singleLine = true)
                OutlinedTextField(model, { model = it }, label = { Text("Модель") }, singleLine = true)
                OutlinedTextField(size, { size = it }, label = { Text("Размер") }, placeholder = { Text("205/55 R16") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Год (DOT)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        tread, { tread = it.filter { c -> c.isDigit() || c == '.' || c == ',' } }, label = { Text("Протектор, мм") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(storage, { storage = it }, label = { Text("Где хранятся") }, placeholder = { Text("Гараж / шиномонтаж на …") })
                OutlinedTextField(notes, { notes = it }, label = { Text("Заметки") })
                if (onDelete != null) {
                    TextButton(onClick = { askDelete = true }) { Text("Удалить комплект", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    initial.copy(
                        season = season, brand = brand.trim(), model = model.trim(), size = size.trim(),
                        dotYear = parseInt(year), storage = storage.trim(), treadMm = parseDouble(tread), notes = notes.trim(),
                    )
                )
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

// ======================= Запчасти =======================

@Composable
fun PartsTab(parts: List<PartWithRecord>, currency: String, unit: String, onOpenRecord: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim().lowercase()
    val t = now()
    val filtered = parts.filter { p ->
        q.isEmpty() || listOf(p.part.name, p.part.brand, p.part.partNumber, p.part.shop, p.recordTitle)
            .any { it.lowercase().contains(q) }
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), modifier = Modifier.fillMaxSize()) {
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("Поиск запчасти") },
                placeholder = { Text("Артикул или название") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (query.isNotBlank()) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.avtojournal.ui.PartSearchButton("", "", query.trim())
                    Text(
                        if (filtered.isEmpty()) "в вашей истории не найдено" else "в вашей истории: ${filtered.size}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (parts.isEmpty()) {
            item { EmptyHint("История запчастей пуста. Добавляйте запчасти в записях журнала (блок «Запчасти») — здесь будет видно, что, где и почём покупали, и до какого числа действует гарантия.") }
        }
        items(filtered, key = { it.part.id }) { p ->
            val part = p.part
            Column(
                Modifier.fillMaxWidth().clickable { onOpenRecord(part.recordId) }.padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row {
                    Text(part.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    part.price?.let { Text(Fmt.money(it, currency), style = MaterialTheme.typography.bodyLarge) }
                    com.avtojournal.ui.PartSearchButton(part.name, part.brand, part.partNumber, compact = true)
                }
                val line1 = listOfNotNull(
                    part.brand.ifBlank { null },
                    part.partNumber.ifBlank { null }?.let { "арт. $it" },
                    part.quantity?.let { "${Fmt.decimal(it)} шт." },
                ).joinToString(" · ")
                if (line1.isNotBlank()) Text(line1, style = MaterialTheme.typography.bodySmall)
                Text(
                    listOfNotNull(
                        Fmt.date(p.recordDate),
                        p.recordOdometer?.let { "${Fmt.number(it)} $unit" },
                        part.shop.ifBlank { null }?.let { "магазин: $it" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                part.warrantyUntil?.let { w ->
                    val ok = w >= t
                    Text(
                        "Гарантия до ${Fmt.date(w)}" + if (ok) " — действует" else " — истекла",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
