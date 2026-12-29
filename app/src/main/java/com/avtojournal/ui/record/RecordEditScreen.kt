package com.avtojournal.ui.record

import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Inventory2
import com.avtojournal.ui.kit.softCard
import com.avtojournal.ui.tour.tourTarget
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SuggestionChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.avtojournal.data.CodeDraft
import com.avtojournal.data.CodeStatus
import com.avtojournal.data.ErrorCodes
import com.avtojournal.data.Part
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.Place
import com.avtojournal.data.PlaceKind
import com.avtojournal.data.Places
import com.avtojournal.data.RecordType
import com.avtojournal.data.now
import com.avtojournal.ui.AttachmentDialog
import com.avtojournal.ui.AttachmentRow
import com.avtojournal.ui.Badge2
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.PhotoThumb
import com.avtojournal.ui.PhotoViewerDialog
import com.avtojournal.ui.PlaceField
import com.avtojournal.ui.SectionTitle
import com.avtojournal.ui.SuggestionList
import com.avtojournal.ui.appViewModel
import com.avtojournal.ui.asInput
import com.avtojournal.ui.icon
import com.avtojournal.ui.color
import com.avtojournal.ui.openAttachment
import com.avtojournal.ui.parseDouble
import com.avtojournal.ui.parseInt

/** Быстрые подсказки названий по типу записи. */
private val suggestions = mapOf(
    RecordType.REPAIR to listOf("Замена колодок", "Ремонт подвески", "Замена ремня ГРМ", "Ремонт двигателя", "Электрика"),
    RecordType.SERVICE to listOf("Замена масла и фильтров", "Плановое ТО", "Замена воздушного фильтра", "Замена антифриза", "Развал-схождение"),
    RecordType.PARTS to listOf("Масло", "Фильтры", "Аккумулятор", "Свечи", "Щётки стеклоочистителя"),
    RecordType.DIAG to listOf("Компьютерная диагностика", "Проверка ошибок", "Диагностика ходовой"),
    RecordType.TIRES to listOf("Сезонная смена шин", "Новые шины", "Балансировка", "Ремонт прокола"),
    RecordType.INSURANCE to listOf("ОСАГО", "КАСКО", "Зелёная карта"),
)

/** Типы записей, где бывают запчасти и работы по регламенту. */
private val serviceTypes = setOf(
    RecordType.REPAIR, RecordType.SERVICE, RecordType.PARTS, RecordType.TIRES, RecordType.DIAG, RecordType.OTHER,
)

