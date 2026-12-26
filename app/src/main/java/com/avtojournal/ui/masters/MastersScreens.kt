package com.avtojournal.ui.masters

import com.avtojournal.ui.kit.softCard
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CarRepair
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Phone
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedButton
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.avtojournal.data.Booking
import com.avtojournal.data.BookingBody
import com.avtojournal.data.DueStatus
import com.avtojournal.data.Health
import com.avtojournal.data.Maintenance
import com.avtojournal.data.Master
import com.avtojournal.data.MasterDay
import com.avtojournal.data.MastersApi
import com.avtojournal.data.MastersLogic
import com.avtojournal.data.PartsLogic
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.IconTile
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.StatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val api = MastersApi()
private val MasterColor = Color(0xFFF97316)

@Composable
private fun Card(modifier: Modifier = Modifier, bg: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().softCard(color = bg).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

@Composable
private fun Badge(text: String, fg: Color, bg: Color) {
    Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = fg, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun ContactButtons(name: String, phone: String, address: String, lat: Double?, lon: Double?) {
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (phone.isNotBlank()) OutlinedButton(onClick = {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' }))) }
        }) { Icon(Icons.Filled.Phone, null, Modifier.size(16.dp)); Text(" Позвонить") }
        if (lat != null && lon != null || address.isNotBlank()) OutlinedButton(onClick = {
            val q = if (lat != null && lon != null) "$lat,$lon(${Uri.encode(name)})" else Uri.encode(address)
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))) }
        }) { Icon(Icons.Filled.Directions, null, Modifier.size(16.dp)); Text(" Маршрут") }
    }
}

