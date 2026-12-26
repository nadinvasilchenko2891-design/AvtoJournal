package com.avtojournal.ui.settings

import com.avtojournal.ui.kit.softCard
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.avtojournal.data.AppSettings
import com.avtojournal.data.CarRepository
import com.avtojournal.data.CodeNote
import com.avtojournal.data.CodeStatus
import com.avtojournal.data.CodeWithRecord
import com.avtojournal.data.Currency
import com.avtojournal.data.ErrorCodes
import com.avtojournal.data.Place
import com.avtojournal.data.PlaceKind
import com.avtojournal.data.Places
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.Badge2
import com.avtojournal.ui.CallButton
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.appViewModel
import com.avtojournal.ui.asInput
import com.avtojournal.ui.vehicle.AddRowButton
import com.avtojournal.ui.vehicle.EmptyHint
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DirectoriesViewModel(private val repo: CarRepository) : ViewModel() {
    val places = repo.observePlaces().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notes = repo.observeCodeNotes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val codes = repo.observeAllCodes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val vehicles = repo.observeVehicles().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    var usage by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    init {
        viewModelScope.launch {
            repo.collectPlacesFromHistory()
            usage = repo.placeUsage()
        }
    }

    private fun refresh() = viewModelScope.launch { usage = repo.placeUsage() }

    fun savePlace(p: Place) = viewModelScope.launch { repo.savePlace(p); usage = repo.placeUsage() }
    fun deletePlace(p: Place) = viewModelScope.launch { repo.deletePlace(p.id); refresh() }
    fun merge(keep: Place, others: List<Place>) = viewModelScope.launch { repo.mergePlaces(keep, others); usage = repo.placeUsage() }

    fun saveNote(n: CodeNote) = viewModelScope.launch { repo.saveCodeNote(n) }
    fun deleteNote(n: CodeNote) = viewModelScope.launch { repo.deleteCodeNote(n.id) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectoriesScreen(onBack: () -> Unit) {
    val vm = appViewModel { DirectoriesViewModel(it.repository) }
    var tab by rememberSaveable { mutableStateOf(0) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Справочники") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            androidx.compose.material3.ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                listOf("Коды ошибок", "Валюты", "Оплата и поиск").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, maxLines = 1) })
                }
            }
            when (tab) {
                0 -> CodesPage(vm)
                1 -> CurrenciesPage(LocalAppContainer.current.settings)
                else -> PayAndSearchPage(LocalAppContainer.current.settings)
            }
        }
    }
}

// ======================= Места =======================