private fun String.decimalInput() = filter { c -> c.isDigit() || c == '.' || c == ',' }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecordEditScreen(
    vehicleId: String,
    recordId: String?,
    copyFromId: String?,
    initialType: String? = null,
    fromStock: String? = null,
    onDone: () -> Unit,
    onRepeat: (String) -> Unit,
    onTank: () -> Unit = {},
    onStock: (String) -> Unit = {},
    toGarage: Boolean = false,
    /** Продолжаем черновик. */
    draftId: String? = null,
) {
    val container = LocalAppContainer.current
    val ctx = LocalContext.current
    val formId = rememberSaveable { recordId ?: draftId ?: com.avtojournal.data.newId() }
    val vm = appViewModel { RecordEditViewModel(it.repository, it.photos, it.files, it.settings, vehicleId, recordId, copyFromId, initialType, fromStock, toGarage, formId, it.drafts) }
    val buzz = com.avtojournal.ui.kit.rememberSavedBuzz()
    val f = vm.form
    val main = container.settings.currency.value
    val unit = container.settings.distanceUnit.value
    val foreignList = container.settings.foreignCurrencies.value
    val vehicle = vm.vehicle
    val cur = if (f.currency.isBlank()) main else container.settings.symbolOf(f.currency)

    var confirmDelete by remember { mutableStateOf(false) }
    var askStock by remember { mutableStateOf(false) }
    // открытые фото (id) и с какого начать
    var viewer by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    fun view(list: List<com.avtojournal.data.Photo>, at: Int) { viewer = list.map { it.id } to at }
    /** Для какой детали снимаем; "" — чек и общие. */
    var photoFor by rememberSaveable { mutableStateOf("") }
    var editCode by remember { mutableStateOf<CodeDraft?>(null) }
    var editFile by remember { mutableStateOf<com.avtojournal.data.Attachment?>(null) }
    var removePhoto by remember { mutableStateOf<com.avtojournal.data.Photo?>(null) }
    var currencyMenu by remember { mutableStateOf(false) }

    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) vm.addPhotos(listOf(Uri.parse(u)), photoFor)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) vm.addPhotos(uris, photoFor)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.addFiles(uris)
    }
    LaunchedEffect(vm.justAdded) { vm.justAdded?.let { editFile = it; vm.justAdded = null } }

    fun shoot(partId: String) {
        photoFor = partId
        val u = container.photos.newCameraUri()
        cameraUri = u.toString()
        camera.launch(u)
    }
    fun pickPhotos(partId: String) {
        photoFor = partId
        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    var issues by remember { mutableStateOf<List<com.avtojournal.data.CheckIssue>>(emptyList()) }
    var report by remember { mutableStateOf<com.avtojournal.data.FillReport?>(null) }

    var sentToGarage by remember { mutableStateOf(0) }
    fun finish(r: com.avtojournal.data.FillReport?) {
        buzz()
        if (sentToGarage > 0) android.widget.Toast.makeText(ctx, "Лежит на складе гаража", android.widget.Toast.LENGTH_SHORT).show()
        if (r != null) report = r else onDone()
    }

    fun trySave() {
        // уходит всё, а файл хранить на складе негде — объясняем, а не теряем молча
        if (vm.toGarage > 0 && vm.toCar == 0 && vm.attachments.isNotEmpty()) { askStock = true; return }
        sentToGarage = vm.toGarage
        val found = vm.checks()
        if (found.isEmpty()) vm.save(::finish) else issues = found
    }

    // ---------- «Назад» с несохранённым (V41) ----------
    var askLeave by remember { mutableStateOf(false) }
    val dirty by remember(vm) { androidx.compose.runtime.derivedStateOf { vm.dirty } }
    fun leave() { if (vm.dirty) askLeave = true else onDone() }
    androidx.activity.compose.BackHandler(enabled = dirty) { askLeave = true }
    // свернули приложение или открыли камеру — Android может его закрыть
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { vm.keepDraft() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            recordId != null -> "Запись"
                            copyFromId != null -> "Повтор записи"
                            else -> "Новая запись"
                        }
                    )
                },
                navigationIcon = { IconButton(onClick = ::leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    if (recordId != null) {
                        IconButton(onClick = { onRepeat(recordId) }) { Icon(Icons.Filled.ContentCopy, "Повторить") }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Удалить") }
                    }
                },
            )
        },
        bottomBar = { com.avtojournal.ui.SaveBar(
            when { vm.toGarage == 0 -> "Сохранить запись"; vm.toCar == 0 -> "Сохранить в гараж"; else -> "Сохранить: машина ${vm.toCar}, гараж ${vm.toGarage}" },
            vm.canSave,
        ) { trySave() } },
    ) { padding ->
        if (!vm.loaded) return@Scaffold
        val isFuel = f.type == RecordType.FUEL
        val hasParts = vm.parts.isNotEmpty() && !isFuel
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            if (vm.resumed) Text(
                "Продолжаем с того места, где остановились",
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.SOON),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.SOON)).padding(horizontal = 14.dp, vertical = 10.dp),
            )
            // ---------- Тип: одна строка «Заправка ▾» (выбран в меню «+», менять нужно редко) ----------
            val (typeBg, typeFg) = com.avtojournal.ui.softColors(f.type.color)
            var typeMenu by remember { mutableStateOf(false) }
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(typeBg)
                        .clickable { typeMenu = true }.semantics { contentDescription = "Тип записи" }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(f.type.icon, null, Modifier.size(20.dp), tint = typeFg)
                    Text("  ${f.type.title} ▾", fontWeight = FontWeight.Bold, color = typeFg)
                }
                DropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                    RecordType.entries.filter { it != RecordType.INSPECTION || f.type == it }.forEach { t ->
                        DropdownMenuItem(
                            text = { Text(t.title) }, leadingIcon = { com.avtojournal.ui.IconTile(t.icon, t.color, 28.dp) },
                            onClick = { vm.changeType(t); typeMenu = false },
                        )
                    }
                }
            }

            Column(Modifier.padding(horizontal = 16.dp)) {
                // ---------- Что сделано (у заправки не нужно — название подставится само) ----------
                if (!isFuel && !(vm.many && vm.titleAuto)) {
                    OutlinedTextField(
                        value = f.title, onValueChange = { vm.form = vm.form.copy(title = it) },
                        label = { Text(if (vm.many) "Название покупки" else if (f.type == RecordType.PARTS) "Что купили" else "Название работ / покупки") }, placeholder = { Text(f.type.title) },
                        maxLines = 2, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                    // подсказки при наборе: сначала ваше, потом типовые; пустое поле — ваши частые работы
                    val tips = com.avtojournal.data.HomeLogic.titleSuggestions(f.title, vm.titleHistory(), suggestions[f.type].orEmpty(), if (f.title.isBlank()) 5 else 4)
                    if (tips.isNotEmpty() && f.title.isBlank()) {
                        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            tips.forEach { t -> SuggestionChip(onClick = { vm.form = vm.form.copy(title = t) }, label = { Text(t) }) }
                        }
                    } else if (tips.isNotEmpty() && f.title.trim().length >= 2) {
                        Column(
                            Modifier.padding(top = 2.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        ) {
                            tips.forEach { t ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { vm.form = vm.form.copy(title = t) }.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(t, modifier = Modifier.weight(1f))
                                    vm.lastCostFor(t)?.let { Text("было ${Fmt.money(it, main)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                            }
                        }
                    }
                }

                // ---------- Сумма (+ литры у заправки; у остальных — сумма и пробег в одну строку) ----------
                val currencyButton: @Composable () -> Unit = {
                    Box {
                        TextButton(
                            onClick = { currencyMenu = true },
                            modifier = Modifier.semantics { contentDescription = "Валюта" },
                        ) { Text("$cur ▾") }
                        DropdownMenu(expanded = currencyMenu, onDismissRequest = { currencyMenu = false }) {
                            DropdownMenuItem(text = { Text("$main — основная") }, onClick = { vm.setCurrency(""); currencyMenu = false })
                            foreignList.forEach { c ->
                                DropdownMenuItem(text = { Text("${c.symbol} (${c.code})") }, onClick = { vm.setCurrency(c.code); currencyMenu = false })
                            }
                        }
                    }
                }
                val sumField: @Composable (Modifier) -> Unit = { m ->
                    OutlinedTextField(
                        value = f.amount, onValueChange = { vm.form = vm.form.copy(amount = it.decimalInput()) },
                        label = { Text(if (vm.simple) "Цена за всё" else if (hasParts) "Работа" else "Сумма") },
                        trailingIcon = currencyButton,
                        singleLine = true, modifier = m,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                // ---------- Пробег ----------
                val odo = parseInt(f.odometer)
                val tooLow = vm.odometerTooLow(odo)
                val untouched = vm.prefilledOdometer != null && f.odometer == vm.prefilledOdometer
                val odoField: @Composable (Modifier) -> Unit = { m ->
                OutlinedTextField(
                    value = f.odometer, onValueChange = { vm.form = vm.form.copy(odometer = it.filter(Char::isDigit)) },
                    label = { Text("Пробег") }, suffix = { Text(unit) },
                    singleLine = true, modifier = m,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = tooLow,
                    supportingText = {
                        when {
                            tooLow -> Text("Меньше последнего (${Fmt.number(vm.lastOdometer)}) — проверьте")
                            untouched && isFuel -> Text("Примерный — для точного расхода впишите с приборки")
                            untouched -> Text("Примерный — поправьте")
                        }
                    },
                )

                }
                if (isFuel) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        sumField(Modifier.weight(1.25f))
                        OutlinedTextField(
                            value = f.liters, onValueChange = { vm.form = vm.form.copy(liters = it.decimalInput()) },
                            label = { Text("Литры") }, suffix = { Text("л") },
                            singleLine = true, modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    }
                if (f.currency.isNotBlank()) {
                    val rate = parseDouble(f.rate)
                    OutlinedTextField(
                        value = f.rate, onValueChange = { vm.form = vm.form.copy(rate = it.decimalInput()) },
                        label = { Text("Курс: $main за 1 $cur") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        supportingText = {
                            Text(
                                if (rate != null && rate > 0) "≈ ${Fmt.money(vm.total * rate, main)} — в статистике считается в $main"
                                else "Укажите курс — в статистике всё считается в $main"
                            )
                        },
                    )
                }
                if (isFuel) {
                    // цена за литр считается сама
                    val liters = parseDouble(f.liters)
                    val cost = parseDouble(f.amount)
                    val info = ArrayList<String>()
                    if (liters != null && liters > 0 && cost != null) info += "= ${Fmt.money2(cost / liters, cur)}/л"
                    vm.lastFuelPrice()?.let { info += "в прошлый раз ${Fmt.money2(it, main)}" }
                    if (info.isNotEmpty()) Text(info.joinToString(" · "), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                    if (vehicle != null && vehicle.isBiFuel) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0, 1).forEach { k ->
                                FilterChip(selected = f.fuelKind == k, onClick = { vm.form = vm.form.copy(fuelKind = k) }, label = { Text(vehicle.fuelName(k)) })
                            }
                        }
                    }
                }

                    odoField(Modifier.fillMaxWidth().padding(top = 4.dp))
                } else {
                    if (vm.simple) PurchaseFields(
                        vm.buy, unit = com.avtojournal.data.PartUnits.of(f.title), brands = vm.brandSuggestions(),
                        warranty = vm.warrantyFor(f.title), price = sumField,
                    ) { vm.buy = it }
                    else if (!vm.many) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 6.dp)) {
                        sumField(Modifier.weight(1f))
                        odoField(Modifier.weight(1f))
                    }
                if (f.currency.isNotBlank()) {
                    val rate = parseDouble(f.rate)
                    OutlinedTextField(
                        value = f.rate, onValueChange = { vm.form = vm.form.copy(rate = it.decimalInput()) },
                        label = { Text("Курс: $main за 1 $cur") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        supportingText = {
                            Text(
                                if (rate != null && rate > 0) "≈ ${Fmt.money(vm.total * rate, main)} — в статистике считается в $main"
                                else "Укажите курс — в статистике всё считается в $main"
                            )
                        },
                    )
                }
                }

                val prev = vm.priceHistory()
                if (prev.isNotEmpty()) {
                    Card(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.History, null, Modifier.size(16.dp))
                                Text("  Раньше это стоило:", style = MaterialTheme.typography.labelLarge)
                            }
                            prev.forEach { r ->
                                Text(
                                    "${Fmt.date(r.date)} — ${Fmt.money(r.cost, main)}" + (if (r.place.isNotBlank()) " (${r.place})" else ""),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }

                if (f.type == RecordType.OIL) {
                    OutlinedTextField(
                        value = f.liters, onValueChange = { vm.form = vm.form.copy(liters = it.decimalInput()) },
                        label = { Text("Долито масла") }, suffix = { Text("л") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }

                // ---------- АЗС: по геолокации или из списка ----------
                val kind = Places.kindFor(f.type)
                if (isFuel) {
                    val askGeo = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
                        if (res.values.any { it }) com.avtojournal.ui.map.lastLocationOf(ctx)?.let { vm.detectStation(it.latitude, it.longitude) }
                    }
                    LaunchedEffect(vm.loaded) {
                        if (vm.isNew) com.avtojournal.ui.map.lastLocationOf(ctx)?.let { vm.detectStation(it.latitude, it.longitude) }
                    }
                    vm.nearStation?.let { (mp, d) ->
                        Row(
                            Modifier.padding(top = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.OK)).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            com.avtojournal.ui.IconTile(Icons.Filled.LocalGasStation, com.avtojournal.ui.Palette.fuel, 34.dp)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text("Вы на «${com.avtojournal.data.MapLogic.title(mp)}» · $d м", fontWeight = FontWeight.Bold, color = com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK))
                                Text("определено по геолокации — цена появится на карте", style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { vm.dropStation() }) { Text("Другая") }
                        }
                    }
                    if (vm.nearStation == null && vm.isNew && !com.avtojournal.ui.map.hasLocationOf(ctx)) {
                        TextButton(onClick = {
                            askGeo.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
                        }) { Icon(Icons.Filled.MyLocation, null, Modifier.size(16.dp)); Text("  Определить АЗС по геолокации") }
                    }
                    PlaceField(
                        label = "АЗС", value = f.place, kind = kind, places = vm.places, usage = vm.placeUsage,
                        onChange = { vm.form = vm.form.copy(place = it, placeId = "", newPlace = false) },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                // ---------- Кто делал: мастер или СТО (V33) ----------
                val byMaster = f.type in warrantyTypes
                if (byMaster) com.avtojournal.ui.map.MasterField(
                    value = f.place, chosen = f.placeId.isNotBlank() || f.newPlace, where = vm.masterWhere(),
                    places = vm.places, points = vm.points, usage = vm.placeUsage, records = vm.allRecords,
                    onText = { vm.typeMaster(it) }, onPick = { vm.pickMaster(it) }, onNew = { vm.newMaster(it) }, onPoint = { vm.setHere(it) },
                )

                // ---------- редкое и второстепенное — свёрнутыми строками ----------
                val pays = container.settings.payMethods.value
                if (isFuel) {
                    FoldRow("Бак", if (f.fullTank) "✓ до полного" + (if (f.missedPrevious) " · пропущена прошлая" else "") else "не до полного", modifier = Modifier.tourTarget("fuel_full")) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.form = vm.form.copy(fullTank = !vm.form.fullTank) }) {
                            Checkbox(checked = f.fullTank, onCheckedChange = { vm.form = vm.form.copy(fullTank = it) })
                            Text("Заправил до полного бака")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.form = vm.form.copy(missedPrevious = !vm.form.missedPrevious) }) {
                            Checkbox(checked = f.missedPrevious, onCheckedChange = { vm.form = vm.form.copy(missedPrevious = it) })
                            Column {
                                Text("Пропустил прошлую заправку")
                                Text("расход за этот участок не посчитается", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (vehicle != null && vehicle.tankVolume == null) {
                            TextButton(onClick = onTank) { Text("+ Укажите объём бака — посчитаю запас хода") }
                        }
                    }
                }
                if (vm.simple || vm.many) PlaceField(
                    label = "Магазин", value = f.place, kind = kind, places = vm.places, usage = vm.placeUsage,
                    onChange = { vm.form = vm.form.copy(place = it, placeId = "", newPlace = false) },
                )
                FoldRow("Когда", Fmt.dateTime(f.date)) { DateTimeRow(f.date, { vm.form = vm.form.copy(date = it) }) }
                if (byMaster) FoldRow("Гарантия на работу", f.workWarrantyUntil?.let { "до ${Fmt.date(it)}" } ?: "нет") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = f.workWarrantyUntil == null, onClick = { vm.form = vm.form.copy(workWarrantyUntil = null) }, label = { Text("Нет") })
                        listOf(1 to "1 месяц", 3 to "3 месяца", 6 to "6 месяцев", 12 to "1 год").forEach { (m, t) ->
                            val until = com.avtojournal.data.MyMasters.warrantyUntil(f.date, m)
                            FilterChip(selected = f.workWarrantyUntil == until, onClick = { vm.form = vm.form.copy(workWarrantyUntil = until) }, label = { Text(t) })
                        }
                    }
                    f.workWarrantyUntil?.let { DateTimeRow(it, { d -> vm.form = vm.form.copy(workWarrantyUntil = d) }, showTime = false) }
                }
                if (!isFuel && !byMaster && !vm.simple && !vm.many) {
                    FoldRow(
                        "Где и оплата",
                        listOf(f.place, f.paymentMethod).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "не указано" },
                    ) {
                        PlaceField(
                            label = if (f.type == RecordType.PARTS) "Магазин" else "СТО / мастер",
                            value = f.place, kind = kind, places = vm.places, usage = vm.placeUsage,
                            onChange = { vm.form = vm.form.copy(place = it, placeId = "", newPlace = false) },
                        )
                        PayChips(pays, f.paymentMethod) { vm.form = vm.form.copy(paymentMethod = it) }
                    }
                } else if (pays.isNotEmpty()) {
                    FoldRow("Оплата", f.paymentMethod.ifBlank { "не указано" }) {
                        PayChips(pays, f.paymentMethod) { vm.form = vm.form.copy(paymentMethod = it) }
                    }
                }

                // ---------- Диагностика ----------
                if (f.type == RecordType.DIAG) {
                    SectionTitle("Диагностика")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            f.diagSystem, { vm.form = vm.form.copy(diagSystem = it) }, label = { Text("Что сканировали") },
                            placeholder = { Text("Двигатель") }, singleLine = true, modifier = Modifier.weight(1.3f), // подпись целиком в одну строку
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        )
                        OutlinedTextField(
                            f.diagTool, { vm.form = vm.form.copy(diagTool = it) }, label = { Text("Сканер") },
                            placeholder = { Text("VCDS") }, singleLine = true, modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (f.type == RecordType.DIAG || vm.codes.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                        Text("Коды ошибок", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        TextButton(onClick = { editCode = CodeDraft(code = "") }) { Text("+ Код") }
                    }
                    vm.codes.forEach { c -> CodeCard(c, vm.codeHistoryText(c.code)) { editCode = c } }
                    if (vm.codes.isEmpty()) {
                        Text(
                            "Добавьте коды с экрана сканера. Описание сохранится — в следующий раз подставится само.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // ---------- Регламент: подсказка по названию + выбор из списка ----------
                val itemsToShow = vm.maintenanceItems.filter { (it.enabled && !(it.oneTime && it.done)) || it.id in vm.doneItems }
                if (f.type in serviceTypes && !vm.simple && !vm.many && itemsToShow.isNotEmpty()) {
                    var pick by remember { mutableStateOf(false) }
                    val matched = com.avtojournal.data.HomeLogic.matchItems(f.title, itemsToShow.filter { it.id !in vm.doneItems })
                    val chosen = itemsToShow.filter { it.id in vm.doneItems }
                    Column(Modifier.tourTarget("rec_items")) {
                    SectionTitle("Регламент")
                    if (matched.isNotEmpty()) {
                        Text("Похоже, это:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (chosen + matched).forEach { item ->
                            FilterChip(selected = item.id in vm.doneItems, onClick = { vm.toggleItem(item.id) }, label = { Text(item.title) })
                        }
                    }
                    TextButton(onClick = { pick = true }) {
                        Text(if (chosen.isEmpty()) "Выбрать из регламента (${itemsToShow.size}) ▾" else "Изменить выбор ▾")
                    }
                    }
                    if (pick) RegulationPicker(itemsToShow, vm.doneItems, matched.map { it.id }.toSet(), { vm.toggleItem(it) }) { pick = false }
                }

                // ---------- Жалобы к мастеру: галочками ----------
                if (f.type in serviceTypes && !vm.simple && !vm.many && vm.complaints.isNotEmpty()) {
                    SectionTitle("Решает жалобы")
                    vm.complaints.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { vm.toggleComplaint(c.id) }) {
                            Checkbox(checked = c.id in vm.resolved, onCheckedChange = { vm.toggleComplaint(c.id) })
                            Text(c.text)
                        }
                    }
                }

                // ---------- Запчасти и итог ----------
                // ---------- Куда детали (V40) ----------
                if (vm.many || (vm.simple && vm.isNew && vm.startInGarage)) {
                    DestPicker(vm.dest, if (vm.many) Dest.entries else listOf(Dest.CAR, Dest.GARAGE)) { vm.chooseDest(it) }
                }
                // ---------- Покупка: список деталей (V40) ----------
                if (vm.simple) OutlinedButton(onClick = { vm.addMore() }, enabled = f.title.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("+ Ещё деталь") }
                if (vm.many) {
                    Column(Modifier.padding(top = 12.dp).fillMaxWidth().softCard()) {
                        vm.parts.forEach { p ->
                            val mine = vm.photosOf(p.id)
                            Row(Modifier.fillMaxWidth().clickable { vm.editPart = p }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                PartThumb(mine.map { vm.file(it) }, p.name, onOpen = { view(mine, 0) }, onCamera = { shoot(p.id) }, onGallery = { pickPhotos(p.id) })
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Row {
                                        Text(p.name, style = com.avtojournal.ui.nameStyle(), modifier = Modifier.weight(1f))
                                        p.price?.let { Text(Fmt.money(it, cur), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp)) }
                                    }
                                    val line = listOf(p.quantity?.let { "${Fmt.decimal(it)} ${com.avtojournal.data.PartUnits.of(p.name)}" }.orEmpty(), p.brand, p.partNumber).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (vm.dest == Dest.MIX) PlaceChip(p.name, vm.inGarage(p.id)) { vm.togglePart(p.id) }
                                }
                            }
                            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        Text(
                            "+ Ещё деталь", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                            modifier = Modifier.fillMaxWidth().clickable { vm.addMore() }.padding(horizontal = 14.dp, vertical = 14.dp),
                        )
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 14.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Итого", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(Fmt.money(vm.total, ""), fontWeight = FontWeight.Bold)
                            currencyButton()
                        }
                    }
                }

                // под списком: иначе переключатели деталей уезжают за край экрана
                if (vm.toGarage > 0) {
                    OutlinedTextField(vm.stockPlace, { vm.stockPlace = it }, label = { Text("Где лежит") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    Row(Modifier.fillMaxWidth().clickable { vm.returnUntil = if (vm.returnUntil == null) f.date + 14 * com.avtojournal.data.DAY_MS else null }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(vm.returnUntil != null, { on -> vm.returnUntil = if (on) f.date + 14 * com.avtojournal.data.DAY_MS else null })
                        Text("Можно вернуть в магазин")
                    }
                    vm.returnUntil?.let { DateTimeRow(it, { d -> vm.returnUntil = d }, showTime = false) }
                    if (!vm.isNew) Text(
                        if (vm.toCar == 0) "Покупка уйдёт из Журнала: ${Fmt.money(vm.garageSum, cur)} станут тратой гаража. Общая сумма не изменится."
                        else "В гараж уйдёт ${Fmt.money(vm.garageSum, cur)}, в записи останется ${Fmt.money(vm.total - vm.garageSum, cur)}. Общая сумма не изменится.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 14.dp, vertical = 11.dp),
                    )
                }
                if (f.type in serviceTypes && !vm.simple && !vm.many) {
                    if (f.type != RecordType.PARTS) com.avtojournal.ui.garage.StockForRecord(
                        matching = vm.stockMatching(), all = vm.stockForCar(), left = { vm.stockLeft(it) }, onTake = { i, q -> vm.takeFromStock(i, q) },
                    )
                    SectionTitle("Запчасти")
                    vm.parts.forEach { p ->
                        val mine = vm.photosOf(p.id)
                        PartRow(p, cur, p.id in vm.draftParts, mine.map { vm.file(it) }, onPhoto = { view(mine, 0) }) { vm.editPart = p }
                    }
                    OutlinedButton(onClick = { vm.editPart = Part(recordId = vm.id, name = "") }) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        Text("  Запчасть")
                    }
                    if (hasParts) {
                        TotalCard(parseDouble(f.amount) ?: 0.0, vm.partsTotal, vm.total, cur)
                    }
                    if (vm.hasStockParts) Text(
                        "Детали со склада уже посчитаны в тратах при покупке. В сумме «Потрачено» второй раз они не прибавятся.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                    )
                }

                // ---------- «Ещё не поставили?» → на склад гаража (V39) ----------
                if (vm.canStock) Row(
                    Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { askStock = true }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    com.avtojournal.ui.IconTile(Icons.Filled.Inventory2, com.avtojournal.ui.Palette.service, 38.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Ещё не поставили?", fontWeight = FontWeight.Bold)
                        Text("Убрать на склад гаража", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
                }

                // ---------- Фото и файлы: одна кнопка ----------
                var attachMenu by remember { mutableStateOf(false) }
                val common = if (vm.simple) vm.photos.toList() else vm.photosOf("")
                // детали со своими фото — внизу только чек и общее
                if (vm.many || vm.parts.isNotEmpty()) {
                    SectionTitle("Чек и общие фото")
                    Text("Ко всей записи. Фото детали — нажмите на неё в списке.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.padding(top = 10.dp)) {
                    OutlinedButton(onClick = { attachMenu = true }) {
                        Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp))
                        Text("  Фото или файл")
                    }
                    DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                        DropdownMenuItem(text = { Text("Камера") }, leadingIcon = { Icon(Icons.Filled.CameraAlt, null) }, onClick = {
                            attachMenu = false
                            shoot("")
                        })
                        DropdownMenuItem(text = { Text("Галерея") }, leadingIcon = { Icon(Icons.Filled.PhotoLibrary, null) }, onClick = {
                            attachMenu = false
                            pickPhotos("")
                        })
                        DropdownMenuItem(text = { Text("Файл (заказ-наряд, лог сканера)") }, leadingIcon = { Icon(Icons.Filled.AttachFile, null) }, onClick = {
                            attachMenu = false
                            filePicker.launch(arrayOf("*/*"))
                        })
                    }
                }
                if (common.isNotEmpty() || vm.importing > 0) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        common.forEachIndexed { i, p ->
                            PhotoThumb(vm.file(p), 100.dp, label = "Открыть фото ${i + 1}", onClick = { view(common, i) }, onRemove = { removePhoto = p })
                        }
                        repeat(vm.importing) {
                            Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                    }
                }
                vm.attachments.forEach { a ->
                    AttachmentRow(a, onClick = { editFile = a }, onOpen = { openAttachment(ctx, vm.files, a) })
                }

                // ---------- Заметка: по кнопке ----------
                var showNotes by rememberSaveable { mutableStateOf(false) }
                if (showNotes || f.notes.isNotBlank()) {
                    OutlinedTextField(
                        value = f.notes, onValueChange = { vm.form = vm.form.copy(notes = it) },
                        label = { Text("Заметка: гарантия, что сказал мастер…") },
                        minLines = 2, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                } else {
                    TextButton(onClick = { showNotes = true }) { Text("+ Заметка") }
                }
                if (vm.simple) {
                    val till = vm.buy.warrantyUntil
                    if (till == null) TextButton(onClick = { vm.buy = vm.buy.copy(warrantyUntil = f.date + 365L * 24 * 3600 * 1000) }) { Text("+ Гарантия") }
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Гарантия до", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).padding(start = 8.dp)) { DateTimeRow(till, { d -> vm.buy = vm.buy.copy(warrantyUntil = d) }, showTime = false) }
                        TextButton(onClick = { vm.buy = vm.buy.copy(warrantyUntil = null) }) { Text("Нет") }
                    }
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }

    if (issues.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { issues = emptyList() },
            title = { Text("Проверьте данные") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    issues.forEach { Text(it.text) }
                    if (f.type == RecordType.FUEL) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.form = vm.form.copy(missedPrevious = !vm.form.missedPrevious) }) {
                            Checkbox(checked = vm.form.missedPrevious, onCheckedChange = { vm.form = vm.form.copy(missedPrevious = it) })
                            Text("Пропустил прошлую заправку")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { issues = emptyList(); vm.save(::finish) }) { Text("Всё верно") } },
            dismissButton = { TextButton(onClick = { issues = emptyList() }) { Text("Исправить") } },
        )
    }
    if (askLeave) com.avtojournal.ui.LeaveDialog(
        title = if (recordId == null) "Сохранить запись?" else "Сохранить изменения?",
        what = listOfNotNull(
            vm.headline(), vm.total.takeIf { it > 0 }?.let { Fmt.money(it, cur) }, vm.photos.size.takeIf { it > 0 }?.let { "$it фото" },
        ).joinToString(" · "),
        canSave = vm.canSave,
        onSave = { askLeave = false; trySave() },
        onStay = { askLeave = false },
        onDiscard = { askLeave = false; vm.discard(); onDone() },
    )
    report?.let { r -> FillReportDialog(r, main, unit) { report = null; onDone() } }
    if (askStock) {
        val files = vm.attachments.isNotEmpty()
        val byButton = vm.toGarage > 0
        AlertDialog(
            onDismissRequest = { askStock = false },
            title = { Text(if (files) "Сначала уберите файл" else "Убрать «${f.title.ifBlank { "деталь" }}» на склад?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (files) Text("К покупке прикреплён файл, а на складе хранятся только фото. Уберите файл из записи или оставьте ${if (byButton) "хотя бы одну деталь на машине" else "покупку в Журнале"}.")
                    else {
                        val pics = when (vm.photos.size) { 0 -> ""; 1 -> " и фото"; else -> " и все ${vm.photos.size} фото" }
                        StockPoint("Деталь, цена, магазин, дата$pics переедут в гараж.")
                        StockPoint("Из Журнала машины покупка уйдёт: пока деталь лежит, ${Fmt.money(vm.total, cur)} — трата гаража.")
                        StockPoint("Поставите на машину — запись и сумма вернутся к ней. Общая сумма не изменится.")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { askStock = false; if (!files) vm.moveToStock { buzz(); onStock(it) } }) { Text(if (files) "Понятно" else "Убрать на склад") }
            },
            dismissButton = { if (!files) TextButton(onClick = { askStock = false }) { Text("Отмена") } },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Удалить запись?",
            text = "Запись, её запчасти, фото и файлы будут удалены." + if (vm.hasStockParts) " Детали, взятые со склада, снова будут лежать на складе." else "",
            onConfirm = { vm.delete(onDone) },
            onDismiss = { confirmDelete = false },
        )
    }
    removePhoto?.let { p ->
        ConfirmDialog(title = "Удалить фото?", text = "Фото будет убрано из записи.", onConfirm = { vm.removePhoto(p) }, onDismiss = { removePhoto = null })
    }
    vm.editPart?.let { p ->
        val exists = vm.parts.any { it.id == p.id }
        val mine = vm.photosOf(p.id)
        androidx.compose.runtime.key(p.id) { PartDialog(
            initial = p,
            currency = cur,
            places = vm.places,
            usage = vm.placeUsage,
            nameSuggestions = vm.partNameSuggestions(),
            brandSuggestions = vm.brandSuggestions(),
            history = { vm.partPriceHistory(it) },
            warranty = { vm.warrantyFor(it) },
            purchase = vm.many,
            photos = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    mine.forEachIndexed { i, ph -> PhotoThumb(vm.file(ph), 64.dp, onClick = { view(mine, i) }, onRemove = { removePhoto = ph }) }
                    PhotoAdd("Фото детали", 64.dp, onCamera = { shoot(p.id) }, onGallery = { pickPhotos(p.id) })
                }
            },
            onSave = { vm.savePart(it); vm.closePart() },
            onMore = if (exists || !vm.many) null else ({ vm.savePart(it); vm.addMore() }),
            onDelete = if (exists) ({ vm.deletePart(p); vm.closePart() }) else null,
            onTyping = { vm.typing(it) },
            onDismiss = { vm.closePart() },
        ) }
    }
    // просмотр фото — после окна детали, чтобы открывался поверх него
    viewer?.let { (ids, at) ->
        val list = ids.mapNotNull { i -> vm.photos.firstOrNull { it.id == i } }
        if (list.isEmpty()) viewer = null
        else PhotoViewerDialog(list.map { vm.file(it) }, at, action = if (vm.parts.isEmpty()) null else ({ page -> list.getOrNull(page)?.let { ph -> PhotoOwner(ph, vm.parts + listOfNotNull(vm.editPart?.takeIf { e -> vm.parts.none { it.id == e.id } })) { vm.givePhoto(ph, it) } } })) { viewer = null }
    }
    editCode?.let { c ->
        CodeDialog(
            initial = c,
            exists = vm.codes.any { it.id == c.id },
            lookup = { vm.lookupCode(it) },
            historyText = { vm.codeHistoryText(it) },
            onSave = { vm.saveCode(it); editCode = null },
            onDelete = { vm.removeCode(c); editCode = null },
            onDismiss = { editCode = null },
        )
    }
    editFile?.let { a ->
        AttachmentDialog(
            initial = a, storage = vm.files,
            descriptionLabel = if (f.type == RecordType.DIAG) "Что сканировали / что в файле" else "Что это за файл",
            onSave = { vm.saveAttachment(it); editFile = null },
            onDelete = { vm.removeAttachment(a); editFile = null },
            onDismiss = { editFile = null },
        )
    }
}