// ======================= Список мастеров + мои записи =======================

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MastersScreen(vehicleId: String, onBack: () -> Unit, onMaster: (Long) -> Unit, onBooking: (Long) -> Unit) {
    val c = LocalAppContainer.current
    val ctx = LocalContext.current
    var list by remember { mutableStateOf<List<Master>?>(null) }
    var mine by remember { mutableStateOf<List<Booking>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var spec by remember { mutableStateOf<String?>(null) }
    val pilot by c.settings.mastersPilot.collectAsState()
    val here = remember { com.avtojournal.ui.map.lastLocationOf(ctx) }
    LaunchedEffect(vehicleId) {
        withContext(Dispatchers.IO) {
            runCatching { api.masters(c.settings.tgDeviceId, c.settings.tgSecret) }.onSuccess { list = it }.onFailure { error = it.message }
            runCatching { api.mine(vehicleId, c.settings.tgDeviceId, c.settings.tgSecret) }.onSuccess { mine = it }
        }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Записаться к мастеру") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            actions = { if (pilot) Box(Modifier.padding(end = 12.dp)) { Badge("Пилот · Измаил", Color(0xFF7C3AED), Color(0xFF7C3AED).copy(alpha = 0.12f)) } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val all = list
            if (all == null) {
                Text(error ?: "Загружаю…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val specs = all.flatMap { it.specs }.distinct()
                if (specs.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(spec == null, { spec = null }, { Text("Все") })
                    specs.forEach { s -> FilterChip(spec == s, { spec = s }, { Text(s) }) }
                }
                all.filter { spec == null || spec in it.specs }.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().softCard()
                            .clickable { onMaster(m.id) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconTile(Icons.Filled.CarRepair, MasterColor, 42.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(m.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(m.specs.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val d = PartsLogic.distanceKm(here?.latitude, here?.longitude, com.avtojournal.data.ShopInfo(lat = m.lat, lon = m.lon))
                            if (d != null) Text("${Fmt.decimal(d)} км", style = MaterialTheme.typography.bodySmall)
                        }
                        val req = m.next_free.startsWith("только") || m.next_free.startsWith("нет")
                        Badge(m.next_free, if (req) Color(0xFFB54708) else Color(0xFF1B7F3B), if (req) Color(0xFFFFF7ED) else Color(0xFFE6F4EA))
                    }
                }
                if (all.isEmpty()) Text("Мастеров пока нет", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (mine.isNotEmpty()) {
                Text("Мои записи", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 6.dp))
                mine.forEach { b -> BookingRow(b) { onBooking(b.id) } }
            }
        }
    }
}

@Composable
private fun BookingRow(b: Booking, onClick: () -> Unit) {
    val lv = MastersLogic.stateColor(b.state)
    Row(
        Modifier.fillMaxWidth().softCard().clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(b.`when` ?: "время уточняется", fontWeight = FontWeight.Bold)
            Text(b.master.name + " · " + b.items.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Badge(b.state_text, StatusColors.fg(lv), StatusColors.bg(lv))
    }
}

// ======================= Мастер: карточка + заявка =======================

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MasterScreen(vehicleId: String, masterId: Long, onBack: () -> Unit, onBooked: (Long) -> Unit) {
    val c = LocalAppContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var m by remember { mutableStateOf<Master?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val suggestions = remember { mutableStateListOf<Pair<String, String>>() }
    val picked = remember { mutableStateListOf<String>() }
    var own by remember { mutableStateOf("") }
    var day by remember { mutableStateOf<MasterDay?>(null) }
    var part by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf(c.settings.partsName) }
    var phone by remember { mutableStateOf(c.settings.partsPhone) }
    var phoneOk by remember { mutableStateOf(false) }
    var linked by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var carLine by remember { mutableStateOf("") }
    var odo by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(masterId) {
        // что подставить: открытые жалобы и пункты регламента «просрочено / скоро»
        val v = c.repository.getVehicle(vehicleId)
        val records = c.repository.getRecords(vehicleId)
        odo = records.mapNotNull { it.odometer }.maxOrNull()
        v?.let { carLine = PartsLogic.carLine(PartsLogic.carInfo(it)).ifBlank { it.name } + (odo?.let { o -> " · ${Fmt.number(o)} км" } ?: "") }
        val complaints = c.repository.getOpenComplaints(vehicleId).map { it.text }
        val due = c.repository.getMaintenance(vehicleId).map { it to Maintenance.due(it, odo ?: 0) }
        suggestions.clear()
        suggestions.addAll(MastersLogic.suggestions(
            complaints,
            due.filter { it.second.status == DueStatus.OVERDUE }.map { it.first.title },
            due.filter { it.second.status == DueStatus.SOON }.map { it.first.title },
        ))
        picked.clear(); picked.addAll(suggestions.filter { it.second != "по регламенту — скоро" }.map { it.first })
        withContext(Dispatchers.IO) {
            runCatching { api.master(masterId, c.settings.tgDeviceId, c.settings.tgSecret) }.onSuccess { m = it }.onFailure { error = it.message }
            runCatching { api.prefs(c.settings.tgDeviceId, c.settings.tgSecret) }.onSuccess { p ->
                linked = p.linked
                if (p.phone.isNotBlank()) { phone = p.phone; phoneOk = true }
            }
        }
    }
    // номер, подтверждённый в Telegram, подтягиваем, пока экран открыт
    LaunchedEffect(linked, phoneOk) {
        while (linked && !phoneOk) {
            delay(4000)
            withContext(Dispatchers.IO) { runCatching { api.prefs(c.settings.tgDeviceId, c.settings.tgSecret) } }.getOrNull()?.let { p ->
                if (p.phone.isNotBlank()) { phone = p.phone; phoneOk = true }
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(m?.name ?: "Мастер", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
        )
    }) { pad ->
        val mm = m
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (mm == null) {
                Text(error ?: "Загружаю…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Filled.CarRepair, MasterColor, 46.dp)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(mm.name, fontWeight = FontWeight.Bold)
                        Text(mm.specs.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(mm.address, style = MaterialTheme.typography.bodySmall)
                    }
                }
                ContactButtons(mm.name, mm.phone, mm.address, mm.lat, mm.lon)
            }

            Text("Что нужно сделать", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Card {
                suggestions.forEach { (t, why) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { if (t in picked) picked.remove(t) else picked.add(t) }) {
                        Checkbox(t in picked, { if (it) picked.add(t) else picked.remove(t) })
                        Column { Text(t); Text(why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                OutlinedTextField(own, { own = it.take(120) }, label = { Text("Своё: что беспокоит или что сделать") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
            }

            Text("Когда удобно", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            val days = MastersLogic.pickDays(mm.days)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(day == null, { day = null; part = null }, { Text("Когда удобно мастеру") })
                days.forEach { d ->
                    val label = d.title.replaceFirstChar { it.uppercase() } + when (d.state) { "full" -> " · мест нет"; "request" -> " · по заявке"; else -> "" }
                    FilterChip(day?.date == d.date, { day = d; part = d.parts.firstOrNull { it.free > 0 }?.key }, { Text(label) }, enabled = d.state != "full")
                }
            }
            day?.let { d ->
                Card {
                    Text(d.title.replaceFirstChar { it.uppercase() } + (d.hours?.let { " · $it" } ?: ""), fontWeight = FontWeight.Bold)
                    if (d.state == "request" || d.parts.isEmpty()) {
                        Text("На этот день — по заявке: точное время мастер предложит сам.", style = MaterialTheme.typography.bodySmall)
                    } else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        d.parts.forEach { p -> FilterChip(part == p.key, { part = p.key }, { Text(p.title) }, enabled = p.free > 0) }
                    }
                    if (mm.mode == "days") Text("Точное время мастер напишет сам.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Card {
                Text("Мастер увидит: $carLine", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Имя") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    phone, { phone = it.filter { ch -> ch.isDigit() || ch in "+ ()-" }.take(20); phoneOk = false },
                    label = { Text("Телефон — чтобы мастер мог перезвонить") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    supportingText = { if (phoneOk) Text("✓ подтверждён через Telegram") },
                )
                if (linked && !phoneOk) TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { api.askPhone(c.settings.tgDeviceId, c.settings.tgSecret) } }
                        Toast.makeText(ctx, "Откройте Telegram и нажмите «Поделиться номером»", Toast.LENGTH_LONG).show()
                    }
                }) { Text("📱 Подтвердить номер через Telegram") }
            }

            val items = picked.toList() + listOf(own.trim()).filter { it.isNotBlank() }
            Button(
                onClick = {
                    busy = true
                    c.settings.partsName = name.trim(); c.settings.partsPhone = phone.trim()
                    scope.launch {
                        val v = c.repository.getVehicle(vehicleId)
                        val body = BookingBody(
                            master_id = mm.id, items = items, date = day?.date, part = part.takeIf { day != null },
                            name = name.trim(), phone = phone.trim(), vehicle = vehicleId,
                            car = v?.let { MastersLogic.carMap(PartsLogic.carInfo(it), odo) },
                        )
                        val r = withContext(Dispatchers.IO) { runCatching { api.book(body, c.settings.tgDeviceId, c.settings.tgSecret) } }
                        busy = false
                        r.onSuccess { onBooked(it.id) }.onFailure { Toast.makeText(ctx, it.message ?: "Не отправилось", Toast.LENGTH_LONG).show() }
                    }
                },
                enabled = !busy && items.isNotEmpty() && phone.count { it.isDigit() } >= 9,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                else Text("Отправить заявку", fontWeight = FontWeight.Bold)
            }
            Text("Мастер ответит в Telegram-боте: подтвердит, перезвонит или предложит другое время.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ======================= Моя запись =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookingScreen(vehicleId: String, bookingId: Long, onBack: () -> Unit) {
    val c = LocalAppContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var b by remember { mutableStateOf<Booking?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(bookingId) {
        while (true) {
            withContext(Dispatchers.IO) { runCatching { api.booking(bookingId, c.settings.tgDeviceId, c.settings.tgSecret) } }
                .onSuccess { b = it; error = null }.onFailure { error = it.message }
            if (b?.state !in setOf("new", "callback")) break
            delay(20_000)
        }
    }
    fun act(f: () -> Booking) {
        scope.launch {
            withContext(Dispatchers.IO) { runCatching(f) }.onSuccess { b = it }.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_LONG).show() }
        }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Моя запись") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val bb = b
            if (bb == null) { Text(error ?: "Загружаю…"); return@Column }
            val lv = MastersLogic.stateColor(bb.state)
            Card(bg = StatusColors.bg(lv)) {
                Text(
                    when (bb.state) {
                        "confirmed" -> "✅ Запись подтверждена"
                        "proposed" -> "🕒 Мастер предложил другое время"
                        "callback" -> "📞 Мастер перезвонит"
                        "new" -> "⏳ Ждём ответ мастера"
                        "declined" -> "❌ Мастер не сможет принять"
                        else -> bb.state_text.replaceFirstChar { it.uppercase() }
                    },
                    fontWeight = FontWeight.Bold, color = StatusColors.fg(lv),
                )
                bb.`when`?.let { Text(it.replaceFirstChar { ch -> ch.uppercase() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                if (bb.state == "new") Text("Обычно мастер отвечает в течение дня. Ответ придёт в Telegram, если он подключён.", style = MaterialTheme.typography.bodySmall)
                if (bb.state == "declined") Text(bb.note?.let { "Причина: $it. " }.orEmpty() + "Выберите другой день или мастера.", style = MaterialTheme.typography.bodySmall)
                if (bb.delay_min > 0 && bb.state == "confirmed") Text("⏱ Мастер задерживается примерно на ${bb.delay_min} мин", style = MaterialTheme.typography.bodySmall)
            }
            // доп. работа, которую нашёл мастер
            bb.extras.forEach { e ->
                Card(bg = if (e.state == "asked") StatusColors.bg(Health.SOON) else MaterialTheme.colorScheme.surfaceContainer) {
                    Text("🔧 Мастер нашёл ещё работу", fontWeight = FontWeight.Bold)
                    Text(e.text + (e.price?.let { " — ${it.toLong()} ₴" } ?: ""))
                    when (e.state) {
                        "asked" -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(onClick = { act { api.answerExtra(e.id, "y", c.settings.tgDeviceId, c.settings.tgSecret); api.booking(bb.id, c.settings.tgDeviceId, c.settings.tgSecret) } }) { Text("Да") }
                            OutlinedButton(onClick = { act { api.answerExtra(e.id, "l", c.settings.tgDeviceId, c.settings.tgSecret); api.booking(bb.id, c.settings.tgDeviceId, c.settings.tgSecret) } }) { Text("Не сейчас") }
                            OutlinedButton(onClick = { act { api.answerExtra(e.id, "c", c.settings.tgDeviceId, c.settings.tgSecret); api.booking(bb.id, c.settings.tgDeviceId, c.settings.tgSecret) } }) { Text("Позвоню") }
                        }
                        "yes" -> Text("✓ Вы согласовали", style = MaterialTheme.typography.bodySmall)
                        "later" -> Text("Сохранено в План как «рекомендовано мастером»", style = MaterialTheme.typography.bodySmall)
                        else -> Text("Вы позвоните мастеру", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            // «Работа сделана»: в журнал + оценка
            bb.done?.let { d ->
                Card(bg = StatusColors.bg(Health.OK)) {
                    Text("🏁 Работа выполнена", fontWeight = FontWeight.Bold, color = StatusColors.fg(Health.OK))
                    d.lines.forEach { l -> Text("• ${l.name}" + (l.price?.let { " — ${it.toLong()} ₴" } ?: "")) }
                    if (d.lines.isEmpty()) d.ticked.forEach { Text("• $it") }
                    d.total?.let { Text("Итого: ${it.toLong()} ₴", fontWeight = FontWeight.Bold) }
                    d.odometer?.let { Text("Пробег на выезде: $it", style = MaterialTheme.typography.bodySmall) }
                    val key = "booking:${bb.id}"
                    var imported by remember { mutableStateOf(key in c.settings.importedBookings) }
                    if (imported) Text("✓ Есть в журнале — «подтверждено мастером»", style = MaterialTheme.typography.bodySmall)
                    else Button(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) { MasterImport.run(c, vehicleId, bb) }
                            imported = true
                            Toast.makeText(ctx, "Добавлено в журнал", Toast.LENGTH_SHORT).show()
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Добавить в журнал") }
                }
                Card {
                    Text("Как прошёл визит?", fontWeight = FontWeight.Bold)
                    var stars by remember { mutableStateOf(bb.stars ?: 0) }
                    var priceOk by remember { mutableStateOf(bb.price_ok) }
                    Row {
                        (1..5).forEach { n ->
                            Text(if (n <= stars) "★" else "☆", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFF9A825),
                                modifier = Modifier.clickable {
                                    stars = n
                                    scope.launch { withContext(Dispatchers.IO) { runCatching { api.rate(bb.id, n, null, c.settings.tgDeviceId, c.settings.tgSecret) } } }
                                }.padding(end = 6.dp))
                        }
                    }
                    Text("Цена соответствует договорённости?", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(true to "Да", false to "Нет").forEach { (v, t) ->
                            FilterChip(selected = priceOk == v, onClick = {
                                priceOk = v
                                scope.launch { withContext(Dispatchers.IO) { runCatching { api.rate(bb.id, null, v, c.settings.tgDeviceId, c.settings.tgSecret) } } }
                            }, label = { Text(t) })
                        }
                    }
                }
            }
            if (bb.state == "proposed") {
                Button(onClick = { act { api.accept(bb.id, c.settings.tgDeviceId, c.settings.tgSecret) } }, modifier = Modifier.fillMaxWidth()) { Text("✓ Подходит") }
            }
            Card {
                Text(bb.master.name, fontWeight = FontWeight.Bold)
                Text(bb.master.address, style = MaterialTheme.typography.bodySmall)
                Text(bb.items.joinToString("\n") { "• $it" }, style = MaterialTheme.typography.bodyMedium)
                Text(bb.car, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ContactButtons(bb.master.name, bb.master.phone, bb.master.address, bb.master.lat, bb.master.lon)
            }
            if (MastersLogic.isActive(bb)) TextButton(onClick = { act { api.cancel(bb.id, c.settings.tgDeviceId, c.settings.tgSecret) } }) {
                Text(if (bb.state == "proposed") "Не подходит — отменить" else "Отменить запись", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}


/** Перенос отметки мастера «Готово» в журнал: запись + закрытые жалобы + пункты регламента. */
object MasterImport {
    suspend fun run(c: com.avtojournal.AppContainer, vehicleId: String, b: Booking) {
        val key = "booking:${b.id}"
        if (key in c.settings.importedBookings) return
        val complaints = c.repository.getOpenComplaints(vehicleId)
        val maintenance = c.repository.getMaintenance(vehicleId)
        val (rec, closed, _) = MastersLogic.toRecord(b, vehicleId, complaints, maintenance, System.currentTimeMillis())
        c.repository.saveRecord(rec, emptyList(), emptyList(), emptyList(), emptyList(), resolvedComplaints = closed)
        c.settings.markImported(key)
    }
}
