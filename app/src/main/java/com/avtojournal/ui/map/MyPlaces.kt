package com.avtojournal.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.avtojournal.data.CarRecord
import com.avtojournal.data.MapLogic
import com.avtojournal.data.MyMasters
import com.avtojournal.data.MyPoint
import com.avtojournal.data.Place
import com.avtojournal.data.PlaceKind
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.IconTile
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.SectionTitle
import com.avtojournal.ui.kit.Button
import com.avtojournal.ui.kit.FilterChip
import com.avtojournal.ui.kit.OutlinedButton
import com.avtojournal.ui.kit.OutlinedTextField
import com.avtojournal.ui.kit.TextButton
import com.avtojournal.ui.kit.softCard
import com.avtojournal.ui.nameLines
import com.avtojournal.ui.nameStyle
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/** Цвет моих точек — розовый: таких на общей карте нет. */
val MyPointColor = Color(0xFFDB2777)

private val masterColors = listOf(0xFF2563EB, 0xFF0F766E, 0xFFB45309, 0xFF7C3AED, 0xFFD97706, 0xFF0284C7).map { Color(it) }

/** У каждого мастера свой цвет, чтобы двух Саш было легче различать. */
fun masterColor(p: Place): Color = masterColors[Math.floorMod(p.id.hashCode(), masterColors.size)]

/** «мая 2026» — месяц в родительном падеже: «до мая 2026». */
private fun monthOf(t: Long) = SimpleDateFormat("MMMM yyyy", Locale("ru")).format(Date(t))

private fun works(n: Int): String {
    val a = n % 100; val b = n % 10
    return "$n " + when { a in 11..14 -> "работ"; b == 1 -> "работа"; b in 2..4 -> "работы"; else -> "работ" }
}

internal fun dial(ctx: Context, phone: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' }))) }
}

/**
 * Где я сейчас — свежо, а не «где был час назад»: по старой отметке мастер попал бы не в те гаражи.
 * null — телефон не смог определить место за 15 секунд.
 */
@SuppressLint("MissingPermission")
suspend fun freshLocation(ctx: Context): Location? {
    if (!hasLocationOf(ctx)) return null
    lastLocationOf(ctx)?.takeIf { System.currentTimeMillis() - it.time < 60_000 }?.let { return it }
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
    return withTimeoutOrNull(15_000) {
        suspendCancellableCoroutine { cont ->
            val l = object : android.location.LocationListener {
                override fun onLocationChanged(location: Location) { lm.removeUpdates(this); if (cont.isActive) cont.resume(location) }
                // на Android 8–10 эти методы обязательны, иначе падение
                @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }
            cont.invokeOnCancellation { runCatching { lm.removeUpdates(l) } }
            runCatching { lm.requestLocationUpdates(provider, 0L, 0f, l, android.os.Looper.getMainLooper()) }
                .onFailure { if (cont.isActive) cont.resume(null) }
        }
    }
}

/** Кнопка «Я сейчас у него»: спросит разрешение, найдёт место; рядом уже есть моя точка — возьмёт её, иначе спросит название. */
@Composable
fun rememberHere(points: List<MyPoint>, defaultName: String, onPoint: (MyPoint) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<MyPoint?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun find() {
        if (busy) return
        busy = true
        Toast.makeText(ctx, "Определяю, где вы…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val l = try { freshLocation(ctx) } finally { busy = false }
            if (l == null) {
                Toast.makeText(ctx, "Не удалось определить место. Включите геолокацию или поставьте точку на карте", Toast.LENGTH_LONG).show()
                return@launch
            }
            val near = MyMasters.nearPoint(points, l.latitude, l.longitude)
            if (near != null) {
                Toast.makeText(ctx, "Это ваша точка «${near.name}»", Toast.LENGTH_SHORT).show()
                onPoint(near)
            } else draft = MyPoint(name = defaultName, lat = l.latitude, lon = l.longitude)
        }
    }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { res -> if (res.values.any { it }) find() }
    draft?.let { d -> PointDialog(d, emptyList(), exists = false, onSave = { draft = null; onPoint(it) }, onDelete = {}, onDismiss = { draft = null }) }
    return {
        if (hasLocationOf(ctx)) find()
        else ask.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
    }
}

