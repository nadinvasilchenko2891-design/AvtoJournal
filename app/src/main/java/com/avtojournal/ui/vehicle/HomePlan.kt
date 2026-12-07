package com.avtojournal.ui.vehicle

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.OilBarrel
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtojournal.data.Budget
import com.avtojournal.data.Complaint
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.MonthSummary
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.RangeInfo
import com.avtojournal.data.Recommended
import com.avtojournal.data.RecordType
import com.avtojournal.data.Signal
import com.avtojournal.data.Vehicle
import com.avtojournal.data.now
import com.avtojournal.ui.AutoSizeText
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.parseDouble
import com.avtojournal.ui.parseInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Warn = Color(0xFFC2410C)
private val Info = Color(0xFF1565C0)

private fun whenText(t: Long): String {
    val days = Math.floorDiv(t - now(), DAY_MS).toInt()
    val wd = SimpleDateFormat("EEEE", Locale("ru")).format(Date(t))
    return when {
        days <= 0 -> "сегодня"
        days == 1 -> "завтра"
        days < 7 -> "примерно в $wd"
        else -> "примерно ${Fmt.date(t)}"
    }
}

// ======================= Главная =======================

@Composable
fun HomeTab(
    vehicle: Vehicle,
    odo: OdometerInfo,
    estimated: Int,
    range: RangeInfo,
    signals: List<Signal>,
    soon: List<SoonItem>,
    openComplaints: Int,
    hasRecords: Boolean,
    unit: String,
    onPhoto: () -> Unit,
    onOdometer: () -> Unit,
    onTank: () -> Unit,
    onSoon: (CarSection) -> Unit,
    onComplaints: () -> Unit,
) {
    val container = LocalAppContainer.current
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item(key = "hero") {
            Column(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(14.dp)
            ) {
                val on = MaterialTheme.colorScheme.onPrimary
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clickable(onClick = onPhoto)) { VehiclePhoto(vehicle, container.photos, 48.dp) }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Пробег", style = MaterialTheme.typography.labelMedium, color = on.copy(alpha = 0.85f))
                        AutoSizeText(
                            if (!odo.hasData) "не указан"
                            else if (estimated - odo.lastOdometer >= 50) "~${Fmt.number(estimated)} $unit"
                            else "${Fmt.number(odo.lastOdometer)} $unit",
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = on, minSize = 14.sp,
                        )
                    }
                    range.rangeKm?.let { r ->
                        Column(Modifier.weight(0.8f)) {
                            Text("Запас хода", style = MaterialTheme.typography.labelMedium, color = on.copy(alpha = 0.85f))
                            AutoSizeText("~${Fmt.number(r)} $unit", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = on, minSize = 14.sp)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    val fill = range.nextFillDate
                    if (fill == null && vehicle.tankVolume == null) {
                        Text(
                            "+ Укажите объём бака — покажу запас хода",
                            style = MaterialTheme.typography.bodySmall, color = on, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f).padding(end = 8.dp).clip(RoundedCornerShape(10.dp))
                                .background(on.copy(alpha = 0.16f)).clickable(onClick = onTank).padding(horizontal = 10.dp, vertical = 10.dp),
                        )
                    } else Text(
                        fill?.let { "Заправка понадобится ${whenText(it)}" } ?: vehicle.plate,
                        style = MaterialTheme.typography.bodySmall, color = on.copy(alpha = 0.9f),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onOdometer,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = on.copy(alpha = 0.18f), contentColor = on),
                    ) { Text("Обновить", fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        if (signals.isNotEmpty()) {
            item(key = "sig_t") { HomeTitle("Сигналы") }
            items(signals, key = { it.key }) { s ->
                Row(
                    Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(12.dp)
                ) {
                    Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(if (s.warn) Warn else Info))
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(s.title, fontWeight = FontWeight.SemiBold)
                        Text(s.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (soon.isNotEmpty() || openComplaints > 0) {
            item(key = "soon_t") { HomeTitle("Скоро") }
            item(key = "soon") {
                Column(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(vertical = 4.dp)
                ) {
                    soon.take(3).forEach { s ->
                        Row(Modifier.fillMaxWidth().clickable { onSoon(s.section) }.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Text(s.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.value, fontWeight = FontWeight.SemiBold, color = if (s.overdue) MaterialTheme.colorScheme.error else Color(0xFFB45309))
                        }
                    }
                    if (openComplaints > 0) {
                        Row(Modifier.fillMaxWidth().clickable(onClick = onComplaints).padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Text("Жалобы к мастеру", modifier = Modifier.weight(1f))
                            Text("открыто: $openComplaints", fontWeight = FontWeight.SemiBold, color = Info)
                        }
                    }
                }
            }
        }
        if (!hasRecords) {
            item { EmptyHint("Нажмите «+» внизу, чтобы записать первую заправку или ТО. Здесь появятся пробег, запас хода и подсказки.") }
        } else if (signals.isEmpty() && soon.isEmpty() && openComplaints == 0) {
            item { EmptyHint("Всё в порядке: срочных дел и тревожных сигналов нет.") }
        }
    }
}

@Composable
private fun HomeTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp),
    )
}

// ======================= Окно «+» =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(
    onRecord: (RecordType) -> Unit,
    onVoice: () -> Unit,
    onPhoto: (String) -> Unit,
    onComplaint: () -> Unit,
    onOil: () -> Unit,
    onDismiss: () -> Unit,
) {
    var photoChoice by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text("Что записать?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            SheetRow(Icons.Filled.LocalGasStation, Color(0xFF2E7D32), "Заправка", "литры, сумма, пробег") { onRecord(RecordType.FUEL) }
            SheetRow(Icons.Filled.Build, Info, "ТО, ремонт, покупка", "работа, запчасти, коды ошибок") { onRecord(RecordType.SERVICE) }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SheetRow(Icons.Filled.Mic, Info, "Сказать голосом", "«Заправил 40 литров дизеля на 2 200»", onVoice)
            if (!photoChoice) {
                SheetRow(Icons.Filled.CameraAlt, Info, "По фото", "одометр, колонка или чек заправки") { photoChoice = true }
            } else {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SheetTile(Icons.Filled.Speed, Info, "Одометр", "пробег с приборки", Modifier.weight(1f)) { onPhoto("odometer") }
                    SheetTile(Icons.Filled.LocalGasStation, Color(0xFF2E7D32), "Колонка, чек", "литры и сумма", Modifier.weight(1f)) { onPhoto("fuel") }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetTile(Icons.Filled.ChatBubbleOutline, Warn, "Жалоба", "стучит, тянет…", Modifier.weight(1f), onComplaint)
                SheetTile(Icons.Filled.OilBarrel, Color(0xFFB45309), "Долив масла", "сколько литров", Modifier.weight(1f), onOil)
            }
        }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, tint: Color, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint)
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SheetTile(icon: ImageVector, tint: Color, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Column(Modifier.padding(start = 8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

// ======================= Жалоба и долив масла =======================

@Composable
fun ComplaintDialog(initial: Complaint, exists: Boolean, unit: String, onSave: (Complaint) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial.text) }
    var notes by remember { mutableStateOf(initial.notes) }
    var resolved by remember { mutableStateOf(initial.resolved) }
    var askDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exists) "Жалоба" else "Жалоба к мастеру") },
        text = {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    text, { text = it }, label = { Text("Что беспокоит") },
                    placeholder = { Text("Стучит справа на кочках") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(notes, { notes = it }, label = { Text("Подробности (когда, при каких условиях)") })
                Text(
                    "Заметили ${Fmt.date(initial.date)}" + (initial.odometer?.let { " на ${Fmt.number(it)} $unit" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (exists) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { resolved = !resolved }) {
                        Checkbox(resolved, { resolved = it })
                        Text("Решено")
                    }
                    TextButton(onClick = { askDelete = true }) { Text("Удалить жалобу", color = MaterialTheme.colorScheme.error) }
                } else {
                    Text(
                        "Покажите список мастеру. После ремонта отметьте жалобу в записи — она закроется.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = {
                onSave(
                    initial.copy(
                        text = text.trim(), notes = notes.trim(), resolved = resolved,
                        resolvedDate = if (resolved) initial.resolvedDate ?: now() else null,
                        resolvedRecordId = if (resolved) initial.resolvedRecordId else null,
                    )
                )
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askDelete) ConfirmDialog(title = "Удалить жалобу?", text = "«$text» будет удалена.", onConfirm = onDelete, onDismiss = { askDelete = false })
}

@Composable
fun OilDialog(estimated: Int, unit: String, currency: String, onSave: (Double, Double, Int?) -> Unit, onDismiss: () -> Unit) {
    var liters by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var odo by remember { mutableStateOf(if (estimated > 0) estimated.toString() else "") }
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Долив масла") },
        text = {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(liters, { liters = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("Сколько долили") }, suffix = { Text("л") }, singleLine = true, keyboardOptions = dec)
                OutlinedTextField(odo, { odo = it.filter(Char::isDigit) }, label = { Text("Пробег") }, suffix = { Text(unit) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(cost, { cost = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("Стоимость (необязательно)") }, suffix = { Text(currency) }, singleLine = true, keyboardOptions = dec)
                Text(
                    "Приложение посчитает расход масла на 1000 $unit и подскажет, если он растёт.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = (parseDouble(liters) ?: 0.0) > 0, onClick = {
                onSave(parseDouble(liters) ?: 0.0, parseDouble(cost) ?: 0.0, parseInt(odo))
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

// ======================= План =======================

enum class PlanPage(val title: String) { MAINTENANCE("Регламент"), BUDGET("Бюджет"), COMPLAINTS("Жалобы") }

@Composable
fun PlanHeader(page: PlanPage, openComplaints: Int, onPage: (PlanPage) -> Unit) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlanPage.entries.forEach { p ->
            FilterChip(
                selected = page == p, onClick = { onPage(p) },
                label = { Text(if (p == PlanPage.COMPLAINTS && openComplaints > 0) "${p.title} · $openComplaints" else p.title) },
            )
        }
    }
}

@Composable
fun RecommendedCards(list: List<Recommended>, onSetup: (Recommended) -> Unit) {
    if (list.isEmpty()) return
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Рекомендуемые", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        list.forEach { r ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.question, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOfNotNull(r.km?.let { "каждые ${Fmt.number(it)} км" }, r.months?.let { "$it мес." }).joinToString(" или "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onSetup(r) }) { Text("Настроить") }
            }
        }
    }
}

@Composable
fun BudgetView(b: Budget, currency: String, onAddMaintenance: () -> Unit) {
    val months = remember { (0..11).map { Fmt.month(com.avtojournal.data.MonthSummaries.monthStart(it)).take(3) } }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(14.dp)) {
                Text("Бюджет на 12 месяцев", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("~${Fmt.money(b.total, currency)}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (b.total > 0) Text("откладывайте ~${Fmt.money(b.total / 12, currency)} в месяц", style = MaterialTheme.typography.bodySmall)
                b.fuelPerMonth?.let { Text("плюс топливо ~${Fmt.money(it, currency)} в месяц", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val max = b.perMonth.maxOrNull()?.takeIf { it > 0 } ?: 1.0
                Row(Modifier.fillMaxWidth().height(56.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                    b.perMonth.forEach { v ->
                        Box(
                            Modifier.weight(1f).fillMaxHeight((v / max).toFloat().coerceAtLeast(0.04f))
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (v == b.perMonth.max() && v > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    months.forEach { m -> Text(m, fontSize = 8.sp, modifier = Modifier.weight(1f), maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        if (b.items.isEmpty()) {
            item {
                EmptyHint("Бюджет складывается из регламента и документов со сроком. Отметьте в регламенте, когда что делали последний раз, — и здесь появится прогноз трат.")
                TextButton(onClick = onAddMaintenance) { Text("Открыть регламент") }
            }
        }
        items(b.items) { i ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(i.title)
                    Text("${Fmt.month(i.date)} · ${i.source}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(i.cost?.let { "~${Fmt.money(it, currency)}" } ?: "цена ?", fontWeight = FontWeight.SemiBold)
            }
        }
        if (b.unknown > 0) {
            item {
                Text(
                    "«цена ?» — ещё не было записи с этой работой. После первой записи цена подставится сама.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun ComplaintsView(list: List<Complaint>, unit: String, onAdd: () -> Unit, onEdit: (Complaint) -> Unit) {
    var showResolved by rememberSaveable { mutableStateOf(false) }
    val open = list.filter { !it.resolved }
    val done = list.filter { it.resolved }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item { AddRowButton("Добавить жалобу", onAdd, Modifier.padding(16.dp)) }
        if (list.isEmpty()) {
            item {
                EmptyHint(
                    "Заметили, что что-то стучит или тянет? Запишите сразу — жалобы копятся здесь. " +
                        "На СТО откройте этот список и покажите мастеру. После ремонта отметьте жалобу в записи."
                )
            }
        }
        items(open, key = { it.id }) { c -> ComplaintRow(c, unit) { onEdit(c) } }
        if (done.isNotEmpty()) {
            item {
                TextButton(onClick = { showResolved = !showResolved }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(if (showResolved) "Скрыть решённые" else "Решённые: ${done.size}")
                }
            }
            if (showResolved) items(done, key = { it.id }) { c -> ComplaintRow(c, unit) { onEdit(c) } }
        }
    }
}

@Composable
private fun ComplaintRow(c: Complaint, unit: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text(
            c.text, fontWeight = FontWeight.SemiBold,
            textDecoration = if (c.resolved) TextDecoration.LineThrough else null,
            color = if (c.resolved) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            listOfNotNull(
                "с ${Fmt.date(c.date)}",
                c.odometer?.let { "${Fmt.number(it)} $unit" },
                if (c.resolved) c.resolvedDate?.let { "решено ${Fmt.date(it)}" } ?: "решено" else null,
                c.notes.ifBlank { null },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ======================= Итоги месяца =======================

@Composable
fun MonthTab(build: (Int) -> MonthSummary, vehicle: Vehicle, currency: String, unit: String) {
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val m = remember(offset, build) { build(offset) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Предыдущий месяц") }
            Text(Fmt.month(m.start), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { if (offset < 0) offset++ }, enabled = offset < 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Следующий месяц") }
        }
        if (m.count == 0) {
            EmptyHint("В этом месяце записей нет.")
            return@Column
        }
        MonthCard {
            Text("Потрачено", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Fmt.money(m.total, currency), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            fun cmp(o: Double?, label: String) = o?.takeIf { it > 0 }?.let {
                val d = m.total - it
                "${if (d >= 0) "на ${Fmt.money(d, currency)} больше" else "на ${Fmt.money(-d, currency)} меньше"}, чем $label"
            }
            listOfNotNull(cmp(m.prevMonth, "в прошлом месяце"), cmp(m.sameMonthLastYear, "в этом месяце год назад")).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }
        MonthCard {
            Text("Из чего сложилось", style = MaterialTheme.typography.titleSmall)
            m.byType.forEach { (t, v) ->
                Row(Modifier.padding(top = 4.dp)) { Text(t.title, modifier = Modifier.weight(1f)); Text(Fmt.money(v, currency), fontWeight = FontWeight.SemiBold) }
            }
            m.biggest?.let { b ->
                Text("Самая крупная трата: ${b.title} — ${Fmt.money(b.cost, currency)} (${Fmt.date(b.date)})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (m.km != null) {
            MonthCard {
                Text("Пробег", style = MaterialTheme.typography.titleSmall)
                val days = ((m.end - m.start) / DAY_MS).toInt().coerceAtLeast(1)
                Text("${Fmt.number(m.km)} $unit · ~${Fmt.number(m.km / days)} $unit в день")
                m.costPerKm?.let { Text("Каждый $unit обошёлся в ${Fmt.money2(it, currency)}", style = MaterialTheme.typography.bodySmall) }
            }
        }
        if (m.prices.isNotEmpty()) {
            MonthCard {
                Text("Цена топлива", style = MaterialTheme.typography.titleSmall)
                m.prices.forEach { p ->
                    val name = if (vehicle.isBiFuel) vehicle.fuelName(p.kind) else (vehicle.fuelType.ifBlank { "Топливо" })
                    val ch = listOfNotNull(
                        p.monthPct?.let { "${if (it >= 0) "+" else ""}$it% за месяц" },
                        p.yearPct?.let { "${if (it >= 0) "+" else ""}$it% за год" },
                    ).joinToString(", ")
                    Row(Modifier.padding(top = 4.dp)) {
                        Text(name, modifier = Modifier.weight(1f))
                        Text(Fmt.money2(p.price, currency) + if (ch.isNotBlank()) "  ($ch)" else "", fontWeight = FontWeight.SemiBold)
                    }
                }
                m.cheapest?.let { c ->
                    Text("Самая выгодная АЗС: ${c.name} — ${Fmt.money2(c.avgPrice, currency)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
                m.saving?.let { s ->
                    Text("Заправляясь только там, сэкономили бы ~${Fmt.money(s, currency)}", style = MaterialTheme.typography.bodySmall, color = Color(0xFF2E7D32))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MonthCard(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(14.dp)) { content() }
}
