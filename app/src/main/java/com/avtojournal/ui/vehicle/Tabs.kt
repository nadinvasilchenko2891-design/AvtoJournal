package com.avtojournal.ui.vehicle

import com.avtojournal.ui.kit.cardShadow
import com.avtojournal.ui.kit.softCard
import com.avtojournal.ui.tour.tourTarget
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
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedButton
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.IconButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    DueStatus.OVERDUE -> StatusColors.fg(com.avtojournal.data.Health.OVERDUE)
    DueStatus.SOON -> StatusColors.fg(com.avtojournal.data.Health.SOON)
    DueStatus.OK -> StatusColors.fg(com.avtojournal.data.Health.OK)
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

// ======================= Регламент =======================

@Composable
fun MaintenanceTab(
    items: List<MaintenanceItem>,
    odometer: Int,
    unit: String,
    onEdit: (MaintenanceItem) -> Unit,
    onHide: (MaintenanceItem) -> Unit,
    onRestore: (MaintenanceItem) -> Unit,
    onToggleDone: (MaintenanceItem) -> Unit,
    onTemplate: () -> Unit,
    onAdd: () -> Unit,
    /** От какого пробега считаем и когда он вписан; нажали — обновить. */
    odometerNote: String? = null,
    onOdometer: () -> Unit = {},
    recommended: List<com.avtojournal.data.Recommended> = emptyList(),
    onRecommended: (com.avtojournal.data.Recommended) -> Unit = {},
) {
    val t = now()
    val order = mapOf(DueStatus.OVERDUE to 0, DueStatus.SOON to 1, DueStatus.OK to 2, DueStatus.UNKNOWN to 3, DueStatus.DISABLED to 4, DueStatus.DONE to 5)
    val regular = items.filter { !it.oneTime }.map { it to Maintenance.due(it, odometer, t) }.sortedWith(
        compareBy<Pair<MaintenanceItem, com.avtojournal.data.DueInfo>> { order[it.second.status] ?: 9 }
            .thenBy { it.second.kmLeft ?: Int.MAX_VALUE }
    )
    val once = items.filter { it.oneTime && it.enabled }.map { it to Maintenance.due(it, odometer, t) }.sortedWith(
        compareBy<Pair<MaintenanceItem, com.avtojournal.data.DueInfo>> { order[it.second.status] ?: 9 }
            .thenBy { it.first.dueDate ?: Long.MAX_VALUE }
    )
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp), modifier = Modifier.fillMaxSize()) {  // место под строку «Пункт скрыт · Отменить»: она не должна закрывать «Скрытые»
        if (odometerNote != null && items.isNotEmpty()) item {
            Row(Modifier.fillMaxWidth().clickable(onClick = onOdometer).padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(odometerNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text("Обновить", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 10.dp))
            }
        }
        if (recommended.isNotEmpty()) item { RecommendedCards(recommended, onRecommended) }
        if (items.isEmpty()) {
            item {
                EmptyHint(
                    "Регламент — это регулярные работы: масло, фильтры, ГРМ… Для каждой задаётся интервал " +
                        "в км и/или месяцах — напомнит то, что наступит раньше. Отмечайте выполненные работы в записи журнала, " +
                        "и следующий срок посчитается сам. Есть и разовые дела: купить щётки, записаться на СТО."
                )
            }
        }
        val active = regular.filter { it.first.enabled }
        val off = items.filter { !it.enabled }.sortedBy { it.title }
        val overdue = active.filter { it.second.status == DueStatus.OVERDUE }
        // ---------- сводка: сколько пунктов приложение может считать ----------
        // подсказка нужна, только пока не у всех пунктов известно, когда делали (V26-6)
        if (active.isNotEmpty() && active.any { it.second.status == DueStatus.UNKNOWN }) item(key = "summary") {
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
                TextButton(onClick = { onHide(extra) }) { Text("Оставить «${keep.title}»", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        if (active.isNotEmpty()) item(key = "reg_t") {
            Row(Modifier.fillMaxWidth().padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { GroupTitle("Регулярно") }
                if (overdue.isNotEmpty()) StatusChip("${overdue.size} просрочено", com.avtojournal.data.Health.OVERDUE)
            }
        }
        if (active.isNotEmpty()) item(key = "reg") {
            Column(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().softCard()
            ) {
                active.forEachIndexed { i, (item, due) ->
                    if (i > 0) RowDivider()
                    Row(
                        Modifier.fillMaxWidth()
                            .then(if (i == 0) Modifier.tourTarget("plan_first") else Modifier)
                            .clickable { onEdit(item) }.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val (ic, col) = com.avtojournal.ui.itemVisual(com.avtojournal.data.ItemKind.of(item.title))
                        com.avtojournal.ui.IconTile(ic, col, 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            // слева — что и как часто, справа — срок; просрочка раньше стояла в строке дважды (V32)
                            Text(item.title, style = com.avtojournal.ui.nameStyle(), maxLines = com.avtojournal.ui.nameLines() + 1, overflow = TextOverflow.Ellipsis)
                            val every = com.avtojournal.data.HomeLogic.intervalText(item.intervalKm, item.intervalMonths, unit)
                            if (every.isNotEmpty()) com.avtojournal.ui.FitText(listOf(every, every.removePrefix("раз в ")), Modifier.padding(top = 1.dp))
                            val kit = Kits.decode(item.kitJson)
                            if (kit.isNotEmpty()) com.avtojournal.ui.FitText(listOf("набор запчастей: ${kit.size}", "набор: ${kit.size}"), color = MaterialTheme.colorScheme.primary)
                        }
                        if (due.status == DueStatus.UNKNOWN) Box(Modifier.padding(start = 8.dp)) { StatusChipBlue("Когда делали? →") }
                        else DueLabel(due, unit)
                    }
                }
            }
        }
        if (once.isNotEmpty()) item { GroupTitle("Один раз") }
        if (once.isNotEmpty()) item(key = "once") {
            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().softCard()) {
                once.forEachIndexed { i, (item, due) ->
                    if (i > 0) RowDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { onEdit(item) }.padding(start = 4.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = item.done, onCheckedChange = { onToggleDone(item) })
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.title, style = com.avtojournal.ui.nameStyle(), maxLines = com.avtojournal.ui.nameLines() + 1, overflow = TextOverflow.Ellipsis,
                                color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                            )
                            val plan = listOfNotNull(item.dueDate?.let { "до ${Fmt.date(it)}" }, item.dueOdometer?.let { "на пробеге ${Fmt.number(it)} $unit" })
                            if (plan.isNotEmpty()) com.avtojournal.ui.FitText(listOfNotNull(plan.joinToString(" · "), item.dueOdometer?.let { "${Fmt.number(it)} $unit" }, plan.first()).distinct())
                        }
                        if (due.status == DueStatus.OK || due.status == DueStatus.SOON || due.status == DueStatus.OVERDUE) DueLabel(due, unit, alt = false)
                    }
                }
            }
        }
        // кнопки «добавить» — под списком: ими пользуются редко, а верх экрана — самое ценное место
        item(key = "add") { AddRowButton("Добавить пункт", onAdd, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) }
        if (regular.isEmpty()) item(key = "template") {
            OutlinedButton(onClick = onTemplate, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                Text("Добавить типовой регламент")
            }
        }
        // ---------- скрытые: не напоминают и не считаются, возвращаются одним нажатием (V35) ----------
        if (off.isNotEmpty()) item(key = "off") {
            var show by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            Column(Modifier.padding(top = 12.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable { show = !show }.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Скрытые (${off.size})", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(if (show) "Свернуть" else "Показать", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                }
                if (show) Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().softCard()) {
                    off.forEachIndexed { i, item ->
                        if (i > 0) RowDivider()
                        Row(
                            Modifier.fillMaxWidth().clickable { onEdit(item) }.padding(start = 14.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = com.avtojournal.ui.nameStyle(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = com.avtojournal.ui.nameLines() + 1, overflow = TextOverflow.Ellipsis)
                                val sub = if (item.oneTime) "один раз" else com.avtojournal.data.HomeLogic.intervalText(item.intervalKm, item.intervalMonths, unit)
                                if (sub.isNotEmpty()) com.avtojournal.ui.FitText(listOf(sub, sub.removePrefix("раз в ")))
                            }
                            TextButton(
                                onClick = { onRestore(item) },
                                modifier = Modifier.semantics { contentDescription = "Вернуть: ${item.title}" },
                            ) { Text("Вернуть") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
    )
}

/** Срок справа: цветом — что наступит раньше, серым — второе условие. */
@Composable
private fun DueLabel(due: com.avtojournal.data.DueInfo, unit: String, alt: Boolean = true) {
    val (main, second) = com.avtojournal.data.HomeLogic.dueShort(due.kmLeft, due.daysLeft, due.dueDate, unit) { Fmt.date(it) }
    Column(Modifier.padding(start = 8.dp), horizontalAlignment = Alignment.End) {
        Text(main, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = statusColor(due.status), maxLines = 1)
        if (alt && second != null) Text(second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun RowDivider() =
    Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)))

@Composable
private fun StatusChipBlue(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = StatusColors.info,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(StatusColors.info.copy(alpha = 0.11f)).padding(horizontal = 8.dp, vertical = 4.dp),
    )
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
    onHide: () -> Unit = {},
    onRestore: () -> Unit = {},
) {
    var title by remember { mutableStateOf(initial.title) }
    var km by remember { mutableStateOf(initial.intervalKm?.toString().orEmpty()) }
    var months by remember { mutableStateOf(initial.intervalMonths?.toString().orEmpty()) }
    var notifyKm by remember { mutableStateOf(initial.notifyKm.toString()) }
    var notifyDays by remember { mutableStateOf(initial.notifyDays.toString()) }
    var hasLast by remember { mutableStateOf(initial.lastDoneDate != null || initial.lastDoneOdometer != null) }
    var lastDate by remember { mutableStateOf(initial.lastDoneDate ?: now()) }
    var lastOdo by remember { mutableStateOf((initial.lastDoneOdometer ?: currentOdometer.takeIf { it > 0 })?.toString().orEmpty()) }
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
                // на виду, сразу под названием: раньше «Удалить» было в самом низу и его не находили (V35)
                if (onDelete != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = if (initial.enabled) onHide else onRestore, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text(if (initial.enabled) "Скрыть" else "Вернуть")
                        }
                        OutlinedButton(onClick = { askDelete = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text("Удалить", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Text(
                        if (initial.enabled) "Скрытый пункт не напоминает и не считается. Вернуть можно в любой момент." else "Пункт скрыт: не напоминает и не считается.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                            done = done,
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
        ConfirmDialog(title = "Удалить пункт?", text = "«${initial.title}» исчезнет из плана насовсем. Записи в журнале и суммы останутся.", confirmText = "Удалить пункт", onConfirm = onDelete, onDismiss = { askDelete = false })
    }
}

// ======================= Документы =======================

@Composable
fun DocumentsTab(documents: List<CarDocument>, onAdd: () -> Unit, onOpen: (String) -> Unit) {
    val t = now()
    val dated = documents.filter { it.expiryDate != null }.sortedBy { it.expiryDate }
    val forever = documents.filter { it.expiryDate == null }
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
            // список и так по срочности — без плашек сверху (V26-2)
            if (dated.isNotEmpty()) item(key = "d_t") { GroupTitle("Со сроком") }
            items(dated, key = { it.id }) { d -> DocCard(d, t, onOpen, first = d === dated.first()) }
            if (forever.isNotEmpty()) item(key = "f_t") { GroupTitle("Бессрочные") }
            items(forever, key = { it.id }) { d -> DocCard(d, t, onOpen, first = dated.isEmpty() && d === forever.first()) }
            item { AddRowButton("Добавить документ", onAdd, Modifier.padding(16.dp)) }
        }
    }
}

@Composable
private fun DocCard(d: CarDocument, t: Long, onOpen: (String) -> Unit, first: Boolean = false) {
    val exp = d.expiryDate
    val days = exp?.let { Math.floorDiv(it - t, DAY_MS).toInt() }
    val lv = when {
        days == null -> com.avtojournal.data.Health.EMPTY
        days < 0 -> com.avtojournal.data.Health.OVERDUE
        days <= d.notifyDays -> com.avtojournal.data.Health.SOON
        else -> com.avtojournal.data.Health.OK
    }
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
            .then(if (first) Modifier.tourTarget("doc_first") else Modifier)
            .softCard().clickable { onOpen(d.id) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // на экране документов главное — срок: плашка в цвете срока (бессрочный — серый)
        com.avtojournal.ui.IconTile(
            Icons.Filled.Description,
            if (lv == com.avtojournal.data.Health.EMPTY) com.avtojournal.ui.Palette.other else StatusColors.solid(lv), 40.dp,
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            val (head, name) = com.avtojournal.data.HomeLogic.docHeadline(d.type, d.title)
            // срок — первым; бессрочному плашка не нужна: он под заголовком «Бессрочные»
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(head, style = com.avtojournal.ui.nameStyle(), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                if (days != null) StatusChip(if (days < 0) "истёк" else com.avtojournal.data.HomeLogic.shortDays(days, exp), lv)
            }
            val until = exp?.let { "до ${Fmt.date(it)}" + if (days != null && days < 0) " · ${-days}\u00A0дн. назад" else "" }
            val number = d.number.takeIf { it.isNotBlank() }?.let { "№\u00A0$it" }
            val lines = if (name == null) listOf(listOfNotNull(until, number)) else listOf(listOfNotNull(until, name), listOfNotNull(number))
            lines.filter { it.isNotEmpty() }.forEach {
                Text(it.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                modifier = Modifier.fillMaxWidth().cardShadow(),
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).tourTarget("parts_search"),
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
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
                    .then(if (p === filtered.first()) Modifier.tourTarget("part_first") else Modifier)
                    .softCard()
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