/** Простая покупка (V39): цена и сколько, производитель и артикул. При крупном шрифте — по одному в строке. */
@Composable
private fun PurchaseFields(
    b: BuyForm, unit: String, brands: List<String>, warranty: PartWithRecord?,
    price: @Composable (Modifier) -> Unit, onChange: (BuyForm) -> Unit,
) {
    val wide = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
    val qty: @Composable (Modifier) -> Unit = { m ->
        OutlinedTextField(
            b.qty, { onChange(b.copy(qty = it.decimalInput())) }, label = { Text("Сколько") }, suffix = { Text(unit) },
            singleLine = true, modifier = m, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }
    val brand: @Composable (Modifier) -> Unit = { m ->
        OutlinedTextField(b.brand, { onChange(b.copy(brand = it)) }, label = { Text("Производитель") }, singleLine = true, modifier = m)
    }
    val number: @Composable (Modifier) -> Unit = { m ->
        OutlinedTextField(b.number, { onChange(b.copy(number = it)) }, label = { Text("Артикул") }, singleLine = true, modifier = m)
    }
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (wide) {
            val full = Modifier.fillMaxWidth()
            price(full); qty(full); brand(full); number(full)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { price(Modifier.weight(1.25f)); qty(Modifier.weight(1f)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { brand(Modifier.weight(1f)); number(Modifier.weight(1f)) }
        }
        SuggestionList(b.brand, brands) { onChange(b.copy(brand = it)) }
        warranty?.let { w ->
            Text(
                "Прошлая ещё на гарантии: куплена ${Fmt.date(w.recordDate)}" + (w.part.shop.ifBlank { null }?.let { " в «$it»" } ?: "") +
                    ", до ${Fmt.date(w.part.warrantyUntil ?: 0)}. Можно заменить по гарантии.",
                style = MaterialTheme.typography.bodySmall, color = com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK),
            )
        }
    }
}

@Composable
private fun StockPoint(text: String) {
    Row {
        Icon(Icons.Filled.Check, null, Modifier.size(19.dp), tint = com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK))
        Text(text, Modifier.padding(start = 10.dp))
    }
}

