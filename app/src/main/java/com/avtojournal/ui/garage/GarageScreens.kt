package com.avtojournal.ui.garage

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.RemoveShoppingCart
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TireRepair
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.EntryKind
import com.avtojournal.data.GarageEntry
import com.avtojournal.data.GarageSnapshot
import com.avtojournal.data.Health
import com.avtojournal.data.MyMasters
import com.avtojournal.data.OutKind
import com.avtojournal.data.PartUnits
import com.avtojournal.data.PlaceKind
import com.avtojournal.data.StockItem
import com.avtojournal.data.StockLogic
import com.avtojournal.data.StockOut
import com.avtojournal.data.now
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.IconTile
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.PhotoThumb
import com.avtojournal.ui.PlaceField
import com.avtojournal.ui.SaveBar
import com.avtojournal.ui.SectionTitle
import com.avtojournal.ui.StatusChip
import com.avtojournal.ui.asInput
import com.avtojournal.ui.kit.FilterChip
import com.avtojournal.ui.kit.OutlinedButton
import com.avtojournal.ui.kit.OutlinedTextField
import com.avtojournal.ui.kit.TextButton
import com.avtojournal.ui.kit.rememberSavedBuzz
import com.avtojournal.ui.kit.softCard
import com.avtojournal.ui.map.MyPointColor
import com.avtojournal.ui.monthIn
import com.avtojournal.ui.nameLines
import com.avtojournal.ui.nameStyle
import com.avtojournal.ui.parseDouble
import com.avtojournal.ui.vehicle.EmptyHint
import kotlinx.coroutines.launch
import java.util.Calendar

private val Blue = Color(0xFF2563EB)
private val Violet = Color(0xFF7C3AED)
private val Teal = Color(0xFF0F766E)
private val Sky = Color(0xFF0284C7)
private val Slate = Color(0xFF64748B)

internal fun word(n: Int, one: String, few: String, many: String): String {
    val a = n % 100; val b = n % 10
    return "$n " + when { a in 11..14 -> many; b == 1 -> one; b in 2..4 -> few; else -> many }
}

fun details(n: Int) = word(n, "деталь", "детали", "деталей")
private fun qtyText(q: Double, unit: String) = "${Fmt.decimal(q)} $unit"
private fun monthStart(): Long = Calendar.getInstance().apply {
    set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis
private fun daysTo(t: Long) = Math.floorDiv(t - now(), DAY_MS)
private fun String.decimalInput() = filter { it.isDigit() || it == '.' || it == ',' }

@Composable
private fun garage(): GarageSnapshot? {
    val repo = LocalAppContainer.current.repository
    val g by remember { repo.observeGarage() }.collectAsStateWithLifecycle(null)
    return g
}

@Composable
private fun cars(): List<com.avtojournal.data.Vehicle> {
    val repo = LocalAppContainer.current.repository
    val v by remember { repo.observeVehicles() }.collectAsStateWithLifecycle(emptyList())
    return v
}

// ---------- общие детали вида ----------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Page(title: String, sub: String = "", onBack: () -> Unit, bottom: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            )
        },
        bottomBar = bottom,
    ) { p ->
        Column(
            Modifier.padding(p).consumeWindowInsets(p).imePadding().fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 28.dp), content = content,
        )
    }
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().softCard(), content = content)

