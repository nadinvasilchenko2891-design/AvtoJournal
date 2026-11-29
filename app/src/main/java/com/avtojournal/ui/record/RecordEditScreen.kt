package com.avtojournal.ui.record

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.avtojournal.data.Part
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.RecordType
import com.avtojournal.data.now
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.PhotoThumb
import com.avtojournal.ui.PhotoViewerDialog
import com.avtojournal.ui.SectionTitle
import com.avtojournal.ui.appViewModel
import com.avtojournal.ui.asInput
import com.avtojournal.ui.icon
import com.avtojournal.ui.parseDouble

/** Быстрые подсказки названий по типу записи. */
private val suggestions = mapOf(
    RecordType.REPAIR to listOf("Замена колодок", "Ремонт подвески", "Замена ремня ГРМ", "Ремонт двигателя", "Электрика"),
    RecordType.SERVICE to listOf("Замена масла и фильтров", "ТО", "Замена воздушного фильтра", "Замена антифриза", "Развал-схождение"),
    RecordType.PARTS to listOf("Масло", "Фильтры", "Аккумулятор", "Свечи", "Щётки стеклоочистителя"),
    RecordType.FUEL to listOf("А-95", "А-92", "Дизель", "Газ"),
    RecordType.TIRES to listOf("Сезонная смена шин", "Новые шины", "Балансировка", "Ремонт прокола"),
    RecordType.INSURANCE to listOf("ОСАГО", "КАСКО", "Зелёная карта"),
)

/** Типы записей, где бывают запчасти и работы по регламенту. */
private val serviceTypes = setOf(RecordType.REPAIR, RecordType.SERVICE, RecordType.PARTS, RecordType.TIRES, RecordType.OTHER)