/** «Мастера» и «Магазины» в гараже (V34; раньше — «Справочники → Места»). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GaragePlacesScreen(kind: String, onBack: () -> Unit, onOpenPlace: (String) -> Unit) {
    val vm = appViewModel { DirectoriesViewModel(it.repository) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Мастера, магазины, АЗС") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            )
        },
    ) { padding -> Column(Modifier.padding(padding).fillMaxSize()) { PlacesPage(vm, kind, onOpenPlace) } }
}

@Composable
private fun PlacesPage(vm: DirectoriesViewModel, kind0: String, onOpenPlace: (String) -> Unit) {
    val places by vm.places.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf<String?>(kind0) }
    var query by rememberSaveable { mutableStateOf("") }
    var edit by remember { mutableStateOf<Place?>(null) }
    var mergeGroup by remember { mutableStateOf<List<Place>?>(null) }
    val q = query.trim().lowercase()
    val list = places.filter { (kind == null || it.kind == kind) && (q.isEmpty() || it.name.lowercase().contains(q)) }
    val dups = remember(places) { Places.duplicates(places) }

    LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), modifier = Modifier.fillMaxSize()) {
        item { AddRowButton("Добавить место", { edit = Place(name = "", kind = kind ?: PlaceKind.SERVICE) }, Modifier.padding(16.dp)) }
        item {
            OutlinedTextField(
                query, { query = it }, placeholder = { Text("Поиск") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        item {
            LazyRow(contentPadding = PaddingValues(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { FilterChip(selected = kind == null, onClick = { kind = null }, label = { Text("Все") }) }
                items(PlaceKind.all) { k ->
                    FilterChip(selected = kind == k, onClick = { kind = if (kind == k) null else k }, label = { Text(PlaceKind.plural(k)) })
                }
            }
        }
        items(dups, key = { g -> "dup_" + g.joinToString { it.id } }) { g ->
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.tertiaryContainer).padding(12.dp)
            ) {
                Text("Похоже на одно место:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text(g.joinToString(" · ") { it.name }, color = MaterialTheme.colorScheme.onTertiaryContainer)
                TextButton(onClick = { mergeGroup = g }) { Text("Объединить ${g.size}") }
            }
        }
        if (places.isEmpty()) {
            item { EmptyHint("Здесь будут СТО, мастера, магазины и АЗС. Они добавляются сами из записей, а при заполнении записи выбираются из списка.") }
        }
        items(list, key = { it.id }) { p ->
            val n = Places.uses(vm.usage, p)
            Row(
                Modifier.fillMaxWidth().clickable { edit = p }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        listOfNotNull(PlaceKind.title(p.kind), p.phone.ifBlank { null }, p.address.ifBlank { null }, "записей: $n").joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                CallButton(p.phone)
                // что делал, где работает, переезды
                if (p.kind == PlaceKind.SERVICE) TextButton(onClick = { onOpenPlace(p.id) }) { Text("История") }
            }
        }
    }

    edit?.let { p ->
        PlaceDialog(
            initial = p, others = places.filter { it.id != p.id && it.kind == p.kind }, exists = places.any { it.id == p.id },
            onSave = { vm.savePlace(it); edit = null },
            onDelete = { vm.deletePlace(p); edit = null },
            onMergeInto = { target -> vm.merge(target, listOf(p)); edit = null },
            onDismiss = { edit = null },
        )
    }
    mergeGroup?.let { g -> MergeDialog(g, vm.usage, onMerge = { keep -> vm.merge(keep, g); mergeGroup = null }, onDismiss = { mergeGroup = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceDialog(
    initial: Place,
    others: List<Place>,
    exists: Boolean,
    onSave: (Place) -> Unit,
    onDelete: () -> Unit,
    onMergeInto: (Place) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var kind by remember { mutableStateOf(initial.kind) }
    var phone by remember { mutableStateOf(initial.phone) }
    var address by remember { mutableStateOf(initial.address) }
    var notes by remember { mutableStateOf(initial.notes) }
    var askDelete by remember { mutableStateOf(false) }
    var mergeTarget by remember { mutableStateOf<Place?>(null) }
    var showMerge by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exists) "Место" else "Новое место") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it }, label = { Text("Название") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                if (exists && name.trim() != initial.name) {
                    Text("Название поменяется и во всех старых записях.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlaceKind.all.forEach { k -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(PlaceKind.title(k)) }) }
                }
                OutlinedTextField(phone, { phone = it }, label = { Text("Телефон") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                OutlinedTextField(address, { address = it }, label = { Text("Адрес") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Заметка") })
                if (exists && others.isNotEmpty()) {
                    TextButton(onClick = { showMerge = !showMerge }) { Text("Объединить с другим местом…") }
                    if (showMerge) {
                        others.forEach { o ->
                            Text(
                                o.name, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.fillMaxWidth().clickable { mergeTarget = o }.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
                if (exists) TextButton(onClick = { askDelete = true }) { Text("Удалить из справочника", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(initial.copy(name = name.trim(), kind = kind, phone = phone.trim(), address = address.trim(), notes = notes.trim()))
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askDelete) {
        ConfirmDialog(
            title = "Удалить место?",
            text = "«${initial.name}» исчезнет из справочника. В старых записях название останется.",
            onConfirm = onDelete, onDismiss = { askDelete = false },
        )
    }
    mergeTarget?.let { t ->
        ConfirmDialog(
            title = "Объединить?",
            text = "Все записи «${initial.name}» будут переписаны на «${t.name}», а «${initial.name}» удалится из справочника.",
            confirmText = "Объединить",
            onConfirm = { onMergeInto(t) }, onDismiss = { mergeTarget = null },
        )
    }
}

@Composable
private fun MergeDialog(group: List<Place>, usage: Map<String, Int>, onMerge: (Place) -> Unit, onDismiss: () -> Unit) {
    var keep by remember { mutableStateOf(group.maxBy { Places.uses(usage, it) }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Объединить места") },
        text = {
            Column {
                Text("Какое название оставить? Старые записи будут переписаны на него.", style = MaterialTheme.typography.bodySmall)
                group.forEach { p ->
                    Row(Modifier.fillMaxWidth().clickable { keep = p }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = keep.id == p.id, onClick = { keep = p })
                        Text("${p.name}  (записей: ${Places.uses(usage, p)})")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onMerge(keep) }) { Text("Объединить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

// ======================= Коды ошибок =======================

private data class CodeEntry(val code: String, val notes: List<CodeNote>, val history: List<CodeWithRecord>)

@Composable
private fun CodesPage(vm: DirectoriesViewModel) {
    val notes by vm.notes.collectAsStateWithLifecycle()
    val codes by vm.codes.collectAsStateWithLifecycle()
    val vehicles by vm.vehicles.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    val entries = remember(notes, codes) {
        (notes.map { it.code } + codes.map { it.code.code }).distinct().sorted().map { c ->
            CodeEntry(c, notes.filter { it.code == c }, codes.filter { it.code.code == c })
        }
    }
    val q = ErrorCodes.normalize(query)
    val filtered = entries.filter { e ->
        q.isEmpty() || e.code.contains(q) || e.notes.any { it.description.uppercase().contains(query.trim().uppercase()) }
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), modifier = Modifier.fillMaxSize()) {
        item {
            OutlinedTextField(
                query, { query = it }, placeholder = { Text("Поиск по коду или описанию") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
        }
        if (entries.isEmpty()) {
            item {
                EmptyHint(
                    "Коды появятся из записей «Диагностика». Стандартные коды OBD-II (P0…, P2…) имеют общее описание для всех машин, " +
                        "коды производителя (P1…, VAG 5 цифр) — у каждой машины свои. К каждому коду можно написать заметку для конкретной машины."
                )
            }
        }
        items(filtered, key = { it.code }) { e ->
            val general = e.notes.firstOrNull { it.vehicleId.isEmpty() }?.description
                ?: e.notes.firstOrNull { it.description.isNotBlank() }?.description.orEmpty()
            Column(Modifier.fillMaxWidth().clickable { open = e.code }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(e.code, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Badge2(ErrorCodes.kindTitle(e.code), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary)
                    if (e.history.isNotEmpty()) Text("встречался: ${e.history.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (general.isNotBlank()) Text(general, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    open?.let { c ->
        val e = entries.firstOrNull { it.code == c }
        if (e == null) open = null else CodeEntryDialog(e, vehicles, vm, onDismiss = { open = null })
    }
}

@Composable
private fun CodeEntryDialog(e: CodeEntry, vehicles: List<Vehicle>, vm: DirectoriesViewModel, onDismiss: () -> Unit) {
    val generic = ErrorCodes.isGeneric(e.code)
    var askDelete by remember { mutableStateOf<CodeNote?>(null) }
    // редактируемые тексты: общий + по машинам
    val generalNote = e.notes.firstOrNull { it.vehicleId.isEmpty() }
    var general by remember { mutableStateOf(generalNote?.description.orEmpty()) }
    val perCar = remember { e.notes.filter { it.vehicleId.isNotEmpty() }.associateBy { it.vehicleId }.toMutableMap() }
    var edits by remember { mutableStateOf(perCar.mapValues { it.value.description to it.value.notes }) }
    val carIds = (perCar.keys + e.history.map { it.vehicleId }).distinct()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(e.code + if (generic) " · общий код" else " · код производителя") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (generic) {
                    OutlinedTextField(general, { general = it }, label = { Text("Описание (общее для всех машин)") })
                }
                carIds.forEach { vid ->
                    val name = vehicles.firstOrNull { it.id == vid }?.name ?: "Машина"
                    val (d, n) = edits[vid] ?: ("" to "")
                    Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    if (!generic) OutlinedTextField(d, { edits = edits + (vid to (it to n)) }, label = { Text("Описание для «$name»") })
                    OutlinedTextField(n, { edits = edits + (vid to (d to it)) }, label = { Text("Заметка для «$name»") })
                    e.history.filter { it.vehicleId == vid }.forEach { h ->
                        Text(
                            "${Fmt.date(h.recordDate)}" + (h.recordOdometer?.let { " · ${Fmt.number(it)} км" } ?: "") + " · ${CodeStatus.title(h.code.status)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (e.notes.isNotEmpty()) {
                    TextButton(onClick = { askDelete = e.notes.first() }) { Text("Удалить описания кода", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (generic) {
                    if (generalNote != null || general.isNotBlank()) {
                        vm.saveNote((generalNote ?: CodeNote(code = e.code, vehicleId = "")).copy(description = general.trim()))
                    }
                }
                edits.forEach { (vid, pair) ->
                    val old = perCar[vid]
                    if (old != null || pair.first.isNotBlank() || pair.second.isNotBlank()) {
                        vm.saveNote((old ?: CodeNote(code = e.code, vehicleId = vid)).copy(description = pair.first.trim(), notes = pair.second.trim()))
                    }
                }
                onDismiss()
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
    if (askDelete != null) {
        ConfirmDialog(
            title = "Удалить описания?",
            text = "Описания и заметки кода ${e.code} будут удалены. Записи диагностики останутся.",
            onConfirm = { e.notes.forEach { vm.deleteNote(it) }; onDismiss() },
            onDismiss = { askDelete = null },
        )
    }
}

// ======================= Валюты =======================

@Composable
private fun CurrenciesPage(settings: AppSettings) {
    val main by settings.currency.collectAsStateWithLifecycle()
    val list by settings.foreignCurrencies.collectAsStateWithLifecycle()
    var askDelete by remember { mutableStateOf<Currency?>(null) }
    var code by remember { mutableStateOf("") }
    var symbol by remember { mutableStateOf("") }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                "Основная валюта: $main (меняется в Настройках → Общие). Записи можно вносить в другой валюте — " +
                    "в статистике всё пересчитывается по курсу, указанному в записи. Курс запоминается.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(list, key = { it.code }) { c ->
            Row(
                Modifier.fillMaxWidth().softCard().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${c.symbol}  ·  ${c.code}", fontWeight = FontWeight.SemiBold)
                    Text(
                        settings.lastRate(c.code)?.let { "последний курс: 1 ${c.symbol} = ${it.asInput()} $main" } ?: "курс ещё не вводился",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { askDelete = c }) { Text("Убрать", color = MaterialTheme.colorScheme.error) }
            }
        }
        item {
            Text("Добавить валюту", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(code, { code = it.uppercase().filter(Char::isLetter).take(4) }, label = { Text("Код (GBP)") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(symbol, { symbol = it.take(5) }, label = { Text("Знак (£)") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Button(
                enabled = code.length >= 2 && list.none { it.code == code },
                onClick = { settings.setForeignCurrencies(list + Currency(code, symbol.ifBlank { code })); code = ""; symbol = "" },
                modifier = Modifier.padding(top = 8.dp),
            ) { Text("Добавить") }
        }
    }
    askDelete?.let { c ->
        ConfirmDialog(
            title = "Убрать валюту?",
            text = "${c.code} исчезнет из списка. Старые записи в этой валюте сохранятся.",
            confirmText = "Убрать",
            onConfirm = { settings.setForeignCurrencies(list.filter { it.code != c.code }) },
            onDismiss = { askDelete = null },
        )
    }
}

// ======================= Оплата и поиск запчастей =======================

@Composable
private fun PayAndSearchPage(settings: AppSettings) {
    val pays by settings.payMethods.collectAsStateWithLifecycle()
    val stores by settings.partStores.collectAsStateWithLifecycle()
    var newPay by remember { mutableStateOf("") }
    var storeName by remember { mutableStateOf("") }
    var storeUrl by remember { mutableStateOf("") }
    var askPay by remember { mutableStateOf<String?>(null) }
    var askStore by remember { mutableStateOf<com.avtojournal.data.PartStore?>(null) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
        item { Text("Способы оплаты", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) }
        item {
            Text("Отмечаются в записи кнопками «Оплата:». В статистике — разбивка по способам.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(pays, key = { "p_$it" }) { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(p, modifier = Modifier.weight(1f))
                TextButton(onClick = { askPay = p }) { Text("Убрать", color = MaterialTheme.colorScheme.error) }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(newPay, { newPay = it }, label = { Text("Новый способ (Карта ПриватБанк)") }, singleLine = true, modifier = Modifier.weight(1f))
                TextButton(enabled = newPay.isNotBlank() && pays.none { it.equals(newPay.trim(), true) }, onClick = {
                    settings.setPayMethods(pays + newPay.trim()); newPay = ""
                }) { Text("Добавить") }
            }
        }
        item { Text("Поиск запчастей по артикулу", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 16.dp)) }
        item {
            Text(
                "Кнопка «Найти» у запчасти открывает поиск в этих магазинах. По умолчанию — поиск Google по сайту магазина. " +
                    "Можно вписать свою ссылку, где {q} — место для артикула.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(stores, key = { "s_" + it.name }) { st ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(st.name, fontWeight = FontWeight.SemiBold)
                    Text(st.template, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = { askStore = st }) { Text("Убрать", color = MaterialTheme.colorScheme.error) }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(storeName, { storeName = it }, label = { Text("Магазин") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(storeUrl, { storeUrl = it.trim() }, label = { Text("Ссылка поиска с {q}") }, placeholder = { Text("https://site.ua/search?q={q}") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row {
                    TextButton(enabled = storeName.isNotBlank() && storeUrl.contains("{q}"), onClick = {
                        settings.setPartStores(stores.filter { it.name != storeName.trim() } + com.avtojournal.data.PartStore(storeName.trim(), storeUrl))
                        storeName = ""; storeUrl = ""
                    }) { Text("Добавить магазин") }
                    TextButton(onClick = { settings.setPartStores(com.avtojournal.data.PartSearch.defaults) }) { Text("По умолчанию") }
                }
            }
        }
    }
    askPay?.let { p ->
        ConfirmDialog(title = "Убрать способ оплаты?", text = "«$p» исчезнет из списка. В старых записях отметка останется.", confirmText = "Убрать",
            onConfirm = { settings.setPayMethods(pays.filter { it != p }) }, onDismiss = { askPay = null })
    }
    askStore?.let { st ->
        ConfirmDialog(title = "Убрать магазин?", text = "«${st.name}» исчезнет из поиска запчастей.", confirmText = "Убрать",
            onConfirm = { settings.setPartStores(stores.filter { it.name != st.name }) }, onDismiss = { askStore = null })
    }
}