@Composable
private fun Line() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun Item(
    icon: ImageVector, color: Color, title: String, sub: String = "", right: String = "", rightSub: String = "", chip: String? = null, onClick: (() -> Unit)? = null,
) {
    Row(
        (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, color, 40.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = nameStyle(), maxLines = nameLines(), overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (chip != null) StatusChip(chip, Health.SOON, Modifier.padding(top = 4.dp))
        }
        if (right.isNotBlank() || rightSub.isNotBlank()) Column(horizontalAlignment = Alignment.End) {
            if (right.isNotBlank()) Text(right, fontWeight = FontWeight.Bold)
            if (rightSub.isNotBlank()) Text(rightSub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun returnChip(i: StockItem): String? = i.returnUntil?.takeIf { daysTo(it) in 0..14 }?.let { "Вернуть до ${Fmt.date(it).take(5)}" }

// ======================= Мой гараж =======================

@Composable
fun GarageScreen(onBack: () -> Unit, onStock: () -> Unit, onBuy: () -> Unit, onCosts: () -> Unit, onPlaces: (String) -> Unit, onPoints: () -> Unit) {
    val c = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val g = garage() ?: return
    val currency by c.settings.currency.collectAsStateWithLifecycle()
    val places by remember { c.repository.observePlaces() }.collectAsStateWithLifecycle(emptyList())
    val points by remember { c.repository.observePoints() }.collectAsStateWithLifecycle(emptyList())
    val tires by remember { c.repository.observeAllTires() }.collectAsStateWithLifecycle(emptyList())
    val usage by androidx.compose.runtime.produceState(emptyMap<String, Int>(), places) { value = c.repository.placeUsage() }
    var note by remember { mutableStateOf<GarageEntry?>(null) }
    val month = g.spent(monthStart())
    Page("Мой гараж", if (month != 0.0) "${Fmt.moneyShort(month, currency)} ${monthIn(now())}" else "", onBack) {
        Group {
            val stored = tires.count { !it.installed }
            Item(
                Icons.Filled.Inventory2, Blue, "Склад",
                listOfNotNull(g.lying.size.takeIf { it > 0 }?.let(::details), if (stored > 0) "шины" else null).joinToString(" и ").ifBlank { "куплено, но ещё не на машине" },
                Fmt.moneyShort(g.worth, currency), chip = g.returnSoon(now())?.let(::returnChip), onClick = onStock,
            )
            Line()
            Item(Icons.Filled.ShoppingCart, Violet, "Купить", if (g.toBuy.isEmpty()) "список покупок" else "${g.toBuy.size} в списке", onClick = onBuy)
            Line()
            val costs = g.costs.filter { it.date >= monthStart() }.sumOf { it.amount }
            Item(Icons.Filled.AccountBalanceWallet, Sky, "Общие расходы", "аренда, инструмент", Fmt.moneyShort(costs, currency), if (costs > 0) monthIn(now()) else "", onClick = onCosts)
        }
        SectionTitle("Кто и где")
        Group {
            val masters = places.filter { it.kind == PlaceKind.SERVICE }
            Item(
                Icons.Filled.Person, MyPointColor, "Мастера",
                MyMasters.suggest("", places, usage).map { it.name }.distinct().joinToString(", ").ifBlank { "появятся из записей" },
                rightSub = if (masters.isEmpty()) "" else "${masters.size}", onClick = { onPlaces(PlaceKind.SERVICE) },
            )
            Line()
            val shops = places.count { it.kind == PlaceKind.SHOP }
            Item(Icons.Filled.Storefront, Teal, "Магазины", if (shops == 0) "появятся из записей" else word(shops, "магазин", "магазина", "магазинов"), onClick = { onPlaces(PlaceKind.SHOP) })
            Line()
            Item(Icons.Filled.Place, MyPointColor, "Мои точки", if (points.isEmpty()) "ставятся на карте" else "${points.size} на карте", onClick = onPoints)
        }
        SectionTitle("Заметки")
        if (g.notes.isNotEmpty()) Group {
            g.notes.forEachIndexed { i, n -> if (i > 0) Line(); Item(Icons.AutoMirrored.Filled.Notes, Slate, n.title, n.text) { note = n } }
        }
        TextButton(onClick = { note = GarageEntry(kind = EntryKind.NOTE, title = "") }) { Text("+ Добавить заметку") }
    }
    note?.let { n ->
        val exists = g.notes.any { it.id == n.id }
        var title by remember(n.id) { mutableStateOf(n.title) }
        var text by remember(n.id) { mutableStateOf(n.text) }
        FormDialog(
            if (exists) "Заметка" else "Новая заметка", ok = title.isNotBlank(), onDismiss = { note = null },
            onSave = { scope.launch { c.repository.saveEntry(n.copy(title = title, text = text.trim(), date = now())) }; note = null },
            onDelete = if (exists) ({ scope.launch { c.repository.deleteEntry(n.id) }; note = null }) else null,
        ) {
            Field("О чём *", title) { title = it }
            OutlinedTextField(text, { text = it }, label = { Text("Подробнее") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Field(label: String, value: String, number: Boolean = false, suffix: String = "", modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(if (number) it.decimalInput() else it) }, label = { Text(label) }, singleLine = true, modifier = modifier,
    suffix = if (suffix.isBlank()) null else ({ Text(suffix) }),
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
)

@Composable
private fun FormDialog(
    title: String, ok: Boolean, onDismiss: () -> Unit, onSave: () -> Unit, onDelete: (() -> Unit)? = null, save: String = "Готово",
    /** Что вписали; не пусто — мимо окна и «Назад» спрашивают, а не теряют. */
    typed: String = "", content: @Composable ColumnScope.() -> Unit,
) {
    var askLeave by remember { mutableStateOf(false) }
    AlertDialog(
    onDismissRequest = { if (typed.isNotEmpty()) askLeave = true else onDismiss() }, title = { Text(title) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            content()
            if (onDelete != null) TextButton(onClick = onDelete) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
        }
    },
    confirmButton = { TextButton(enabled = ok, onClick = onSave) { Text(save) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askLeave) com.avtojournal.ui.LeaveDialog(
        title = "Сохранить?", what = typed, canSave = ok,
        onSave = { askLeave = false; onSave() }, onStay = { askLeave = false }, onDiscard = { askLeave = false; onDismiss() },
    )
}

// ======================= Склад =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StockScreen(onBack: () -> Unit, onItem: (String) -> Unit, onAdd: () -> Unit, onVehicle: (String) -> Unit) {
    val c = LocalAppContainer.current
    val g = garage() ?: return
    val cars = cars()
    val currency by c.settings.currency.collectAsStateWithLifecycle()
    val tires by remember { c.repository.observeAllTires() }.collectAsStateWithLifecycle(emptyList())
    var tab by rememberSaveable { mutableStateOf("Лежит") }
    var query by rememberSaveable { mutableStateOf("") }
    val stored = tires.filter { !it.installed }
    fun car(id: String) = cars.firstOrNull { it.id == id }?.name.orEmpty()
    fun hit(i: StockItem) = query.isBlank() || listOf(i.name, i.brand, i.partNumber, i.location).any { it.contains(query.trim(), ignoreCase = true) }

    Page(
        "Склад", if (g.lying.isEmpty()) "" else "${details(g.lying.size)} · ${Fmt.moneyShort(g.worth, currency)}".trimEnd(' ', '·'), onBack,
        bottom = { SaveBar("+ Положить на склад", true, onAdd) },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Лежит", "Шины", "Ушло").forEach { t -> FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t) }) }
        }
        // поиск нужен, когда деталей уже много
        if (g.items.size > 7 && tab != "Шины") Field("Поиск: название, артикул", query) { query = it }
        when (tab) {
            "Лежит" -> {
                val list = g.lying.filter(::hit)
                if (list.isEmpty()) EmptyHint(if (query.isBlank()) "Купили деталь, а ставить пока рано или неизвестно на какую машину — положите её сюда." else "Ничего не нашлось.")
                else Group {
                    list.forEachIndexed { n, i ->
                        if (n > 0) Line()
                        val left = g.left(i)
                        val fits = i.vehicles().map(::car).filter { it.isNotBlank() }
                        Item(
                            if (i.unit == "л") Icons.Filled.Inventory2 else Icons.Filled.Build, if (i.unit == "л") Color(0xFFD97706) else Violet, i.name,
                            listOfNotNull(
                                i.brand.ifBlank { null }, if (left < i.quantity) "осталось из ${qtyText(i.quantity, i.unit)}" else null,
                                if (cars.size > 1 && fits.size in 1 until cars.size) fits.joinToString(", ") else null, i.location.ifBlank { null },
                            ).joinToString(" · "),
                            Fmt.moneyShort(g.leftCost(i), currency), qtyText(left, i.unit), returnChip(i),
                        ) { onItem(i.id) }
                    }
                }
            }
            "Шины" -> if (stored.isEmpty()) EmptyHint("Комплект, который сейчас не на машине, появится здесь сам — из «Паспорт → Шины».")
            else Group {
                stored.forEachIndexed { n, t ->
                    if (n > 0) Line()
                    val season = com.avtojournal.data.TireSeason.title(t.season)
                    Item(Icons.Filled.TireRepair, Slate, "$season ${t.brand}".trim(), listOf(car(t.vehicleId), t.size, t.storage).filter { it.isNotBlank() }.joinToString(" · ")) { onVehicle(t.vehicleId) }
                }
            }
            else -> {
                val byId = g.items.associateBy { it.id }
                val rows = (g.uses.mapNotNull { u -> byId[u.stockId]?.let { i -> Triple(i, u.recordDate, listOf(car(u.vehicleId), qtyText(u.qty, i.unit)).joinToString(" · ")) } } +
                    g.outs.mapNotNull { o -> byId[o.itemId]?.let { i -> Triple(i, o.date, listOf(if (o.kind == OutKind.CAR) o.note else OutKind.title(o.kind), qtyText(o.quantity, i.unit)).joinToString(" · ")) } })
                    .filter { hit(it.first) }.sortedByDescending { it.second }
                if (rows.isEmpty()) EmptyHint("Здесь будет видно, куда ушла каждая деталь: на какую машину, вернули или продали.")
                else Group { rows.forEachIndexed { n, (i, date, sub) -> if (n > 0) Line(); Item(Icons.Filled.Build, Slate, i.name, sub, rightSub = Fmt.date(date)) { onItem(i.id) } } }
            }
        }
    }
}

// ======================= Положить на склад / изменить =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StockEditScreen(itemId: String?, title0: String, vehicle0: String?, buyId: String?, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val c = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val buzz = rememberSavedBuzz()
    val cars = cars()
    val currency by c.settings.currency.collectAsStateWithLifecycle()
    val places by remember { c.repository.observePlaces() }.collectAsStateWithLifecycle(emptyList())
    val g = garage() ?: return
    val old = remember { g.items.firstOrNull { it.id == itemId } }
    val base = remember { old ?: StockItem(name = title0, vehicleIds = vehicle0.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(base.name) }
    var brand by rememberSaveable { mutableStateOf(base.brand) }
    var number by rememberSaveable { mutableStateOf(base.partNumber) }
    var price by rememberSaveable { mutableStateOf(if (old == null) "" else base.price.asInput()) }
    var qty by rememberSaveable { mutableStateOf(base.quantity.asInput()) }
    var unitPicked by rememberSaveable { mutableStateOf(if (old == null) "" else base.unit) }
    var shop by rememberSaveable { mutableStateOf(base.shop) }
    var place by rememberSaveable { mutableStateOf(base.location) }
    var fits by rememberSaveable { mutableStateOf(base.vehicleIds) }
    var date by rememberSaveable { mutableStateOf(base.boughtAt) }
    var back by rememberSaveable { mutableStateOf(base.returnUntil ?: 0L) }
    // имена файлов через запятую: так список переживает поворот экрана
    var pics by rememberSaveable { mutableStateOf(base.photoFiles().joinToString(",")) }
    val picList = pics.split(',').filter { it.isNotBlank() }
    var warranty by rememberSaveable { mutableStateOf(base.warrantyUntil ?: 0L) }
    var viewer by remember { mutableStateOf<Int?>(null) }
    var notes by rememberSaveable { mutableStateOf(base.notes) }
    var saving by remember { mutableStateOf(false) }
    val unit = unitPicked.ifBlank { PartUnits.of(name) }
    val chosen = fits.split(',').filter { it.isNotBlank() }.toSet()

    fun import(list: List<Uri>) { scope.launch { list.forEach { u -> c.photos.importFromUri(u)?.let { n -> pics = if (pics.isBlank()) n else "$pics,$n" } } } }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) import(listOfNotNull(cameraUri?.let(Uri::parse))) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { import(it) }
    val amount = parseDouble(qty) ?: 0.0
    // меньше уже ушедшего купить нельзя
    val taken = if (old == null) 0.0 else GarageSnapshot.round3(old.quantity - g.left(old))
    val okQty = amount > 0 && amount >= taken

    val canSave = name.isNotBlank() && okQty && !saving
    fun save() {
        saving = true
        scope.launch {
            c.repository.saveStock(
                base.copy(
                    name = name.trim(), brand = brand.trim(), partNumber = number.trim(), price = parseDouble(price) ?: 0.0, quantity = amount, unit = unit,
                    shop = shop.trim(), location = place.trim(), vehicleIds = fits, boughtAt = date, returnUntil = back.takeIf { it > 0 }, warrantyUntil = warranty.takeIf { it > 0 }, notes = notes.trim(),
                ).withPhotos(picList), boughtFrom = buyId,
            )
            // переход между экранами — только в главном потоке (CLAUDE.md)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { buzz(); onSaved(base.id) }
        }
    }
    // ---------- «Назад» с несохранённым (V41); новое поле — добавить сюда ----------
    val typed = listOf(name, brand, number, price, qty, unitPicked, shop, place, fits, date, back, pics, warranty, notes).toString()
    val start = rememberSaveable { typed }
    val dirty = typed != start && !saving
    var askLeave by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = dirty) { askLeave = true }
    if (askLeave) com.avtojournal.ui.LeaveDialog(
        title = if (old == null) "Положить на склад?" else "Сохранить изменения?",
        what = listOfNotNull(name.trim().ifBlank { "Название не вписано" }, parseDouble(price)?.let { Fmt.money(it, currency) }).joinToString(" · "), canSave = canSave,
        onSave = { askLeave = false; save() }, onStay = { askLeave = false },
        onDiscard = { askLeave = false; (picList - base.allFiles().toSet()).forEach(c.photos::delete); onBack() },
    )

    Page(
        if (old == null) "На склад" else "Изменить деталь", onBack = { if (dirty) askLeave = true else onBack() },
        bottom = {
            SaveBar(if (old == null) "Положить на склад" else "Сохранить", canSave, ::save)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Field("Что купили *", name) { name = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Фирма", brand, modifier = Modifier.weight(1f)) { brand = it }
                Field("Артикул", number, modifier = Modifier.weight(1f)) { number = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Цена за всё", price, number = true, suffix = currency, modifier = Modifier.weight(1.2f)) { price = it }
                Field("Сколько", qty, number = true, suffix = unit, modifier = Modifier.weight(1f)) { qty = it }
            }
            if (!okQty && amount > 0) Text("Уже взяли ${qtyText(taken, unit)} — меньше быть не может", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("шт.", "л", "компл.", "м").forEach { u -> FilterChip(selected = unit == u, onClick = { unitPicked = u }, label = { Text(u) }) }
            }
            PlaceField(label = "Магазин", value = shop, kind = PlaceKind.SHOP, places = places, usage = emptyMap(), onChange = { shop = it })
            if (cars.size > 1) {
                Text("Подходит к (можно решить потом)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cars.forEach { v ->
                        FilterChip(selected = v.id in chosen, onClick = { fits = (if (v.id in chosen) chosen - v.id else chosen + v.id).joinToString(",") }, label = { Text(v.name) })
                    }
                }
            }
            Field("Где лежит", place) { place = it }
            Text("Когда купили", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            DateTimeRow(date, { date = it }, showTime = false)
            Row(Modifier.fillMaxWidth().clickable { back = if (back > 0) 0L else date + 14 * DAY_MS }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(back > 0, { on -> back = if (on) date + 14 * DAY_MS else 0L })
                Text("Можно вернуть в магазин")
            }
            if (back > 0) {
                DateTimeRow(back, { back = it }, showTime = false)
                Text("Напомню за 3 дня.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (warranty > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Гарантия до", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(start = 8.dp)) { DateTimeRow(warranty, { warranty = it }, showTime = false) }
                    TextButton(onClick = { warranty = 0L }) { Text("Нет") }
                }
            }
            if (picList.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                picList.forEachIndexed { n, p -> PhotoThumb(c.photos.file(p), 100.dp, onClick = { viewer = n }, onRemove = { pics = (picList - p).joinToString(",") }) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { val u = c.photos.newCameraUri(); cameraUri = u.toString(); camera.launch(u) }) { Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp)); Text("  Фото") }
                OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp)); Text("  Галерея") }
            }
            OutlinedTextField(notes, { notes = it }, label = { Text("Заметка") }, modifier = Modifier.fillMaxWidth())
        }
    }
    viewer?.let { n -> com.avtojournal.ui.PhotoViewerDialog(picList.map { c.photos.file(it) }, n) { viewer = null } }
}