/** Свёрнутая строка «Когда: Сегодня, 16:02 ▸» — по нажатию раскрывается. */
@Composable
private fun FoldRow(
    label: String, summary: String, startOpen: Boolean = false, modifier: Modifier = Modifier, content: @Composable () -> Unit,
) {
    var open by rememberSaveable(label) { mutableStateOf(startOpen) }
    Column(
        modifier.padding(top = 8.dp).fillMaxWidth().softCard()
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
            Text(summary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (open) "▴" else "▸", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp)) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PayChips(pays: List<String>, value: String, onChange: (String) -> Unit) {
    if (pays.isEmpty()) return
    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        pays.forEach { m ->
            // повторное нажатие снимает выбор — отдельная кнопка «Сбросить» не нужна
            FilterChip(selected = value == m, onClick = { onChange(if (value == m) "" else m) }, label = { Text(m) })
        }
    }
}

/** Выбор пунктов регламента: список с галочками и поиском вместо стены кнопок. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegulationPicker(
    items: List<com.avtojournal.data.MaintenanceItem>, done: Set<String>, matched: Set<String>,
    onToggle: (String) -> Unit, onClose: () -> Unit,
) {
    var q by remember { mutableStateOf("") }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onClose) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Что сделано по регламенту", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Готово") }
        }
        OutlinedTextField(
            q, { q = it }, placeholder = { Text("Поиск") }, singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        val shown = items.filter { q.isBlank() || it.title.contains(q.trim(), ignoreCase = true) }
        val groups = listOf(
            "Подходит по названию" to shown.filter { it.id in matched },
            "Регулярные" to shown.filter { it.id !in matched && !it.oneTime },
            "Разовые" to shown.filter { it.id !in matched && it.oneTime },
        ).filter { it.second.isNotEmpty() }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            groups.forEach { (title, list) ->
                item(key = "h_$title") {
                    Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp))
                }
                items(list, key = { it.id }) { m ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onToggle(m.id) }.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = m.id in done, onCheckedChange = { onToggle(m.id) })
                        Column {
                            Text(m.title)
                            val every = listOfNotNull(m.intervalKm?.let { "${Fmt.number(it)} км" }, m.intervalMonths?.let { "$it мес." }).joinToString(" или ")
                            if (every.isNotBlank()) Text("каждые $every", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FillReportDialog(r: com.avtojournal.data.FillReport, cur: String, unit: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Column {
                Text("Заправка сохранена", style = MaterialTheme.typography.labelLarge, color = Color(0xFF2E7D32))
                Text(if (r.consumption != null) "Между заправками" else "Готово")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.consumption != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ReportTile("Расход", Fmt.decimal(r.consumption), "л/100 $unit", Modifier.weight(1f))
                        r.costPerKm?.let { ReportTile("1 $unit", Fmt.money2(it, cur), "топливо", Modifier.weight(1f)) }
                    }
                    if (r.km != null) ReportLine("Проехал", "${Fmt.number(r.km)} $unit" + (r.days?.let { " за $it дн." } ?: ""))
                    r.vsAvg?.let { v ->
                        ReportLine(
                            "Сравнение",
                            when (v) { 1 -> "выше последних 5 (${Fmt.decimal(r.avg5 ?: 0.0)})"; -1 -> "ниже последних 5 (${Fmt.decimal(r.avg5 ?: 0.0)})"; else -> "на уровне последних 5" },
                            when (v) { 1 -> Color(0xFFC2410C); -1 -> Color(0xFF2E7D32); else -> Color(0xFF2E7D32) },
                        )
                    }
                } else {
                    Text(
                        when {
                            r.missedPrevious -> "Отмечено «пропустил прошлую заправку» — расход за этот участок не считаем. Со следующего полного бака всё посчитается."
                            r.first -> "Первая заправка сохранена. Расход появится после следующей заправки до полного бака."
                            r.notFull -> "Заправка не до полного — расход посчитается при следующем полном баке."
                            else -> "Расход посчитается после следующей заправки до полного бака."
                        }
                    )
                }
                r.nextInDays?.let { ReportLine("Следующая", "примерно через $it дн.") }
                r.oddHint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color(0xFFC2410C)) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Понятно") } },
    )
}

@Composable
private fun ReportTile(label: String, value: String, sub: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(10.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(sub, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ReportLine(label: String, value: String, color: Color = Color.Unspecified) {
    Row {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun TotalCard(labor: Double, parts: Double, total: Double, cur: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(12.dp)
    ) {
        Row { Text("Работа", modifier = Modifier.weight(1f)); Text(Fmt.money(labor, cur)) }
        Row { Text("Запчасти", modifier = Modifier.weight(1f)); Text(Fmt.money(parts, cur)) }
        Row {
            Text("Итого", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(Fmt.money(total, cur), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CodeCard(c: CodeDraft, history: String?, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .softCard()
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(c.code, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Badge2(ErrorCodes.kindTitle(c.code), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary)
            val (bg, fg) = when (c.status) {
                CodeStatus.CLEARED -> Color(0xFFE7F6EA) to Color(0xFF1B5E20)
                CodeStatus.PENDING -> Color(0xFFFFF1E0) to Color(0xFF5C3200)
                else -> Color(0xFFFDE9E7) to Color(0xFF7A1414)
            }
            Badge2(CodeStatus.title(c.status), bg, fg)
        }
        if (c.description.isNotBlank()) Text(c.description, style = MaterialTheme.typography.bodyMedium)
        if (c.note.isNotBlank()) {
            Text(
                c.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(6.dp),
            )
        }
        if (history != null) Text(history, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodeDialog(
    initial: CodeDraft,
    exists: Boolean,
    lookup: suspend (String) -> Pair<String, String>,
    historyText: (String) -> String?,
    onSave: (CodeDraft) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var code by remember { mutableStateOf(initial.code) }
    var status by remember { mutableStateOf(initial.status) }
    var description by remember { mutableStateOf(initial.description) }
    var note by remember { mutableStateOf(initial.note) }
    var askDelete by remember { mutableStateOf(false) }
    var autoFilled by remember { mutableStateOf(false) }
    val norm = ErrorCodes.normalize(code)
    val generic = ErrorCodes.isGeneric(norm)

    // Код уже встречался — подставляем сохранённые описание и заметку
    LaunchedEffect(norm) {
        if (norm.length >= 4 && (description.isBlank() || autoFilled)) {
            val (d, n) = lookup(norm)
            if (d.isNotBlank() || n.isNotBlank()) {
                description = d; if (note.isBlank() || autoFilled) note = n
                autoFilled = true
            } else if (autoFilled) {
                description = ""; note = ""; autoFilled = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exists) "Код ошибки" else "Новый код") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    code, { code = it.uppercase(); },
                    label = { Text("Код ошибки") }, placeholder = { Text("P0128 или 16502") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                if (norm.length >= 4) {
                    Text(
                        if (generic) "Стандартный код OBD-II — описание общее для всех машин, заметка — своя для этой машины."
                        else "Код производителя — описание сохраняется только для этой машины.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    historyText(norm)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CodeStatus.all.forEach { s ->
                        FilterChip(selected = status == s, onClick = { status = s }, label = { Text(CodeStatus.title(s)) })
                    }
                }
                OutlinedTextField(
                    description, { description = it; autoFilled = false },
                    label = { Text(if (generic) "Описание (общее)" else "Описание") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    note, { note = it; autoFilled = false },
                    label = { Text("Заметка для этой машины") },
                    placeholder = { Text("Что делали, что помогло…") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                if (exists) TextButton(onClick = { askDelete = true }) { Text("Удалить код", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = norm.isNotEmpty(), onClick = {
                onSave(initial.copy(code = norm, status = status, description = description.trim(), note = note.trim()))
            }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askDelete) {
        ConfirmDialog(title = "Удалить код?", text = "Код $norm будет убран из этой записи.", onConfirm = onDelete, onDismiss = { askDelete = false })
    }
}

@Composable
private fun PartRow(p: Part, currency: String, draft: Boolean, photos: List<java.io.File>, onPhoto: () -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    photos.firstOrNull()?.let { PhotoThumb(it, 46.dp, Modifier.padding(end = 10.dp), onClick = onPhoto) }
    Column(Modifier.weight(1f)) {
        Row {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            val price = p.price
            if (price != null) Text(Fmt.money(price, currency))
        }
        val line = listOfNotNull(
            p.brand.ifBlank { null },
            p.partNumber.ifBlank { null }?.let { "арт. $it" },
            p.quantity?.let { "${Fmt.decimal(it)} ${com.avtojournal.data.PartUnits.of(p.name)}" },
            if (p.stockId.isNotBlank()) "со склада" else p.shop.ifBlank { null },
            p.warrantyUntil?.let { "гарантия до ${Fmt.date(it)}" },
        ).joinToString(" · ")
        if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (draft) {
            Text(
                "Как в прошлый раз — проверьте или замените",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
    }
}

/** Переключатель «Куда детали»; при крупном шрифте три кнопки в ряд не помещаются — обычными чипами. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DestPicker(value: Dest, options: List<Dest>, onPick: (Dest) -> Unit) {
    Text(
        if (options.size > 2) "Куда детали" else "Куда деталь", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp),
    )
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { d -> FilterChip(selected = d == value, onClick = { onPick(d) }, label = { Text(d.title) }) }
    } else Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp)) {
        options.forEach { d ->
            val on = d == value
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) MaterialTheme.colorScheme.surfaceContainer else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onPick(d) }.semantics { selected = on }.padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    d.title, maxLines = 1, style = MaterialTheme.typography.bodyMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** У детали в списке: «На машину» / «В гараж», нажатие меняет одно на другое. */
@Composable
private fun PlaceChip(name: String, garage: Boolean, onClick: () -> Unit) {
    val bg = if (garage) com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.SOON) else MaterialTheme.colorScheme.primaryContainer
    val fg = if (garage) com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.SOON) else MaterialTheme.colorScheme.onPrimaryContainer
    Row(
        Modifier.padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(bg).clickable(onClick = onClick)
            .semantics { contentDescription = "Куда: $name" }.padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (garage) Icons.Filled.Inventory2 else Icons.Filled.DirectionsCar, null, Modifier.size(17.dp), tint = fg)
        Text(if (garage) "В гараж" else "На машину", color = fg, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 6.dp))
        Icon(Icons.Filled.SwapHoriz, null, Modifier.size(17.dp), tint = fg)
    }
}