private fun String.decimalInput() = filter { c -> c.isDigit() || c == '.' || c == ',' }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecordEditScreen(
    vehicleId: String,
    recordId: String?,
    copyFromId: String?,
    onDone: () -> Unit,
    onRepeat: (String) -> Unit,
) {
    val container = LocalAppContainer.current
    val vm = appViewModel { RecordEditViewModel(it.repository, it.photos, vehicleId, recordId, copyFromId) }
    val f = vm.form
    val currency = container.settings.currency.value
    val unit = container.settings.distanceUnit.value
    val vehicle = vm.vehicle

    var confirmDelete by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var editPart by remember { mutableStateOf<Part?>(null) }

    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) vm.addPhotos(listOf(Uri.parse(u)))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) vm.addPhotos(uris)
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
                    if (recordId != null) {
                        IconButton(onClick = { onRepeat(recordId) }) { Icon(Icons.Filled.ContentCopy, "Повторить") }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Удалить") }
                    }
                    TextButton(onClick = { vm.save(onDone) }, enabled = vm.canSave) {
                        Icon(Icons.Filled.Check, null)
                        Text(" Сохранить")
                    }
                },
            )
        },
    ) { padding ->
        if (!vm.loaded) return@Scaffold
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            SectionTitle("Тип")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RecordType.entries.forEach { t ->
                    FilterChip(
                        selected = f.type == t,
                        onClick = { vm.form = f.copy(type = t) },
                        label = { Text(t.title) },
                        leadingIcon = { Icon(t.icon, null, Modifier.size(18.dp)) },
                    )
                }
            }

            SectionTitle("Что сделано")
            OutlinedTextField(
                value = f.title, onValueChange = { vm.form = f.copy(title = it) },
                label = { Text("Название работ / покупки") }, placeholder = { Text(f.type.title) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            suggestions[f.type]?.let { list ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    list.forEach { s ->
                        FilterChip(selected = f.title == s, onClick = { vm.form = f.copy(title = s) }, label = { Text(s) })
                    }
                }
            }
            // История цен на такую же работу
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
                                "${Fmt.date(r.date)} — ${Fmt.money(r.cost, currency)}" +
                                    (if (r.place.isNotBlank()) " (${r.place})" else ""),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            SectionTitle("Когда")
            DateTimeRow(f.date, { vm.form = f.copy(date = it) })

            SectionTitle("Стоимость и пробег")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = f.cost, onValueChange = { vm.form = f.copy(cost = it.decimalInput()) },
                    label = { Text("Стоимость") }, suffix = { Text(currency) },
                    singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = f.odometer, onValueChange = { vm.form = f.copy(odometer = it.filter(Char::isDigit)) },
                    label = { Text("Пробег") }, suffix = { Text(unit) },
                    singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }

            if (f.type == RecordType.FUEL) {
                if (vehicle != null && vehicle.isBiFuel) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        listOf(0, 1).forEach { k ->
                            FilterChip(
                                selected = f.fuelKind == k,
                                onClick = { vm.form = f.copy(fuelKind = k) },
                                label = { Text(vehicle.fuelName(k)) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = f.liters, onValueChange = { vm.form = f.copy(liters = it.decimalInput()) },
                    label = { Text("Литры") }, suffix = { Text("л") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { vm.form = f.copy(fullTank = !f.fullTank) },
                ) {
                    Checkbox(checked = f.fullTank, onCheckedChange = { vm.form = f.copy(fullTank = it) })
                    Text("Заправил до полного бака")
                }
                val liters = parseDouble(f.liters)
                val cost = parseDouble(f.cost)
                val info = ArrayList<String>()
                if (liters != null && liters > 0 && cost != null) info += "Цена за литр: ${Fmt.money2(cost / liters, currency)}"
                vm.lastFuelPrice()?.let { info += "в прошлый раз ${Fmt.money2(it, currency)}" }
                if (info.isNotEmpty()) {
                    Text(info.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Отмечайте «полный бак» и указывайте пробег — так считается точный расход л/100 км.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = f.place, onValueChange = { vm.form = f.copy(place = it) },
                label = { Text(if (f.type == RecordType.FUEL) "АЗС" else "СТО / магазин") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )

            // ---------- Регламент ----------
            val itemsToShow = vm.maintenanceItems.filter { it.enabled || it.id in vm.doneItems }
            if (f.type in serviceTypes && itemsToShow.isNotEmpty()) {
                SectionTitle("Выполнено по регламенту")
                Text(
                    "Отметьте — и следующий срок для этих работ посчитается от этой записи.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsToShow.forEach { item ->
                        FilterChip(
                            selected = item.id in vm.doneItems,
                            onClick = { vm.toggleItem(item.id) },
                            label = { Text(item.title) },
                        )
                    }
                }
            }

            // ---------- Запчасти ----------
            if (f.type in serviceTypes) {
                SectionTitle("Запчасти")
                vm.parts.forEach { p ->
                    PartRow(p, currency) { editPart = p }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { editPart = Part(recordId = vm.id, name = "") }) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        Text("  Запчасть")
                    }
                    val total = vm.partsTotal
                    if (total > 0 && parseDouble(f.cost) == null) {
                        TextButton(onClick = { vm.form = f.copy(cost = total.asInput()) }) {
                            Text("В стоимость: ${Fmt.money(total, currency)}")
                        }
                    } else if (total > 0) {
                        Text("  Итого: ${Fmt.money(total, currency)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            SectionTitle("Фотографии (чеки, детали, заказ-наряд)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val u = container.photos.newCameraUri()
                    cameraUri = u.toString()
                    camera.launch(u)
                }) {
                    Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp))
                    Text("  Камера")
                }
                OutlinedButton(onClick = {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                    Text("  Галерея")
                }
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                vm.photos.forEachIndexed { i, p ->
                    PhotoThumb(vm.file(p), 100.dp, onClick = { viewerIndex = i }, onRemove = { vm.removePhoto(p) })
                }
                repeat(vm.importing) {
                    Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }

            SectionTitle("Заметки")
            OutlinedTextField(
                value = f.notes, onValueChange = { vm.form = f.copy(notes = it) },
                label = { Text("Подробности, гарантия, что сказал мастер…") },
                minLines = 3, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(40.dp))
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Удалить запись?",
            text = "Запись, её запчасти и фотографии будут удалены.",
            onConfirm = { vm.delete(onDone) },
            onDismiss = { confirmDelete = false },
        )
    }
    viewerIndex?.let { idx ->
        PhotoViewerDialog(vm.photos.map { vm.file(it) }, idx) { viewerIndex = null }
    }
    editPart?.let { p ->
        val exists = vm.parts.any { it.id == p.id }
        PartDialog(
            initial = p,
            currency = currency,
            shops = vm.knownShops(),
            history = { vm.partPriceHistory(it) },
            onSave = { vm.savePart(it); editPart = null },
            onDelete = if (exists) ({ vm.removePart(p); editPart = null }) else null,
            onDismiss = { editPart = null },
        )
    }
}

@Composable
private fun PartRow(p: Part, currency: String, onClick: () -> Unit) {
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PartDialog(
    initial: Part,
    currency: String,
    shops: List<String>,
    history: (String) -> List<PartWithRecord>,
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
    var warranty by remember { mutableStateOf(initial.warrantyUntil ?: (now() + 365L * 24 * 3600 * 1000)) }
    var notes by remember { mutableStateOf(initial.notes) }
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onDelete == null) "Запчасть" else "Изменить запчасть") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it }, label = { Text("Название *") }, placeholder = { Text("Колодки передние") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                val prev = history(name)
                if (prev.isNotEmpty()) {
                    Text("Раньше покупали (нажмите, чтобы подставить):", style = MaterialTheme.typography.labelMedium)
                    prev.forEach { h ->
                        Text(
                            listOfNotNull(
                                Fmt.date(h.recordDate),
                                h.part.brand.ifBlank { null },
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
                OutlinedTextField(number, { number = it }, label = { Text("Артикул") }, singleLine = true)
                OutlinedTextField(shop, { shop = it }, label = { Text("Магазин") }, singleLine = true)
                if (shops.isNotEmpty() && shop.isBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        shops.forEach { s -> FilterChip(selected = false, onClick = { shop = s }, label = { Text(s) }) }
                    }
                }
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(hasWarranty, { hasWarranty = it })
                    Text("Есть гарантия")
                }
                if (hasWarranty) {
                    Text("Гарантия до:", style = MaterialTheme.typography.labelMedium)
                    DateTimeRow(warranty, { warranty = it }, showTime = false)
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Заметки") })
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Удалить запчасть", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(
                    initial.copy(
                        name = name.trim(), brand = brand.trim(), partNumber = number.trim(), shop = shop.trim(),
                        price = parseDouble(price), quantity = parseDouble(qty),
                        warrantyUntil = if (hasWarranty) warranty else null,
                        notes = notes.trim(),
                    )
                )
            }) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