// ======================= Деталь =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StockItemScreen(
    itemId: String, installNow: Boolean, onBack: () -> Unit, onEdit: () -> Unit,
    onInstall: (vehicleId: String, qty: Double) -> Unit, onRecord: (vehicleId: String, recordId: String) -> Unit,
) {
    val c = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val g = garage() ?: return
    val cars = cars()
    val currency by c.settings.currency.collectAsStateWithLifecycle()
    var install by rememberSaveable { mutableStateOf(installNow) }
    var out by rememberSaveable { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<StockOut?>(null) }
    var photo by remember { mutableStateOf<Int?>(null) }
    val i = g.items.firstOrNull { it.id == itemId }
    if (i == null) { LaunchedEffect(Unit) { onBack() }; return }
    val left = g.left(i)
    fun car(id: String) = cars.firstOrNull { it.id == id }?.name.orEmpty()

    Page("Деталь", onBack = onBack) {
        Text(i.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            listOf(i.brand, i.partNumber).filter { it.isNotBlank() }.joinToString(" · "),
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp),
        )
        i.returnUntil?.takeIf { left > 0 && daysTo(it) >= 0 }?.let {
            StatusChip("Вернуть можно до ${Fmt.date(it)}", if (daysTo(it) <= 14) Health.SOON else Health.OK, Modifier.padding(bottom = 10.dp))
        }
        val pics = i.photoFiles()
        if (pics.isNotEmpty()) FlowRow(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            pics.forEachIndexed { n, f -> PhotoThumb(c.photos.file(f), 100.dp, onClick = { photo = n }) }
        }
        val bills = i.receiptFiles()
        if (bills.isNotEmpty()) {
            SectionTitle("Чек")
            Text("Копия — пригодится для возврата или гарантии.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(Modifier.padding(top = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                bills.forEachIndexed { n, f -> PhotoThumb(c.photos.file(f), 72.dp, onClick = { photo = pics.size + n }) }
            }
        }
        Group {
            val rows = listOf(
                "Лежит" to if (left > 0) qtyText(left, i.unit) + (if (left < i.quantity) " из ${qtyText(i.quantity, i.unit)}" else "") else "ничего не осталось",
                "Цена" to Fmt.money(i.price, currency).takeIf { i.price > 0 }.orEmpty(),
                "Куплено" to listOf(Fmt.date(i.boughtAt), i.shop).filter { it.isNotBlank() }.joinToString(", "),
                "Где лежит" to i.location.ifBlank { if (left > 0) "указать" else "" },
                "Подходит к" to i.vehicles().map(::car).filter { it.isNotBlank() }.joinToString(", "),
                "Гарантия" to i.warrantyUntil?.let { "до ${Fmt.date(it)}" }.orEmpty(),
                "Заметка" to i.notes,
            ).filter { it.second.isNotBlank() }
            rows.forEachIndexed { n, (k, v) ->
                if (n > 0) Line()
                val ask = k == "Где лежит" && i.location.isBlank()
                Row((if (ask) Modifier.clickable(onClick = onEdit) else Modifier).fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Text(k, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.8f))
                    Text(v, style = nameStyle(), color = if (ask) MaterialTheme.colorScheme.primary else Color.Unspecified, modifier = Modifier.weight(1.4f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
        if (left > 0) {
            SectionTitle("Что с ней сделать")
            Group {
                Item(Icons.Filled.DirectionsCar, Blue, "Поставил на машину", "деталь уйдёт в запись машины") { install = true }
                Line(); Item(Icons.AutoMirrored.Filled.Undo, Color(0xFF15803D), "Вернул в магазин", "деньги вернулись") { out = OutKind.RETURNED }
                Line(); Item(Icons.Filled.Sell, Sky, "Продал", "впишете, за сколько") { out = OutKind.SOLD }
                Line(); Item(Icons.Filled.RemoveShoppingCart, Slate, "Возврата нет", "уйдёт со склада, расход останется за гаражом") { out = OutKind.LOST }
            }
        }
        val uses = g.usesOf(i.id).sortedByDescending { it.recordDate }
        val outs = g.outsOf(i.id).sortedByDescending { it.date }
        if (uses.isNotEmpty() || outs.isNotEmpty()) {
            SectionTitle("Куда ушло")
            Group {
                uses.forEachIndexed { n, u ->
                    if (n > 0) Line()
                    Item(Icons.Filled.DirectionsCar, Blue, car(u.vehicleId), listOf(Fmt.date(u.recordDate), u.recordTitle).joinToString(" · "), rightSub = qtyText(u.qty, i.unit)) { onRecord(u.vehicleId, u.recordId) }
                }
                outs.forEachIndexed { n, o ->
                    if (n > 0 || uses.isNotEmpty()) Line()
                    Item(
                        if (o.kind == OutKind.CAR) Icons.Filled.DirectionsCar else Icons.Filled.Sell, Slate,
                        if (o.kind == OutKind.CAR) o.note else OutKind.title(o.kind).replaceFirstChar { it.uppercase() },
                        Fmt.date(o.date), Fmt.moneyShort(o.amount, currency), qtyText(o.quantity, i.unit),
                    ) { undo = o }
                }
            }
        }
        Row(Modifier.padding(top = 10.dp)) {
            TextButton(onClick = onEdit) { Text("Изменить") }
            TextButton(onClick = { askDelete = true }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
        }
    }

    if (install) InstallDialog(i, left, cars.filter { i.fits(it.id) }.ifEmpty { cars }.map { it.id to it.name }, onDismiss = { install = false }) { vid, q -> install = false; onInstall(vid, q) }
    out?.let { kind ->
        var q by remember(kind) { mutableStateOf(left.asInput()) }
        var money by remember(kind) { mutableStateOf(if (kind == OutKind.RETURNED) g.leftCost(i).asInput() else "") }
        val n = parseDouble(q) ?: 0.0
        FormDialog(
            when (kind) { OutKind.RETURNED -> "Вернул в магазин"; OutKind.SOLD -> "Продал"; else -> "Возврата нет" },
            ok = n > 0 && n <= left && (kind != OutKind.SOLD || parseDouble(money) != null), onDismiss = { out = null },
            onSave = {
                scope.launch { c.repository.saveStockOut(StockOut(itemId = i.id, kind = kind, quantity = n, amount = if (kind == OutKind.LOST) 0.0 else parseDouble(money) ?: 0.0)) }
                out = null
            },
        ) {
            Field("Сколько", q, number = true, suffix = i.unit) { q = it }
            if (n > left) Text("Лежит только ${qtyText(left, i.unit)}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (kind != OutKind.LOST) Field(if (kind == OutKind.RETURNED) "Сколько денег вернули" else "За сколько продали *", money, number = true, suffix = currency) { money = it }
            Text(
                if (kind == OutKind.LOST) "Расход останется за гаражом и не попадёт ни в одну машину." else "Траты гаража станут меньше на эту сумму.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    undo?.let { o ->
        ConfirmDialog(
            title = "Отменить?", text = "${qtyText(o.quantity, i.unit)} снова будет лежать на складе.", confirmText = "Вернуть на склад",
            onConfirm = { undo = null; scope.launch { c.repository.deleteStockOut(o.id) } }, onDismiss = { undo = null },
        )
    }
    if (askDelete) ConfirmDialog(
        title = "Удалить деталь?",
        text = "«${i.name}» исчезнет со склада и из трат гаража." + if (g.usesOf(i.id).isNotEmpty()) " В записях машин запчасть останется." else " Если она просто не подошла — выберите «Возврата нет».",
        onConfirm = { askDelete = false; scope.launch { c.repository.deleteStock(i.id) } }, onDismiss = { askDelete = false },
    )
    photo?.let { n -> com.avtojournal.ui.PhotoViewerDialog((i.photoFiles() + i.receiptFiles()).map { c.photos.file(it) }, n) { photo = null } }
}

/** На какую машину и сколько; дальше — обычная запись «Ремонт» с этой деталью, мастером и пробегом. */
@Composable
private fun InstallDialog(i: StockItem, left: Double, cars: List<Pair<String, String>>, onDismiss: () -> Unit, onOk: (String, Double) -> Unit) {
    var car by remember { mutableStateOf(cars.singleOrNull()?.first) }
    var q by remember { mutableStateOf(left.asInput()) }
    val n = parseDouble(q) ?: 0.0
    FormDialog("На какую машину?", ok = car != null && n > 0 && n <= left, onDismiss = onDismiss, save = "Дальше", onSave = { car?.let { onOk(it, n) } }) {
        if (cars.isEmpty()) Text("Сначала добавьте машину.")
        cars.forEach { (id, name) ->
            Row(Modifier.fillMaxWidth().clickable { car = id }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(car == id, { car = id })
                Text(name, style = nameStyle())
            }
        }
        Field("Сколько поставили", q, number = true, suffix = i.unit) { q = it }
        if (n > left) Text("Лежит только ${qtyText(left, i.unit)}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Text("Дальше — запись машины: мастер, пробег, стоимость работы.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ======================= «Есть на складе» в записи =======================

@Composable
fun StockForRecord(matching: List<StockItem>, all: List<StockItem>, left: (StockItem) -> Double, onTake: (StockItem, Double) -> Unit) {
    if (all.isEmpty()) return
    var take by remember { mutableStateOf<StockItem?>(null) }
    var pick by remember { mutableStateOf(false) }
    if (matching.isNotEmpty()) {
        SectionTitle("Есть на складе")
        Group {
            matching.take(4).forEachIndexed { n, i -> if (n > 0) Line(); TakeRow(i, left(i)) { take = i } }
        }
    }
    val rest = all.size - matching.take(4).size
    if (rest > 0) TextButton(onClick = { pick = true }) { Text(if (matching.isEmpty()) "Взять со склада (${all.size})" else "Ещё на складе ($rest)") }
    if (pick) AlertDialog(
        onDismissRequest = { pick = false }, title = { Text("Взять со склада") },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { all.forEach { i -> TakeRow(i, left(i)) { pick = false; take = i } } } },
        confirmButton = {}, dismissButton = { TextButton(onClick = { pick = false }) { Text("Закрыть") } },
    )
    take?.let { i ->
        val have = left(i)
        var q by remember(i.id) { mutableStateOf(StockLogic.suggestQty(i, have).asInput()) }
        val n = parseDouble(q) ?: 0.0
        FormDialog("Сколько взяли?", ok = n > 0 && n <= have, onDismiss = { take = null }, save = "Взять в запись", onSave = { onTake(i, n); take = null }) {
            Text(i.name, style = nameStyle())
            Field("Лежит ${qtyText(have, i.unit)}", q, number = true, suffix = i.unit) { q = it }
            if (n > have) Text("Столько на складе нет", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TakeRow(i: StockItem, left: Double, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).semantics { contentDescription = "Взять со склада: ${i.name}" }.padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(i.name, style = nameStyle(), maxLines = nameLines())
            Text(listOf(i.brand, "лежит ${qtyText(left, i.unit)}").filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("Взять", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
    }
}

// ======================= Купить =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToBuyScreen(onBack: () -> Unit, onBought: (GarageEntry, install: Boolean) -> Unit) {
    val c = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val g = garage() ?: return
    val cars = cars()
    var edit by remember { mutableStateOf<GarageEntry?>(null) }
    var bought by remember { mutableStateOf<GarageEntry?>(null) }
    var cost by remember { mutableStateOf<GarageEntry?>(null) }
    Page("Купить", if (g.toBuy.isEmpty()) "" else "${g.toBuy.size} в списке", onBack) {
        if (g.toBuy.isEmpty()) EmptyHint("Запишите, что нужно купить: щётки, антифриз, перчатки. Купили — одним нажатием уйдёт на склад.")
        else Group {
            g.toBuy.forEachIndexed { n, e ->
                if (n > 0) Line()
                Row(Modifier.fillMaxWidth().clickable { edit = e }.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.title, style = nameStyle(), maxLines = nameLines())
                        Text(cars.firstOrNull { it.id == e.vehicleId }?.name ?: "в гараж", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { bought = e }, modifier = Modifier.semantics { contentDescription = "Купил: ${e.title}" }) { Text("Купил") }
                }
            }
        }
        com.avtojournal.ui.vehicle.AddRowButton("Добавить в список", { edit = GarageEntry(kind = EntryKind.BUY, title = "") }, Modifier.padding(top = 14.dp))
    }
    edit?.let { e ->
        val exists = g.toBuy.any { it.id == e.id }
        var title by remember(e.id) { mutableStateOf(e.title) }
        var car by remember(e.id) { mutableStateOf(e.vehicleId) }
        FormDialog(
            if (exists) "Изменить" else "Что купить", ok = title.isNotBlank(), onDismiss = { edit = null },
            onSave = { scope.launch { c.repository.saveEntry(e.copy(title = title, vehicleId = car)) }; edit = null },
            onDelete = if (exists) ({ scope.launch { c.repository.deleteEntry(e.id) }; edit = null }) else null,
        ) {
            Field("Что купить *", title) { title = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = car.isBlank(), onClick = { car = "" }, label = { Text("В гараж") })
                cars.forEach { v -> FilterChip(selected = car == v.id, onClick = { car = v.id }, label = { Text(v.name) }) }
            }
        }
    }
    bought?.let { e ->
        AlertDialog(
            onDismissRequest = { bought = null }, title = { Text("Купили «${e.title}»") },
            text = {
                Column {
                    Item(Icons.Filled.Inventory2, Blue, "На склад", "поставлю потом") { bought = null; onBought(e, false) }
                    Item(Icons.Filled.DirectionsCar, MyPointColor, "Сразу на машину", "цена, потом запись машины") { bought = null; onBought(e, true) }
                    Item(Icons.Filled.AccountBalanceWallet, Sky, "Общий расход", "не деталь: перчатки, инструмент") { bought = null; cost = e }
                }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { bought = null }) { Text("Отмена") } },
        )
    }
    cost?.let { e -> CostDialog(GarageEntry(kind = EntryKind.COST, title = e.title), exists = false, onDismiss = { cost = null }, onSave = { scope.launch { c.repository.saveEntry(it, boughtFrom = e.id) }; cost = null }) }
}

// ======================= Общие расходы =======================

@Composable
private fun CostDialog(e: GarageEntry, exists: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit = {}, onSave: (GarageEntry) -> Unit) {
    val currency by LocalAppContainer.current.settings.currency.collectAsStateWithLifecycle()
    var title by remember { mutableStateOf(e.title) }
    var amount by remember { mutableStateOf(e.amount.takeIf { it > 0 }?.asInput().orEmpty()) }
    var date by remember { mutableStateOf(e.date) }
    var text by remember { mutableStateOf(e.text) }
    FormDialog(
        if (exists) "Расход" else "Новый расход", ok = title.isNotBlank() && (parseDouble(amount) ?: 0.0) > 0, onDismiss = onDismiss,
        onSave = { onSave(e.copy(title = title, amount = parseDouble(amount) ?: 0.0, date = date, text = text.trim())) }, onDelete = if (exists) onDelete else null,
        typed = if (title == e.title && (parseDouble(amount) ?: 0.0) == e.amount && text == e.text) "" else listOf(title, amount.ifBlank { "" }.let { if (it.isBlank()) "" else "$it $currency" }).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Расход" },
    ) {
        Field("На что *", title) { title = it }
        Field("Сумма *", amount, number = true, suffix = currency) { amount = it }
        DateTimeRow(date, { date = it }, showTime = false)
        Field("Заметка", text) { text = it }
    }
}

/** «＋» у машины → Покупка → Общий расход. */
@Composable
fun NewCostDialog(onClose: () -> Unit) {
    val c = LocalAppContainer.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    CostDialog(GarageEntry(kind = EntryKind.COST, title = ""), exists = false, onDismiss = onClose, onSave = {
        // окно сразу закроется вместе со своей корутиной — сохраняем в общей
        (ctx.applicationContext as com.avtojournal.AvtoApp).appScope.launch { c.repository.saveEntry(it) }
        android.widget.Toast.makeText(ctx, "Записано в общие расходы гаража", android.widget.Toast.LENGTH_SHORT).show()
        onClose()
    })
}

@Composable
fun GarageCostsScreen(onBack: () -> Unit) {
    val c = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val g = garage() ?: return
    val currency by c.settings.currency.collectAsStateWithLifecycle()
    var edit by remember { mutableStateOf<GarageEntry?>(null) }
    Page("Общие расходы", "не относятся к одной машине", onBack, bottom = { SaveBar("+ Расход", true) { edit = GarageEntry(kind = EntryKind.COST, title = "") } }) {
        if (g.costs.isEmpty()) EmptyHint("Аренда гаража, инструмент, химия — всё, что не для одной машины. В цену километра не попадёт.")
        g.costs.groupBy { Fmt.month(it.date) }.forEach { (month, list) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(month, Modifier.weight(1f))
                Text(Fmt.moneyShort(list.sumOf { it.amount }, currency), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
            Group {
                list.forEachIndexed { n, e ->
                    if (n > 0) Line()
                    Item(Icons.Filled.AccountBalanceWallet, Sky, e.title, listOf(Fmt.date(e.date), e.text).filter { it.isNotBlank() }.joinToString(" · "), Fmt.moneyShort(e.amount, currency)) { edit = e }
                }
            }
        }
    }
    edit?.let { e ->
        CostDialog(
            e, exists = g.costs.any { it.id == e.id }, onDismiss = { edit = null },
            onDelete = { scope.launch { c.repository.deleteEntry(e.id) }; edit = null },
            onSave = { scope.launch { c.repository.saveEntry(it) }; edit = null },
        )
    }
}

// ======================= Мои точки списком =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyPointsScreen(onBack: () -> Unit, onOpenPlace: (String) -> Unit) {
    val c = LocalAppContainer.current
    val cars = cars()
    val points by remember { c.repository.observePoints() }.collectAsStateWithLifecycle(emptyList())
    val places by remember { c.repository.observePlaces() }.collectAsStateWithLifecycle(emptyList())
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Page("Мои точки", if (points.isEmpty()) "" else "видны только вам", onBack) {
        if (points.isEmpty()) EmptyHint("Откройте у машины «Карту» и подержите палец там, где ваш мастер, гараж или мойка.")
        else Group {
            points.forEachIndexed { n, p ->
                if (n > 0) Line()
                Item(Icons.Filled.Place, MyPointColor, p.name, places.filter { it.pointId == p.id }.joinToString(", ") { it.name }.ifBlank { p.notes }) { open = p.id }
            }
        }
    }
    points.firstOrNull { it.id == open }?.let { p ->
        ModalBottomSheet(onDismissRequest = { open = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            com.avtojournal.ui.map.PointCard(p, null, cars, onOpenPlace = { open = null; onOpenPlace(it) }, onClosed = { open = null })
        }
    }
}
