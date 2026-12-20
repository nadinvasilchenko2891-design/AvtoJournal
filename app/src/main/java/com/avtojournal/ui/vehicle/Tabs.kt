package com.avtojournal.ui.vehicle

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.TireRepair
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
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.IconButton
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import com.avtojournal.ui.StatusChip
import com.avtojournal.ui.StatusColors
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
                AddRowButton("Добавить пункт", onAdd, Modifier.weight(1.15f))
                AddRowButton("Один раз", onAddOnce, Modifier.weight(0.85f))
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
        val active = regular.filter { it.first.enabled }
        val off = regular.filter { !it.first.enabled }
        val overdue = active.filter { it.second.status == DueStatus.OVERDUE }
        if (overdue.isNotEmpty()) item(key = "overdue") {
            val lv = com.avtojournal.data.Health.OVERDUE
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(StatusColors.bg(lv)).padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text("Просрочено: ${overdue.size}", fontWeight = FontWeight.Bold, color = StatusColors.fg(lv))
                Text(overdue.joinToString(", ") { it.first.title }, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        // ---------- сводка: сколько пунктов приложение может считать ----------
        if (active.isNotEmpty() && overdue.isEmpty()) item(key = "summary") {
            val marked = active.count { it.second.status != DueStatus.UNKNOWN }
            val all = marked == active.size
            val lv = if (all) com.avtojournal.data.Health.OK else com.avtojournal.data.Health.EMPTY
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(if (all) StatusColors.bg(lv) else StatusColors.info.copy(alpha = 0.10f)).padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    if (all) "Все сроки считаются" else "Отмечено $marked из ${active.size}",
                    fontWeight = FontWeight.Bold, color = if (all) StatusColors.fg(lv) else StatusColors.info,
                )
                Text(
                    if (all) "Отмечайте работы в журнале — следующий срок посчитается сам."
                    else "Укажите, когда делали в последний раз, — и я начну считать сроки и напоминать.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!all) androidx.compose.material3.LinearProgressIndicator(
                    progress = { marked.toFloat() / active.size }, color = StatusColors.info,
                    trackColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                )
            }
        }
        // ---------- похоже на дубль ----------
        val dups = com.avtojournal.data.HomeLogic.duplicates(items)
        items(dups, key = { "dup-" + it.second.id }) { (keep, extra) ->
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(StatusColors.bg(com.avtojournal.data.Health.SOON)).padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 2.dp)
            ) {
                Text("Похоже на дубль", fontWeight = FontWeight.Bold, color = StatusColors.fg(com.avtojournal.data.Health.SOON))
                Text("«${extra.title}» и «${keep.title}» — одно и то же?", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { onToggle(extra) }) { Text("Оставить «${keep.title}»", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        if (active.isNotEmpty()) item(key = "reg_t") { GroupTitle("Регулярно") }
        if (active.isNotEmpty()) item(key = "reg") {
            Column(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                active.forEach { (item, due) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onEdit(item) }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val (ic, col) = com.avtojournal.ui.itemVisual(com.avtojournal.data.ItemKind.of(item.title))
                        com.avtojournal.ui.IconTile(ic, col, 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            val interval = listOfNotNull(
                                item.intervalKm?.let { "${Fmt.number(it)} $unit" },
                                item.intervalMonths?.let { "$it мес." },
                            ).joinToString(" или ")
                            if (interval.isNotBlank()) {
                                Text("каждые $interval", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (due.status != DueStatus.UNKNOWN) {
                                Text(dueText(item, due, approx, unit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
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
                        Box(Modifier.padding(start = 8.dp)) {
                            when (due.status) {
                                DueStatus.UNKNOWN -> StatusChipBlue("Когда делали? →")
                                DueStatus.OVERDUE -> StatusChip("просрочено", com.avtojournal.data.Health.OVERDUE)
                                DueStatus.SOON -> StatusChip(shortDue(due, approx, unit), com.avtojournal.data.Health.SOON)
                                else -> StatusChip(shortDue(due, approx, unit), com.avtojournal.data.Health.OK)
                            }
                        }
                    }
                }
            }
        }
        if (off.isNotEmpty()) item(key = "off") {
            var show by remember { mutableStateOf(false) }
            Column {
                Row(
                    Modifier.fillMaxWidth().clickable { show = !show }.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
                ) {
                    Text("Выключено (${off.size})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(if (show) "скрыть" else "показать", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (show) off.forEach { (item, _) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onEdit(item) }.padding(horizontal = 20.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item.title, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onToggle(item) }) { Text("Включить") }
                    }
                }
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

/** Короткий статус для метки справа: «через 6 200 км», «через 12 дн.». */
private fun shortDue(due: com.avtojournal.data.DueInfo, approx: Boolean, unit: String): String {
    val a = if (approx) "~" else ""
    val km = due.kmLeft
    val days = due.daysLeft
    return when {
        km != null && (days == null || km / 40 <= days) -> "через $a${Fmt.number(km)} $unit"
        days != null -> com.avtojournal.data.HomeLogic.inDays(days)
        else -> "в порядке"
    }
}

@Composable
private fun StatusChipBlue(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = StatusColors.info,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(StatusColors.info.copy(alpha = 0.11f)).padding(horizontal = 8.dp, vertical = 4.dp),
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
            // коротко: если просрочено — только насколько; иначе — сколько осталось и до какого числа
            val overKm = due.kmLeft?.takeIf { it <= 0 }
            val overDays = due.daysLeft?.takeIf { it < 0 }
            if (overKm != null || overDays != null) {
                "просрочено на " + listOfNotNull(
                    overKm?.let { "$a${Fmt.number(-it)} $unit" },
                    overDays?.let { "${-it} дн." },
                ).joinToString(" и ")
            } else listOfNotNull(
                due.kmLeft?.let { "осталось $a${Fmt.number(it)} $unit" },
                due.dueDate?.let { "до ${Fmt.date(it)}" },
            ).joinToString(" · ")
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
    val dated = documents.filter { it.expiryDate != null }.sortedBy { it.expiryDate }
    val forever = documents.filter { it.expiryDate == null }
    val sum = com.avtojournal.data.HomeLogic.documents(documents, t)
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        if (documents.isEmpty()) {
            item { AddRowButton("Добавить документ", onAdd, Modifier.padding(16.dp)) }
            item {
                EmptyHint(
                    "Храните здесь страховку, техпаспорт, права, «зелёную карту» — с фото и сроком действия. " +
                        "Приложение напомнит заранее, когда срок подходит к концу."
                )
            }
        } else {
            // ---------- общий статус ----------
            item(key = "sum") {
                val lv = sum.level
                val title = when (lv) {
                    com.avtojournal.data.Health.OVERDUE -> "Истёк срок: ${dated.count { it.expiryDate!! < t }}"
                    com.avtojournal.data.Health.SOON -> "Скоро истекает: ${sum.title.substringAfter(": ")}"
                    else -> if (dated.isEmpty()) "Документы без сроков" else "Все документы действуют"
                }
                val sub = when (lv) {
                    com.avtojournal.data.Health.OK -> dated.firstOrNull()?.let { "Ближайший срок: ${(it.title.ifBlank { it.type })} — ${Fmt.date(it.expiryDate!!)}" } ?: "Напоминать нечего"
                    else -> sum.sub
                }
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(StatusColors.bg(lv)).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(StatusColors.solid(lv)), contentAlignment = Alignment.Center) {
                        Text(if (lv == com.avtojournal.data.Health.OK || lv == com.avtojournal.data.Health.EMPTY) "✓" else "!", color = Color.White, fontWeight = FontWeight.ExtraBold)
                    }
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(title, fontWeight = FontWeight.Bold, color = StatusColors.fg(lv))
                        Text(sub, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            // истёк — красная плашка выше; если ещё что-то скоро кончится — оранжевая заранее
            val soonDocs = dated.filter { val d = Math.floorDiv(it.expiryDate!! - t, DAY_MS); d >= 0 && d <= it.notifyDays }
            if (sum.level == com.avtojournal.data.Health.OVERDUE && soonDocs.isNotEmpty()) item(key = "soon") {
                val lv = com.avtojournal.data.Health.SOON
                val first = soonDocs.first()
                val dd = Math.floorDiv(first.expiryDate!! - t, DAY_MS).toInt()
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(StatusColors.bg(lv)).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(StatusColors.solid(lv)), contentAlignment = Alignment.Center) {
                        Text("!", color = Color.White, fontWeight = FontWeight.ExtraBold)
                    }
                    Column(Modifier.padding(start = 10.dp)) {
                        Text("Скоро истекает: ${soonDocs.size}", fontWeight = FontWeight.Bold, color = StatusColors.fg(lv))
                        Text("${first.title.ifBlank { first.type }} — ${com.avtojournal.data.HomeLogic.inDays(dd)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (dated.isNotEmpty()) item(key = "d_t") { GroupTitle("Со сроком") }
            items(dated, key = { it.id }) { d -> DocCard(d, t, onOpen) }
            if (forever.isNotEmpty()) item(key = "f_t") { GroupTitle("Бессрочные") }
            items(forever, key = { it.id }) { d -> DocCard(d, t, onOpen) }
            item { AddRowButton("Добавить документ", onAdd, Modifier.padding(16.dp)) }
        }
    }
}

@Composable
private fun DocCard(d: CarDocument, t: Long, onOpen: (String) -> Unit) {
    val exp = d.expiryDate
    val days = exp?.let { Math.floorDiv(it - t, DAY_MS).toInt() }
    val lv = when {
        days == null -> com.avtojournal.data.Health.EMPTY
        days < 0 -> com.avtojournal.data.Health.OVERDUE
        days <= d.notifyDays -> com.avtojournal.data.Health.SOON
        else -> com.avtojournal.data.Health.OK
    }
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer).clickable { onOpen(d.id) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // на экране документов главное — срок: плашка в цвете срока (бессрочный — серый)
        com.avtojournal.ui.IconTile(
            Icons.Filled.Description,
            if (lv == com.avtojournal.data.Health.EMPTY) com.avtojournal.ui.Palette.other else StatusColors.solid(lv), 40.dp,
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(d.title.ifBlank { d.type }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                d.type.takeIf { d.title.isNotBlank() && d.title != d.type },
                d.number.takeIf { it.isNotBlank() }?.let { "№ $it" },
                exp?.let { "до ${Fmt.date(it)}" },
            ).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            com.avtojournal.data.HomeLogic.docProgress(d, t)?.let { p ->
                // своя полоска: у стандартной в конце рисуется лишняя точка
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxWidth(p.coerceAtLeast(0.03f)).height(5.dp).clip(RoundedCornerShape(3.dp)).background(StatusColors.solid(lv)))
                }
            }
        }
        StatusChip(
            when {
                days == null -> "бессрочный"
                days < 0 -> "истёк"
                else -> com.avtojournal.data.HomeLogic.shortDays(days, exp)
            },
            lv,
        )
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
                        when (t.season) {
                            TireSeason.WINTER -> com.avtojournal.ui.IconTile(Icons.Filled.AcUnit, com.avtojournal.ui.Palette.winter, 40.dp)
                            TireSeason.SUMMER -> com.avtojournal.ui.IconTile(Icons.Filled.WbSunny, com.avtojournal.ui.Palette.summer, 40.dp)
                            else -> com.avtojournal.ui.IconTile(Icons.Filled.TireRepair, com.avtojournal.ui.Palette.tires, 40.dp)
                        }
                        Spacer(Modifier.width(12.dp))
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
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun PartsTab(
    parts: List<PartWithRecord>, currency: String, unit: String,
    onAskParts: (String?) -> Unit = {}, onOpenRequest: (Long) -> Unit = {},
    vehicleId: String = "",
    onOpenRecord: (String) -> Unit,
) {
    val askEnabled by com.avtojournal.ui.LocalAppContainer.current.settings.partsEnabled.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim().lowercase()
    val t = now()
    val filtered = parts.filter { p ->
        q.isEmpty() || listOf(p.part.name, p.part.brand, p.part.partNumber, p.part.shop, p.recordTitle)
            .any { it.lowercase().contains(q) }
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), modifier = Modifier.fillMaxSize()) {
        item(key = "shops") { com.avtojournal.ui.parts.PartsShopsBlock(vehicleId, onAsk = { onAskParts(query.trim().ifBlank { null }) }, onOpen = onOpenRequest) }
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
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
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
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .combinedClickable(
                        onClick = { onOpenRecord(part.recordId) },
                        onLongClick = { com.avtojournal.ui.copyPartArticle(ctx, part.name, part.brand, part.partNumber) },
                        onLongClickLabel = "Скопировать артикул",
                    ).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
            ) {
            val (pic, pcol) = com.avtojournal.ui.itemVisual(com.avtojournal.data.ItemKind.of(part.name + " " + part.brand, isPart = true))
            com.avtojournal.ui.IconTile(pic, pcol, 38.dp, Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                // название на всю ширину, цена — в своей колонке справа (раньше «Натяжитель ремня2 000 ₴» слипалось)
                Text(part.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                val line1 = listOfNotNull(
                    part.brand.ifBlank { null },
                    part.partNumber.ifBlank { null }?.let { "арт. $it" },
                    part.quantity?.let { "${Fmt.decimal(it)} ${com.avtojournal.data.PartUnits.of(part.name)}" },
                ).joinToString(" · ")
                if (line1.isNotBlank()) Text(line1, style = MaterialTheme.typography.bodySmall)
                Text(
                    listOfNotNull(
                        Fmt.date(p.recordDate),
                        p.recordOdometer?.let { "${Fmt.number(it)} $unit" },
                        part.shop.ifBlank { null },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                part.warrantyUntil?.let { w ->
                    val ok = w >= t
                    Text(
                        "Гарантия до ${Fmt.date(w)}" + if (ok) " — действует" else " — истекла",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) StatusColors.fg(com.avtojournal.data.Health.OK) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                part.price?.let { Text(Fmt.money(it, currency), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
                Row {
                    if (askEnabled) IconButton(onClick = { onAskParts(listOf(part.name, part.brand, part.partNumber).filter { it.isNotBlank() }.joinToString(" ")) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Storefront, "Спросить у магазинов", tint = com.avtojournal.ui.Palette.parts, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
            }
    }
}