// ======================= Поле «Кто делал» =======================

/** Подсказки под полем: мастера и «Новый». Один вид в записи и в карточке точки. */
@Composable
private fun MasterSuggestions(
    query: String, places: List<Place>, points: List<MyPoint>, usage: Map<String, Int>, records: List<CarRecord>,
    onPick: (Place) -> Unit, onNew: (String) -> Unit,
) {
    val list = MyMasters.suggest(query, places, usage, limit = 3)
    val q = query.trim()
    if (list.isEmpty() && q.isEmpty()) return
    val twin = places.any { it.kind == PlaceKind.SERVICE && it.name.trim().equals(q, ignoreCase = true) }
    Column(Modifier.padding(top = 4.dp).fillMaxWidth().softCard()) {
        list.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clickable { onPick(p) }.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconTile(Icons.Filled.Person, masterColor(p), 36.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(p.name, style = nameStyle())
                    val sub = listOf(MyMasters.does(MyMasters.records(p, records)), MyMasters.where(p, points)).filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        if (q.isNotEmpty()) Row(
            Modifier.fillMaxWidth().clickable { onNew(q) }.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(Icons.Filled.Add, MaterialTheme.colorScheme.primary, 36.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (twin) "Другой «$q»" else "Новый: «$q»", style = nameStyle(), color = MaterialTheme.colorScheme.primary)
                Text(
                    if (twin) "ещё один мастер с таким же именем" else "телефон и место можно добавить потом",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * «Кто делал»: одно поле. Набрали «Са» — видны все Саши, чем занимаются и где.
 * [chosen] — мастер уже выбран (или создаётся новый), подсказки не нужны.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MasterField(
    value: String, chosen: Boolean, where: String, highlight: Boolean,
    places: List<Place>, points: List<MyPoint>, usage: Map<String, Int>, records: List<CarRecord>,
    onText: (String) -> Unit, onPick: (Place) -> Unit, onNew: (String) -> Unit, onPoint: (MyPoint) -> Unit,
) {
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val here = rememberHere(points, value.trim(), onPoint)
    // дописали имя целиком (или сказали голосом), и такой мастер один — это он
    androidx.compose.runtime.LaunchedEffect(focused, value) {
        if (!focused && !chosen && value.isNotBlank())
            places.filter { it.kind == PlaceKind.SERVICE && it.name.trim().equals(value.trim(), ignoreCase = true) }.singleOrNull()?.let(onPick)
    }
    // клавиатура закрывала второго Сашу и «Новый»: поднимаем поле вместе со всеми подсказками
    val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val open = focused && !chosen
    // клавиатура выезжает не сразу: каждый раз, как изменилась её высота, поднимаем заново
    val ime = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)
    androidx.compose.runtime.LaunchedEffect(open, value, ime) {
        if (open) { kotlinx.coroutines.delay(200); bring.bringIntoView() }
    }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).bringIntoViewRequester(bring)) {
        OutlinedTextField(
            value = value, onValueChange = onText, label = { Text("Кто делал") }, placeholder = { Text("Мастер или СТО") },
            singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            colors = if (highlight) com.avtojournal.ui.kit.filledByAppColors() else androidx.compose.material3.OutlinedTextFieldDefaults.colors(),
        )
        if (open) MasterSuggestions(
            value, places, points, usage, records,
            onPick = { onPick(it); focus.clearFocus() }, onNew = { onNew(it); focus.clearFocus() },
        )
        if (value.isNotBlank() && (chosen || !focused)) {
            if (where.isNotBlank()) Text(
                where, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, top = 4.dp),
            ) else TextButton(onClick = here) {
                Icon(Icons.Filled.MyLocation, null, Modifier.padding(end = 8.dp))
                Text("Я сейчас у него")
            }
        }
    }
}

// ======================= Моя точка =======================

/** Новая точка или правка: название, заметка, для каких машин. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PointDialog(initial: MyPoint, vehicles: List<Vehicle>, exists: Boolean, onSave: (MyPoint) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var notes by remember { mutableStateOf(initial.notes) }
    var cars by remember { mutableStateOf(initial.vehicles()) }
    var askDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exists) "Моя точка" else "Новая моя точка") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it }, label = { Text("Название места") }, placeholder = { Text("Гаражи, Болградская") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(notes, { notes = it }, label = { Text("Заметка") }, modifier = Modifier.fillMaxWidth())
                if (vehicles.size > 1) {
                    Text("Показывать на карте", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = cars.isEmpty(), onClick = { cars = emptySet() }, label = { Text("Для всех машин") })
                        vehicles.forEach { v ->
                            FilterChip(selected = v.id in cars, onClick = { cars = if (v.id in cars) cars - v.id else cars + v.id }, label = { Text(v.name) })
                        }
                    }
                }
                Text(
                    "Видна только вам. На сервер не отправляется, сохраняется в вашей копии.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (exists) TextButton(onClick = { askDelete = true }) { Text("Удалить точку", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(initial.copy(name = name.trim(), notes = notes.trim(), vehicleIds = cars.joinToString(",")))
            }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askDelete) ConfirmDialog(
        title = "Удалить точку?",
        text = "«${initial.name}» исчезнет с карты. Мастера и вся их история останутся.",
        onConfirm = onDelete, onDismiss = { askDelete = false },
    )
}

/** Содержимое карточки моей точки: кто здесь работает, кто был раньше. */
@Composable
fun PointCard(
    point: MyPoint, me: Pair<Double, Double>?, vehicles: List<Vehicle>, onOpenPlace: (String) -> Unit, onClosed: () -> Unit,
) {
    val ctx = LocalContext.current
    val c = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val places by remember { c.repository.observePlaces() }.collectAsStateWithLifecycle(emptyList())
    val points by remember { c.repository.observePoints() }.collectAsStateWithLifecycle(emptyList())
    val records by remember { c.repository.observeAllRecords() }.collectAsStateWithLifecycle(emptyList())
    val currency by c.settings.currency.collectAsStateWithLifecycle()
    var edit by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    val now = MyMasters.at(point, places, records)
    val former = MyMasters.formerAt(point, places)

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Text(point.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        val forCars = vehicles.filter { it.id in point.vehicles() }.joinToString(", ") { it.name }
        Text(
            listOfNotNull(
                me?.let { MapLogic.distanceText(MapLogic.distanceM(it.first, it.second, point.lat, point.lon)) },
                "моя точка", if (vehicles.size < 2) null else if (forCars.isBlank()) "для всех машин" else forCars,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (point.notes.isNotBlank()) Text(point.notes, modifier = Modifier.padding(top = 6.dp))
        if (now.isNotEmpty()) SectionTitle("Кто здесь работает")
        now.forEach { p ->
            val own = MyMasters.records(p, records)
            MasterRow(p, MyMasters.does(own), own.firstOrNull(), currency) { onOpenPlace(p.id) }
        }
        TextButton(onClick = { add = true }) { Text("+ Добавить мастера") }
        if (former.isNotEmpty()) {
            SectionTitle("Раньше здесь был")
            former.forEach { (p, until) ->
                val own = MyMasters.records(p, records)
                MasterRow(
                    p, listOf(MyMasters.does(own), "до ${monthOf(until)}").filter { it.isNotBlank() }.joinToString(" · "),
                    own.firstOrNull { it.pointId == point.id }, currency, faded = true,
                ) { onOpenPlace(p.id) }
            }
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { navigateTo(ctx, point.lat, point.lon, point.name) }, modifier = Modifier.weight(1f)) { Text("Поехали") }
            OutlinedButton(onClick = { edit = true }, modifier = Modifier.weight(1f)) { Text("Изменить") }
        }
    }
    if (edit) PointDialog(
        point, vehicles, exists = true,
        onSave = { edit = false; scope.launch { c.repository.savePoint(it) } },
        onDelete = { edit = false; scope.launch { c.repository.deletePoint(point.id); onClosed() } },
        onDismiss = { edit = false },
    )
    if (add) AddMasterDialog(point, places, points, records, onDismiss = { add = false })
}

@Composable
private fun MasterRow(p: Place, sub: String, last: CarRecord?, currency: String, faded: Boolean = false, onClick: () -> Unit) {
    val alpha = if (faded) 0.72f else 1f
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(Icons.Filled.Person, masterColor(p).copy(alpha = alpha), 40.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(p.name, style = nameStyle(), maxLines = nameLines())
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (last != null) Column(horizontalAlignment = Alignment.End) {
            val money = Fmt.moneyShort(last.cost, currency)
            if (money.isNotBlank()) Text(money, fontWeight = FontWeight.Bold)
            Text(Fmt.date(last.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** «+ Добавить мастера» в точку: из своих (переедет сюда) или новый. */
@Composable
private fun AddMasterDialog(point: MyPoint, places: List<Place>, points: List<MyPoint>, records: List<CarRecord>, onDismiss: () -> Unit) {
    val repo = LocalAppContainer.current.repository
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    val others = places.filter { it.pointId != point.id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Кто здесь работает") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    name, { name = it }, label = { Text("Имя мастера") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                MasterSuggestions(
                    name, others, points, emptyMap(), records,
                    onPick = { p -> scope.launch { repo.movePlace(p.id, point); onDismiss() } },
                    onNew = { n -> scope.launch { repo.savePlace(Place(name = n, kind = PlaceKind.SERVICE, pointId = point.id)); onDismiss() } },
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Список «Мои»: точки и места общей карты, которые я добавил к себе. */
@Composable
fun MyPointList(
    points: List<MyPoint>, places: List<Place>, linked: List<com.avtojournal.data.MapPlace>, from: Pair<Double, Double>,
    onPoint: (MyPoint) -> Unit, onPlace: (com.avtojournal.data.MapPlace) -> Unit,
) {
    fun dist(la: Double, lo: Double) = MapLogic.distanceM(from.first, from.second, la, lo)
    LazyColumn(contentPadding = PaddingValues(16.dp, 48.dp, 16.dp, 24.dp), modifier = Modifier.fillMaxSize()) {
        if (points.isEmpty() && linked.isEmpty()) item {
            Text("Своих точек пока нет. Подержите палец на карте — там, где ваш мастер, гараж или мойка.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(points.sortedBy { dist(it.lat, it.lon) }, key = { "my_" + it.id }) { p ->
            val who = places.filter { it.pointId == p.id }
            MyListRow(if (who.isEmpty()) Icons.Filled.Star else Icons.Filled.Person, MyPointColor, p.name,
                (listOf(MapLogic.distanceText(dist(p.lat, p.lon))) + who.map { it.name }).joinToString(" · ")) { onPoint(p) }
        }
        items(linked.sortedBy { dist(it.lat, it.lon) }, key = { "map_" + it.id }) { p ->
            MyListRow(Icons.Filled.Place, Color(com.avtojournal.data.MapKinds.of(p.kind).color), MapLogic.title(p),
                MapLogic.distanceText(dist(p.lat, p.lon))) { onPlace(p) }
        }
    }
}

@Composable
private fun MyListRow(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, color, 40.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = nameStyle(), maxLines = nameLines())
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ======================= Карточка мастера =======================

/** Мастер или СТО: где сейчас, что делал, где работал раньше. История — по всем машинам. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyMasterScreen(placeId: String, onBack: () -> Unit, onOpenRecord: (vehicleId: String, recordId: String) -> Unit) {
    val ctx = LocalContext.current
    val c = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val places by remember { c.repository.observePlaces() }.collectAsStateWithLifecycle(emptyList())
    val points by remember { c.repository.observePoints() }.collectAsStateWithLifecycle(emptyList())
    val records by remember { c.repository.observeAllRecords() }.collectAsStateWithLifecycle(emptyList())
    val vehicles by remember { c.repository.observeVehicles() }.collectAsStateWithLifecycle(emptyList())
    val currency by c.settings.currency.collectAsStateWithLifecycle()
    val unit by c.settings.distanceUnit.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf(false) }
    var split by remember { mutableStateOf(false) }
    val p = places.firstOrNull { it.id == placeId }
    val own = remember(p, records) { if (p == null) emptyList() else MyMasters.records(p, records) }
    val point = points.firstOrNull { it.id == p?.pointId }
    val spot = point?.let { it.lat to it.lon } ?: p?.lat?.let { la -> p.lon?.let { la to it } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(p?.name.orEmpty(), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        val total = Fmt.moneyShort(own.sumOf { it.cost }, currency)
                        val sum = works(own.size) + if (total.isBlank()) "" else ", $total"
                        val does = MyMasters.does(own)
                        if (own.isNotEmpty()) com.avtojournal.ui.FitText(
                            if (does.isBlank()) listOf(sum) else listOf("$does · $sum", "${does.substringBefore(',')} · $sum", sum)
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    if (p != null) {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Действия") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Изменить имя, телефон") }, onClick = { menu = false; edit = true })
                            if (own.size > 1) DropdownMenuItem(text = { Text("Это разные люди — разделить") }, onClick = { menu = false; split = true })
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (p == null) return@Scaffold
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            Row(Modifier.padding(top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { if (p.phone.isBlank()) edit = true else dial(ctx, p.phone) }, modifier = Modifier.weight(1f)) {
                    Text(if (p.phone.isBlank()) "+ Телефон" else "Позвонить")
                }
                OutlinedButton(enabled = spot != null, onClick = { spot?.let { navigateTo(ctx, it.first, it.second, p.name) } }, modifier = Modifier.weight(1f)) { Text("Поехали") }
            }
            val where = MyMasters.where(p, points)
            Row(Modifier.fillMaxWidth().softCard().padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.Filled.Place, MyPointColor, 40.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Где сейчас", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(where.ifBlank { "не отмечено" }, style = nameStyle())
                }
                TextButton(onClick = { move = true }) { Text(if (where.isBlank()) "Отметить" else "Переехал") }
            }
            if (p.notes.isNotBlank()) Text(p.notes, modifier = Modifier.padding(top = 10.dp))

            SectionTitle("Что делал")
            if (own.isEmpty()) Text("Записей пока нет. Выберите его в записи — в поле «Кто делал».", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Column(Modifier.fillMaxWidth().softCard()) {
                own.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().clickable { onOpenRecord(r.vehicleId, r.id) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(r.title, style = nameStyle(), maxLines = nameLines(), overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    Fmt.date(r.date), r.odometer?.let { "${Fmt.number(it)} $unit" },
                                    if (vehicles.size > 1) vehicles.firstOrNull { it.id == r.vehicleId }?.name else null,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            r.workWarrantyUntil?.let { w ->
                                val on = w >= System.currentTimeMillis()
                                Text(
                                    if (on) "Гарантия на работу до ${Fmt.date(w)}" else "Гарантия закончилась ${Fmt.date(w)}",
                                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                                    color = if (on) com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK) else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(Fmt.moneyShort(r.cost, currency), fontWeight = FontWeight.Bold)
                    }
                }
            }
            val moves = MyMasters.moves(p).reversed()
            if (moves.isNotEmpty()) {
                SectionTitle("Где работал раньше")
                Column(Modifier.fillMaxWidth().softCard()) {
                    moves.forEach { m ->
                        val name = points.firstOrNull { it.id == m.pointId }?.name ?: m.name
                        val n = own.count { if (m.pointId.isNotBlank()) it.pointId == m.pointId else it.placeWhere == m.name }
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(name, style = nameStyle())
                            Text("до ${monthOf(m.until)}" + if (n > 0) " · ${works(n)}" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (edit) EditMasterDialog(p, onSave = { edit = false; scope.launch { c.repository.savePlace(it) } }, onDismiss = { edit = false })
        if (move) MoveDialog(p, points, where = MyMasters.where(p, points), onMove = { to -> move = false; scope.launch { c.repository.movePlace(p.id, to) } }, onDismiss = { move = false })
        if (split) SplitDialog(p, own, onSplit = { ids, name -> split = false; scope.launch { c.repository.splitPlace(p, ids, name) } }, onDismiss = { split = false })
    }
}

@Composable
private fun EditMasterDialog(p: Place, onSave: (Place) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    var phone by remember { mutableStateOf(p.phone) }
    var notes by remember { mutableStateOf(p.notes) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Мастер или СТО") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Имя или название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = it }, label = { Text("Телефон") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                OutlinedTextField(notes, { notes = it }, label = { Text("Заметка") }, modifier = Modifier.fillMaxWidth())
                Text("Новое имя появится и в старых записях.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(p.copy(name = name.trim(), phone = phone.trim(), notes = notes.trim())) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** «Переехал»: куда. Старые записи остаются на старом месте. */
@Composable
private fun MoveDialog(p: Place, points: List<MyPoint>, where: String, onMove: (MyPoint?) -> Unit, onDismiss: () -> Unit) {
    val here = rememberHere(points.filter { it.id != p.pointId }, p.name) { onMove(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (where.isBlank()) "Где он работает" else "Куда переехал") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                @Composable
                fun line(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, text: String, onClick: () -> Unit) =
                    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTile(icon, color, 36.dp)
                        Text(text, style = nameStyle(), modifier = Modifier.padding(start = 12.dp))
                    }
                line(Icons.Filled.MyLocation, MaterialTheme.colorScheme.primary, "Я сейчас у него", here)
                points.filter { it.id != p.pointId }.forEach { pt -> line(Icons.Filled.Place, MyPointColor, pt.name) { onMove(pt) } }
                if (where.isNotBlank()) line(Icons.Filled.Person, Color(0xFF64748B), "Пока не знаю, где он") { onMove(null) }
                Text(
                    "Другое место: откройте Карту, подержите палец на нужной точке и добавьте туда мастера." +
                        if (where.isBlank()) "" else " В старых записях останется «$where».",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Под одним названием записали разных людей: отметить работы второго и дать ему имя. */
@Composable
private fun SplitDialog(p: Place, own: List<CarRecord>, onSplit: (List<String>, String) -> Unit, onDismiss: () -> Unit) {
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Разделить «${p.name}»") },
        text = {
            Column(Modifier.imePadding()) {
                Text("Отметьте работы, которые делал другой мастер.", style = MaterialTheme.typography.bodyMedium)
                Column(Modifier.weight(1f, fill = false).heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    own.forEach { r ->
                        Row(Modifier.fillMaxWidth().clickable { picked = if (r.id in picked) picked - r.id else picked + r.id }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(r.id in picked, { picked = if (r.id in picked) picked - r.id else picked + r.id })
                            Column {
                                Text(r.title, style = nameStyle())
                                Text(Fmt.date(r.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Имя другого мастера") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(enabled = picked.isNotEmpty() && name.isNotBlank(), onClick = { onSplit(picked.toList(), name) }) { Text("Разделить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
