package com.avtojournal.ui.record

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
import androidx.compose.material.icons.filled.Mic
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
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
    voiceText: String? = null,
    initialScan: String? = null,
    onDone: () -> Unit,
    onRepeat: (String) -> Unit,
    onTank: () -> Unit = {},
) {
    val container = LocalAppContainer.current
    val ctx = LocalContext.current
    val vm = appViewModel { RecordEditViewModel(it.repository, it.photos, it.files, it.settings, vehicleId, recordId, copyFromId, initialType, voiceText) }
    // ---- голос и фото ----
    val hi = androidx.compose.ui.graphics.Color(0xFFFFF6D6)
    val hiColors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(unfocusedContainerColor = hi, focusedContainerColor = hi)
    val defColors = androidx.compose.material3.OutlinedTextFieldDefaults.colors()
    fun fieldColors(key: String) = if (key in vm.filled) hiColors else defColors
    val voice = com.avtojournal.input.rememberVoiceInput { vm.applyVoice(it) }
    var scanKind by rememberSaveable { mutableStateOf<String?>(null) }
    var scanUri by rememberSaveable { mutableStateOf<String?>(null) }
    val scanCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = scanUri; val k = scanKind
        if (ok && u != null && k != null) vm.applyScan(Uri.parse(u), k, ctx) { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
    }
    fun scan(kind: String) {
        val u = container.photos.newCameraUri()
        scanUri = u.toString(); scanKind = kind
        runCatching { scanCamera.launch(u) }
    }
    var scanStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm.loaded) {
        if (vm.loaded && initialScan != null && !scanStarted) { scanStarted = true; scan(initialScan) }
    }
    val f = vm.form
    val main = container.settings.currency.value
    val unit = container.settings.distanceUnit.value
    val foreignList = container.settings.foreignCurrencies.value
    val vehicle = vm.vehicle
    val cur = if (f.currency.isBlank()) main else container.settings.symbolOf(f.currency)

    var confirmDelete by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var editPart by remember { mutableStateOf<Part?>(null) }
    var editCode by remember { mutableStateOf<CodeDraft?>(null) }
    var editFile by remember { mutableStateOf<com.avtojournal.data.Attachment?>(null) }
    var removePhoto by remember { mutableStateOf<com.avtojournal.data.Photo?>(null) }
    var currencyMenu by remember { mutableStateOf(false) }

    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) vm.addPhotos(listOf(Uri.parse(u)))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) vm.addPhotos(uris)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.addFiles(uris)
    }
    LaunchedEffect(vm.justAdded) { vm.justAdded?.let { editFile = it; vm.justAdded = null } }

    var issues by remember { mutableStateOf<List<com.avtojournal.data.CheckIssue>>(emptyList()) }
    var report by remember { mutableStateOf<com.avtojournal.data.FillReport?>(null) }

    fun finish(r: com.avtojournal.data.FillReport?) {
        if (r != null) report = r else onDone()
    }

    fun trySave() {
        val found = vm.checks()
        if (found.isEmpty()) vm.save(::finish) else issues = found
    }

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
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    IconButton(onClick = voice) { Icon(Icons.Filled.Mic, "Сказать голосом") }
                    if (recordId != null) {
                        IconButton(onClick = { onRepeat(recordId) }) { Icon(Icons.Filled.ContentCopy, "Повторить") }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Удалить") }
                    }
                },
            )
        },
        bottomBar = { com.avtojournal.ui.SaveBar("Сохранить запись", vm.canSave) { trySave() } },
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
            vm.heard?.let { h ->
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(12.dp)
                ) {
                    Icon(Icons.Filled.Mic, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(start = 10.dp)) {
                        Text("Вы сказали:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("«$h»", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (vm.filled.isEmpty()) "Ничего не удалось разобрать — заполните поля вручную."
                            else "Жёлтым — заполнено из речи. Проверьте и сохраните; непонятое осталось пустым.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            // ---------- Тип: одна строка с прокруткой ----------
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RecordType.entries.filter { it != RecordType.INSPECTION || f.type == it }.forEach { t ->
                    FilterChip(
                        selected = f.type == t,
                        onClick = { vm.form = vm.form.copy(type = t) },
                        label = { Text(t.title) },
                        leadingIcon = { Icon(t.icon, null, Modifier.size(18.dp)) },
                    )
                }
            }

            Column(Modifier.padding(horizontal = 16.dp)) {
                // ---------- Сумма и пробег — сразу наверху ----------
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = f.amount, onValueChange = { vm.form = vm.form.copy(amount = it.decimalInput()) },
                        label = { Text(if (hasParts) "Работа" else "Сумма") }, suffix = { Text(cur) },
                        colors = fieldColors("amount"),
                        singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Box {
                        OutlinedButton(
                            onClick = { currencyMenu = true },
                            modifier = Modifier.semantics { contentDescription = "Валюта" },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("$cur ▾") }
                        DropdownMenu(expanded = currencyMenu, onDismissRequest = { currencyMenu = false }) {
                            DropdownMenuItem(text = { Text("$main — основная") }, onClick = { vm.setCurrency(""); currencyMenu = false })
                            foreignList.forEach { c ->
                                DropdownMenuItem(text = { Text("${c.symbol} (${c.code})") }, onClick = { vm.setCurrency(c.code); currencyMenu = false })
                            }
                        }
                    }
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
                val odo = parseInt(f.odometer)
                val tooLow = vm.isNew && odo != null && vm.lastOdometer > 0 && odo < vm.lastOdometer
                val untouched = vm.prefilledOdometer != null && f.odometer == vm.prefilledOdometer
                OutlinedTextField(
                    value = f.odometer, onValueChange = { vm.form = vm.form.copy(odometer = it.filter(Char::isDigit)) },
                    label = { Text("Пробег") }, suffix = { Text(unit) },
                    colors = fieldColors("odometer"),
                    trailingIcon = { IconButton(onClick = { scan("odometer") }) { Icon(Icons.Filled.CameraAlt, "Пробег по фото") } },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = tooLow,
                    supportingText = {
                        when {
                            tooLow -> Text("Меньше последнего известного (${Fmt.number(vm.lastOdometer)} $unit) — проверьте")
                            untouched && isFuel -> Text("Подставлен примерный пробег. Для точного расхода впишите пробег с приборки")
                            untouched -> Text("Подставлен примерный пробег (последний ${Fmt.number(vm.lastOdometer)}) — поправьте, если нужно")
                        }
                    },
                )
                DateTimeRow(f.date, { vm.form = vm.form.copy(date = it) })

                // ---------- Что сделано ----------
                SectionTitle("Что сделано")
                OutlinedTextField(
                    value = f.title, onValueChange = { vm.form = vm.form.copy(title = it) },
                    label = { Text("Название работ / покупки") }, placeholder = { Text(f.type.title) },
                    colors = fieldColors("title"),
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                suggestions[f.type]?.let { list ->
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        list.forEach { s -> FilterChip(selected = f.title == s, onClick = { vm.form = vm.form.copy(title = s) }, label = { Text(s) }) }
                    }
                }
                val prev = vm.priceHistory()
                if (prev.isNotEmpty()) {
                    Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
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

                // ---------- Заправка ----------
                if (isFuel) {
                    if (vehicle != null && vehicle.isBiFuel) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            listOf(0, 1).forEach { k ->
                                FilterChip(selected = f.fuelKind == k, onClick = { vm.form = vm.form.copy(fuelKind = k) }, label = { Text(vehicle.fuelName(k)) })
                            }
                        }
                    }
                    OutlinedTextField(
                        value = f.liters, onValueChange = { vm.form = vm.form.copy(liters = it.decimalInput()) },
                        label = { Text("Литры") }, suffix = { Text("л") },
                        colors = fieldColors("liters"),
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.form = vm.form.copy(fullTank = !vm.form.fullTank) }) {
                        Checkbox(checked = f.fullTank, onCheckedChange = { vm.form = vm.form.copy(fullTank = it) })
                        Text("Заправил до полного бака")
                    }
                    if (vehicle != null && vehicle.tankVolume == null) {
                        TextButton(onClick = onTank) { Text("+ Укажите объём бака — посчитаю запас хода") }
                    }
                    TextButton(onClick = { scan("fuel") }) {
                        Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp)); Text("  Колонка или чек — по фото")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.form = vm.form.copy(missedPrevious = !vm.form.missedPrevious) }) {
                        Checkbox(checked = f.missedPrevious, onCheckedChange = { vm.form = vm.form.copy(missedPrevious = it) })
                        Column {
                            Text("Пропустил прошлую заправку")
                            Text("расход за этот участок не посчитается", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val liters = parseDouble(f.liters)
                    val cost = parseDouble(f.amount)
                    val info = ArrayList<String>()
                    if (liters != null && liters > 0 && cost != null) info += "Цена за литр: ${Fmt.money2(cost / liters, cur)}"
                    vm.lastFuelPrice()?.let { info += "в прошлый раз ${Fmt.money2(it, main)}" }
                    if (info.isNotEmpty()) Text(info.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }

                if (f.type == RecordType.OIL) {
                    OutlinedTextField(
                        value = f.liters, onValueChange = { vm.form = vm.form.copy(liters = it.decimalInput()) },
                        label = { Text("Долито масла") }, suffix = { Text("л") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }

                // ---------- Место ----------
                val kind = Places.kindFor(f.type)
                PlaceField(
                    label = if (isFuel) "АЗС" else if (f.type == RecordType.PARTS) "Магазин" else "СТО / мастер",
                    value = f.place, kind = kind, places = vm.places, usage = vm.placeUsage,
                    onChange = { vm.form = vm.form.copy(place = it) },
                    modifier = Modifier.padding(top = 8.dp),
                    highlight = "place" in vm.filled,
                )
                // ---------- Способ оплаты ----------
                val pays = container.settings.payMethods.value
                if (pays.isNotEmpty()) {
                    FlowRow(
                        Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center,
                    ) {
                        Text("Оплата:", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
                        pays.forEach { m ->
                            FilterChip(
                                selected = f.paymentMethod == m,
                                onClick = { vm.form = vm.form.copy(paymentMethod = m) },
                                label = { Text(m) },
                            )
                        }
                        if (f.paymentMethod.isNotBlank()) {
                            TextButton(onClick = { vm.form = vm.form.copy(paymentMethod = "") }) { Text("Сбросить") }
                        }
                    }
                }

                // ---------- Диагностика ----------
                if (f.type == RecordType.DIAG) {
                    SectionTitle("Диагностика")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            f.diagSystem, { vm.form = vm.form.copy(diagSystem = it) }, label = { Text("Что сканировали") },
                            placeholder = { Text("Двигатель") }, singleLine = true, modifier = Modifier.weight(1f),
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
                        Text("Коды ошибок", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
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

                // ---------- Жалобы к мастеру ----------
                if (f.type in serviceTypes && vm.complaints.isNotEmpty()) {
                    SectionTitle("Решает жалобы")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        vm.complaints.forEach { c ->
                            FilterChip(selected = c.id in vm.resolved, onClick = { vm.toggleComplaint(c.id) }, label = { Text(c.text) })
                        }
                    }
                }

                // ---------- Регламент ----------
                val itemsToShow = vm.maintenanceItems.filter { (it.enabled && !(it.oneTime && it.done)) || it.id in vm.doneItems }
                if (f.type in serviceTypes && itemsToShow.isNotEmpty()) {
                    SectionTitle("Выполнено по регламенту")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsToShow.forEach { item ->
                            FilterChip(selected = item.id in vm.doneItems, onClick = { vm.toggleItem(item.id) }, label = { Text(item.title) })
                        }
                    }
                }

                // ---------- Запчасти и итог ----------
                if (f.type in serviceTypes) {
                    SectionTitle("Запчасти")
                    vm.parts.forEach { p -> PartRow(p, cur, p.id in vm.draftParts) { editPart = p } }
                    OutlinedButton(onClick = { editPart = Part(recordId = vm.id, name = "") }) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        Text("  Запчасть")
                    }
                    if (hasParts) {
                        TotalCard(parseDouble(f.amount) ?: 0.0, vm.partsTotal, vm.total, cur)
                    }
                }

                // ---------- Фото и файлы ----------
                SectionTitle("Фото и файлы (чеки, заказ-наряд, логи сканера)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    OutlinedButton(onClick = {
                        val u = container.photos.newCameraUri()
                        cameraUri = u.toString()
                        camera.launch(u)
                    }) { Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp)); Text(" Камера") }
                    OutlinedButton(onClick = {
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp)); Text(" Галерея") }
                    OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Filled.AttachFile, null, Modifier.size(18.dp)); Text(" Файл")
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.photos.forEachIndexed { i, p ->
                        PhotoThumb(vm.file(p), 100.dp, onClick = { viewerIndex = i }, onRemove = { removePhoto = p })
                    }
                    repeat(vm.importing) {
                        Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
                vm.attachments.forEach { a ->
                    AttachmentRow(a, onClick = { editFile = a }, onOpen = { openAttachment(ctx, vm.files, a) })
                }

                SectionTitle("Заметки")
                OutlinedTextField(
                    value = f.notes, onValueChange = { vm.form = vm.form.copy(notes = it) },
                    label = { Text("Подробности, гарантия, что сказал мастер…") },
                    minLines = 3, modifier = Modifier.fillMaxWidth(),
                )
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
    report?.let { r -> FillReportDialog(r, main, unit) { report = null; onDone() } }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Удалить запись?",
            text = "Запись, её запчасти, фото и файлы будут удалены.",
            onConfirm = { vm.delete(onDone) },
            onDismiss = { confirmDelete = false },
        )
    }
    removePhoto?.let { p ->
        ConfirmDialog(title = "Удалить фото?", text = "Фото будет убрано из записи.", onConfirm = { vm.removePhoto(p) }, onDismiss = { removePhoto = null })
    }
    viewerIndex?.let { idx -> PhotoViewerDialog(vm.photos.map { vm.file(it) }, idx) { viewerIndex = null } }
    editPart?.let { p ->
        val exists = vm.parts.any { it.id == p.id }
        PartDialog(
            initial = p,
            currency = cur,
            places = vm.places,
            usage = vm.placeUsage,
            nameSuggestions = vm.partNameSuggestions(),
            brandSuggestions = vm.brandSuggestions(),
            history = { vm.partPriceHistory(it) },
            warranty = { vm.warrantyFor(it) },
            onSave = { vm.savePart(it); editPart = null },
            onDelete = if (exists) ({ vm.removePart(p); editPart = null }) else null,
            onDismiss = { editPart = null },
        )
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
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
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
private fun PartRow(p: Part, currency: String, draft: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
        Row {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            val price = p.price
            if (price != null) Text(Fmt.money(price, currency))
        }
        val line = listOfNotNull(
            p.brand.ifBlank { null },
            p.partNumber.ifBlank { null }?.let { "арт. $it" },
            p.quantity?.let { "${Fmt.decimal(it)} шт." },
            p.shop.ifBlank { null },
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
    onSave: (Part) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var brand by remember { mutableStateOf(initial.brand) }
    var number by remember { mutableStateOf(initial.partNumber) }
    var shop by remember { mutableStateOf(initial.shop) }
    var price by remember { mutableStateOf(initial.price?.asInput().orEmpty()) }
    var qty by remember { mutableStateOf(initial.quantity?.asInput().orEmpty()) }
    var hasWarranty by remember { mutableStateOf(initial.warrantyUntil != null) }
    var warrantyDate by remember { mutableStateOf(initial.warrantyUntil ?: (now() + 365L * 24 * 3600 * 1000)) }
    var notes by remember { mutableStateOf(initial.notes) }
    var askDelete by remember { mutableStateOf(false) }
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onDelete == null) "Запчасть" else "Изменить запчасть") },
        text = {
            // отступ сверху — чтобы подпись первого поля не обрезалась
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it }, label = { Text("Название *") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                SuggestionList(name, nameSuggestions) { name = it }

                warranty(name)?.let { w ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE7F6EA))) {
                        Column(Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.VerifiedUser, null, tint = Color(0xFF1B5E20), modifier = Modifier.size(18.dp))
                                Text(" Прошлая ещё на гарантии", fontWeight = FontWeight.SemiBold, color = Color(0xFF1B5E20))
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
                OutlinedTextField(brand, { brand = it }, label = { Text("Производитель") }, singleLine = true)
                SuggestionList(brand, brandSuggestions) { brand = it }
                OutlinedTextField(number, { number = it }, label = { Text("Артикул") }, singleLine = true)
                com.avtojournal.ui.PartSearchButton(name, brand, number)
                PlaceField(
                    label = "Магазин", value = shop, kind = PlaceKind.SHOP, places = places, usage = usage,
                    onChange = { shop = it },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        price, { price = it.decimalInput() },
                        label = { Text("Цена") }, suffix = { Text(currency) }, singleLine = true, keyboardOptions = dec,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        qty, { qty = it.decimalInput() },
                        label = { Text("Кол-во") }, singleLine = true, keyboardOptions = dec,
                        modifier = Modifier.weight(0.6f),
                    )
                }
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
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(
                    initial.copy(
                        name = name.trim(), brand = brand.trim(), partNumber = number.trim(), shop = shop.trim(),
                        price = parseDouble(price), quantity = parseDouble(qty),
                        warrantyUntil = if (hasWarranty) warrantyDate else null,
                        notes = notes.trim(),
                    )
                )
            }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askDelete && onDelete != null) {
        ConfirmDialog(title = "Удалить запчасть?", text = "«$name» будет убрана из записи.", onConfirm = onDelete, onDismiss = { askDelete = false })
    }
}