/** Камера или галерея: пунктирный квадрат с фотоаппаратом. */
@Composable
private fun PhotoAdd(label: String, size: androidx.compose.ui.unit.Dp, onCamera: () -> Unit, onGallery: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        val line = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        Box(
            Modifier.size(size).clip(RoundedCornerShape(12.dp)).clickable { menu = true }.semantics { contentDescription = label }
                .drawBehind {
                    drawRoundRect(
                        line, cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
                    )
                },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.CameraAlt, null, Modifier.size(size / 2.6f), tint = MaterialTheme.colorScheme.primary) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Камера") }, leadingIcon = { Icon(Icons.Filled.CameraAlt, null) }, onClick = { menu = false; onCamera() })
            DropdownMenuItem(text = { Text("Галерея") }, leadingIcon = { Icon(Icons.Filled.PhotoLibrary, null) }, onClick = { menu = false; onGallery() })
        }
    }
}

/** Слева в списке: первое фото детали и сколько их; нет фото — кнопка добавить. */
@Composable
private fun PartThumb(files: List<java.io.File>, name: String, onOpen: () -> Unit, onCamera: () -> Unit, onGallery: () -> Unit) {
    if (files.isEmpty()) return PhotoAdd("Добавить фото: $name", 46.dp, onCamera, onGallery)
    Box {
        PhotoThumb(files.first(), 46.dp, onClick = onOpen, label = "Фото: $name")
        if (files.size > 1) Text(
            "${files.size}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

/** «Чьё это фото?» — под снимком: отнести к другой детали или к чеку. */
@Composable
private fun PhotoOwner(p: com.avtojournal.data.Photo, parts: List<Part>, onPick: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val owner = parts.firstOrNull { it.id == p.partId }?.name?.ifBlank { "эта деталь" } ?: "чек и общие"
    Box {
        Text(
            "Чьё это фото: $owner ▾", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(androidx.compose.ui.graphics.Color(0xCC1E293B)).clickable { menu = true }.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            parts.filter { it.name.isNotBlank() }.forEach { q -> DropdownMenuItem(text = { Text(q.name) }, onClick = { menu = false; onPick(q.id) }) }
            DropdownMenuItem(text = { Text("Чек и общие фото") }, onClick = { menu = false; onPick("") })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PartDialog(
    initial: Part,
    currency: String,
    places: List<Place>,
    usage: Map<String, Int>,
    nameSuggestions: List<String>,
    brandSuggestions: List<String>,
    history: (String) -> List<PartWithRecord>,
    warranty: (String) -> PartWithRecord?,
    /** Покупка списком: магазин общий, в окне его нет. */
    purchase: Boolean,
    photos: @Composable () -> Unit,
    onSave: (Part) -> Unit,
    /** «Готово и ещё одну»; null — кнопки нет. */
    onMore: ((Part) -> Unit)?,
    onDelete: (() -> Unit)?,
    /** Что сейчас вписано — в черновик. */
    onTyping: (Part) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var brand by rememberSaveable { mutableStateOf(initial.brand) }
    var number by rememberSaveable { mutableStateOf(initial.partNumber) }
    var shop by rememberSaveable { mutableStateOf(initial.shop) }
    var price by rememberSaveable { mutableStateOf(initial.price?.asInput().orEmpty()) }
    var qty by rememberSaveable { mutableStateOf(initial.quantity?.asInput().orEmpty()) }
    var hasWarranty by rememberSaveable { mutableStateOf(initial.warrantyUntil != null) }
    var warrantyDate by rememberSaveable { mutableStateOf(initial.warrantyUntil ?: (now() + 365L * 24 * 3600 * 1000)) }
    var notes by rememberSaveable { mutableStateOf(initial.notes) }
    var askDelete by remember { mutableStateOf(false) }
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val part = {
        initial.copy(
            name = name.trim(), brand = brand.trim(), partNumber = number.trim(), shop = shop.trim(),
            price = parseDouble(price), quantity = parseDouble(qty),
            warrantyUntil = if (hasWarranty) warrantyDate else null,
            notes = notes.trim(),
        )
    }
    val start = rememberSaveable { part().toString() }
    var askLeave by remember { mutableStateOf(false) }
    LaunchedEffect(part()) { onTyping(part()) }

    AlertDialog(
        // мимо окна или «Назад» с вписанным — спрашиваем; кнопка «Отмена» закрывает сразу
        onDismissRequest = { if (part().toString() != start && name.isNotBlank()) askLeave = true else onDismiss() },
        title = { Text(if (purchase) "Деталь" else if (onDelete == null) "Запчасть" else "Изменить запчасть") },
        text = {
            // отступ сверху — чтобы подпись первого поля не обрезалась
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it }, label = { Text("Название *") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                SuggestionList(name, nameSuggestions) { name = it }

                warranty(name)?.let { w ->
                    Card(colors = CardDefaults.cardColors(containerColor = com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.OK))) {
                        Column(Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.VerifiedUser, null, tint = com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK), modifier = Modifier.size(18.dp))
                                Text(" Прошлая ещё на гарантии", fontWeight = FontWeight.SemiBold, color = com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK))
                            }
                            Text(
                                "Куплена ${Fmt.date(w.recordDate)}" + (w.part.shop.ifBlank { null }?.let { " в «$it»" } ?: "") +
                                    ", гарантия до ${Fmt.date(w.part.warrantyUntil ?: 0)}. Можно заменить по гарантии.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            TextButton(onClick = {
                                price = "0"
                                if (shop.isBlank()) shop = w.part.shop
                                if (brand.isBlank()) brand = w.part.brand
                                if (number.isBlank()) number = w.part.partNumber
                                val mark = "Замена по гарантии (куплено ${Fmt.date(w.recordDate)})"
                                if (!notes.contains("по гарантии")) notes = (mark + "\n" + notes).trim()
                            }) { Text("Отметить: замена по гарантии") }
                        }
                    }
                }

                val prev = history(name)
                if (prev.isNotEmpty()) {
                    Text("Раньше покупали (нажмите, чтобы подставить):", style = MaterialTheme.typography.labelMedium)
                    prev.forEach { h ->
                        Text(
                            listOfNotNull(
                                Fmt.date(h.recordDate),
                                h.part.brand.ifBlank { null },
                                h.part.partNumber.ifBlank { null },
                                h.part.price?.let { Fmt.money(it, currency) },
                                h.part.shop.ifBlank { null },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                if (brand.isBlank()) brand = h.part.brand
                                if (number.isBlank()) number = h.part.partNumber
                                if (shop.isBlank()) shop = h.part.shop
                            },
                        )
                    }
                }
                val priceField: @Composable (Modifier) -> Unit = { m ->
                    OutlinedTextField(price, { price = it.decimalInput() }, label = { Text("Цена за всё") }, suffix = { Text(currency) }, singleLine = true, keyboardOptions = dec, modifier = m)
                }
                val qtyField: @Composable (Modifier) -> Unit = { m ->
                    OutlinedTextField(
                        qty, { qty = it.decimalInput() }, label = { Text(com.avtojournal.data.PartUnits.of(name).let { if (it == "шт.") "Сколько" else "Сколько, $it" }) },
                        singleLine = true, keyboardOptions = dec, modifier = m,
                    )
                }
                // крупный шрифт: подписи не помещаются рядом
                if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) { priceField(Modifier); qtyField(Modifier) }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { priceField(Modifier.weight(1f)); qtyField(Modifier.weight(1f)) }
                OutlinedTextField(brand, { brand = it }, label = { Text("Производитель") }, singleLine = true)
                SuggestionList(brand, brandSuggestions) { brand = it }
                OutlinedTextField(number, { number = it }, label = { Text("Артикул") }, singleLine = true)
                if (!purchase) PlaceField(
                    label = "Магазин", value = shop, kind = PlaceKind.SHOP, places = places, usage = usage,
                    onChange = { shop = it },
                )
                photos()
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { hasWarranty = !hasWarranty }) {
                    Checkbox(hasWarranty, { hasWarranty = it })
                    Text("Есть гарантия")
                }
                if (hasWarranty) {
                    Text("Гарантия до (напомню за 14 дней):", style = MaterialTheme.typography.labelMedium)
                    DateTimeRow(warrantyDate, { warrantyDate = it }, showTime = false)
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Заметки") })
                if (onDelete != null) {
                    TextButton(onClick = { askDelete = true }) { Text("Удалить запчасть", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(part()) }) { Text("Готово") }
            if (onMore != null) TextButton(enabled = name.isNotBlank(), onClick = { onMore(part()) }) { Text("Готово и ещё одну") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askLeave) com.avtojournal.ui.LeaveDialog(
        title = if (onDelete == null) "Добавить деталь?" else "Сохранить изменения?",
        what = listOfNotNull(name.trim(), parseDouble(price)?.let { Fmt.money(it, currency) }).joinToString(" · "), canSave = true,
        onSave = { askLeave = false; onSave(part()) }, onStay = { askLeave = false }, onDiscard = { askLeave = false; onDismiss() },
    )
    if (askDelete && onDelete != null) {
        ConfirmDialog(title = "Удалить запчасть?", text = "«$name» и её фото будут убраны из записи.", onConfirm = onDelete, onDismiss = { askDelete = false })
    }
}
