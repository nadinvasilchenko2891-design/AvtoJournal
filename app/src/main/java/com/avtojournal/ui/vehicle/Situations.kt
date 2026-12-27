package com.avtojournal.ui.vehicle

import com.avtojournal.ui.kit.softCard
import com.avtojournal.ui.tour.tourTarget
import android.content.Intent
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.avtojournal.ui.kit.OutlinedButton
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.avtojournal.data.Accident
import com.avtojournal.data.AccidentForm
import com.avtojournal.data.Border
import com.avtojournal.data.CarDocument
import com.avtojournal.data.CarRecord
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.DocState
import com.avtojournal.data.HistoryCheck
import com.avtojournal.data.Inspection
import com.avtojournal.data.RecordType
import com.avtojournal.data.Vehicle
import com.avtojournal.data.now
import com.avtojournal.ui.DateTimeRow
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.PhotoThumb
import kotlinx.coroutines.launch
import java.io.File

// ======================= 8. Осмотр перед дорогой =======================

@Composable
fun InspectionTab(records: List<CarRecord>, onSave: (checked: Int, problems: List<String>, comment: String, toComplaints: Boolean) -> Unit) {
    val ctx = LocalContext.current
    // ключ → true (норма) / false (проблема); без ключа — не проверено
    var marks by rememberSaveable { mutableStateOf(mapOf<String, Boolean>()) }
    var comment by rememberSaveable { mutableStateOf("") }
    var toComplaints by rememberSaveable { mutableStateOf(true) }
    val last = records.filter { it.type == RecordType.INSPECTION }.maxByOrNull { it.date }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
        Text(
            "Перед дальней дорогой обойдите машину — это 2–3 минуты. Отмечайте каждый пункт: «Норма» или «Проблема».",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (last != null) "Прошлый осмотр: ${Fmt.date(last.date)}" else "Осмотров ещё не было",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        LinearProgressIndicator(
            progress = { marks.size / Inspection.items.size.toFloat() },
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        )
        Text("Проверено ${marks.size} из ${Inspection.items.size}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.tourTarget("insp_top"))
        Inspection.items.forEach { item ->
            val m = marks[item.key]
            Column(
                Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(
                        when (m) {
                            false -> com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.OVERDUE)
                            true -> com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.OK)
                            null -> MaterialTheme.colorScheme.surfaceContainer
                        }
                    ).padding(12.dp)
            ) {
                Text(item.title, fontWeight = FontWeight.SemiBold)
                if (item.hint.isNotBlank()) Text(item.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    val okC = com.avtojournal.ui.StatusColors.solid(com.avtojournal.data.Health.OK)
                    val badC = com.avtojournal.ui.StatusColors.solid(com.avtojournal.data.Health.OVERDUE)
                    FilterChip(
                        selected = m == true, onClick = { marks = marks + (item.key to true) }, label = { Text("Норма") },
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(selectedContainerColor = okC, selectedLabelColor = Color.White),
                    )
                    FilterChip(
                        selected = m == false, onClick = { marks = marks + (item.key to false) }, label = { Text("Проблема") },
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(selectedContainerColor = badC, selectedLabelColor = Color.White),
                    )
                }
            }
        }
        OutlinedTextField(
            comment, { comment = it }, label = { Text("Что заметили (необязательно)") },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
        val problems = Inspection.items.filter { marks[it.key] == false }.map { it.title }
        if (problems.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().clickable { toComplaints = !toComplaints }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(toComplaints, { toComplaints = it })
                Text("Добавить замечания в жалобы мастеру")
            }
        }
        Button(
            enabled = marks.isNotEmpty(),
            onClick = {
                onSave(marks.size, problems, comment, toComplaints && problems.isNotEmpty())
                marks = emptyMap(); comment = ""
                Toast.makeText(ctx, "Осмотр сохранён в журнал", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) { Text("Сохранить осмотр") }
        Spacer(Modifier.height(24.dp))
    }
}

// ======================= 28. Помощник при ДТП =======================

private val AccidentSaver = listSaver<AccidentForm, String>(
    save = { listOf(it.where, it.what, it.otherName, it.otherPhone, it.otherPlate, it.otherCar, it.otherInsurer, it.otherPolicy, it.witnesses, it.police.toString(), it.europrotocol.toString()) },
    restore = { AccidentForm(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it[7], it[8], it[9].toBoolean(), it[10].toBoolean()) },
)

@Composable
fun AccidentTab(documents: List<CarDocument>, onSave: (AccidentForm, List<String>) -> Unit) {
    val container = LocalAppContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var f by rememberSaveable(stateSaver = AccidentSaver) { mutableStateOf(AccidentForm()) }
    var photos by rememberSaveable { mutableStateOf(listOf<String>()) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    var removePhoto by remember { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = cameraUri
        if (ok && u != null) scope.launch { container.photos.importFromUri(Uri.parse(u))?.let { photos = photos + it } }
    }
    // фото с места часто присылает второй водитель или свидетель
    var importing by remember { mutableStateOf(0) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        importing += uris.size
        scope.launch { uris.forEach { u -> container.photos.importFromUri(u)?.let { photos = photos + it }; importing-- } }
    }
    fun dial(n: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$n"))) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
        // ---- экстренные звонки ----
        Column(
            Modifier.fillMaxWidth().tourTarget("acc_sos").clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)
        ) {
            Text("Есть пострадавшие или опасность — сразу звоните", color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                listOf("112" to "Единый", "103" to "Скорая", "102" to "Полиция").forEach { (n, t) ->
                    Button(
                        onClick = { dial(n) }, modifier = Modifier.weight(1f).height(60.dp),
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(n, fontWeight = FontWeight.Bold)
                            Text(t, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // ---- шаги ----
        SitTitle("Что делать по порядку")
        Accident.steps.forEachIndexed { i, s ->
            Row(Modifier.padding(vertical = 4.dp)) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) { Text("${i + 1}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium) }
                Text(s, modifier = Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }

        // ---- фото ----
        SitTitle("Фото с места")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(modifier = Modifier.weight(1f).height(56.dp), onClick = {
                val u = container.photos.newCameraUri()
                cameraUri = u.toString()
                runCatching { camera.launch(u) }
            }) { Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp)); Text("  Снять") }
            OutlinedButton(modifier = Modifier.weight(1f).height(56.dp), onClick = {
                runCatching { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            }) { Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp)); Text("  Галерея") }
        }
        Text(
            if (importing > 0) "Загружаю фото…" else if (photos.isNotEmpty()) "Добавлено фото: ${photos.size}"
            else "Из галереи можно выбрать сразу несколько: например, фото от второго водителя.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
        )
        if (photos.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                photos.forEach { name -> PhotoThumb(container.photos.file(name), 72.dp, onRemove = { removePhoto = name }) }
            }
        }

        // ---- свой полис ----
        val own = Accident.ownPolicies(documents)
        SitTitle("Ваша страховка")
        if (own.isEmpty()) {
            Text("В «Документах» нет полиса. Добавьте его заранее — тогда номер будет под рукой.", style = MaterialTheme.typography.bodySmall)
        } else own.forEach { d ->
            Text(
                buildString {
                    append(d.title.ifBlank { d.type })
                    if (d.number.isNotBlank()) append(" № ${d.number}")
                    d.expiryDate?.let { append(", до ${Fmt.date(it)}") }
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        // ---- данные второго участника ----
        SitTitle("Второй участник")
        SitField("Имя водителя", f.otherName) { f = f.copy(otherName = it) }
        SitField("Телефон", f.otherPhone, KeyboardType.Phone) { f = f.copy(otherPhone = it) }
        SitField("Номер машины", f.otherPlate) { f = f.copy(otherPlate = it) }
        SitField("Марка, модель, цвет", f.otherCar) { f = f.copy(otherCar = it) }
        SitField("Его страховая", f.otherInsurer) { f = f.copy(otherInsurer = it) }
        SitField("Номер его полиса", f.otherPolicy) { f = f.copy(otherPolicy = it) }
        SitTitle("Обстоятельства")
        SitField("Где (адрес, перекрёсток)", f.where) { f = f.copy(where = it) }
        SitField("Что случилось", f.what, single = false) { f = f.copy(what = it) }
        SitField("Свидетели (имя, телефон)", f.witnesses) { f = f.copy(witnesses = it) }

        // ---- европротокол ----
        SitTitle("Европротокол — без полиции")
        Text("Можно, только если всё это правда:", style = MaterialTheme.typography.bodyMedium)
        Accident.europrotocolRules.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        Text(Accident.europrotocolHow, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.fillMaxWidth().clickable { f = f.copy(europrotocol = !f.europrotocol) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(f.europrotocol, { f = f.copy(europrotocol = it) }); Text("Оформили европротокол")
        }
        Row(Modifier.fillMaxWidth().clickable { f = f.copy(police = !f.police) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(f.police, { f = f.copy(police = it) }); Text("Вызвали полицию")
        }

        Button(
            onClick = {
                onSave(f, photos)
                f = AccidentForm(); photos = emptyList()
                Toast.makeText(ctx, "ДТП записано в журнал", Toast.LENGTH_SHORT).show()
            },
            enabled = importing == 0 && (photos.isNotEmpty() || f != AccidentForm()),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) { Text("Сохранить в журнал") }
        Text(
            "Запись сохранится с фото — потом её можно открыть и дописать, а ремонт после ДТП добавить отдельной записью.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 24.dp),
        )
    }
    removePhoto?.let { name ->
        AlertDialog(
            onDismissRequest = { removePhoto = null },
            title = { Text("Удалить фото?") },
            confirmButton = { TextButton(onClick = { photos = photos - name; container.photos.delete(name); removePhoto = null }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { removePhoto = null }) { Text("Отмена") } },
        )
    }
}

// ======================= 29. Подготовка к границе =======================

@Composable
fun BorderTab(vehicleId: String, documents: List<CarDocument>, onAddDocument: () -> Unit, onInspection: () -> Unit) {
    val settings = LocalAppContainer.current.settings
    val saved = remember(vehicleId) { Border.parse(settings.borderState(vehicleId)) }
    var until by rememberSaveable { mutableStateOf(saved.first ?: (now() + 7 * DAY_MS)) }
    var checked by rememberSaveable { mutableStateOf(saved.second.toList()) }
    fun persist() = settings.setBorderState(vehicleId, Border.format(until, checked.toSet()))
    val status = remember(documents, until) { Border.status(documents, until) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Соберите всё до выезда. Документы, которые есть в разделе «Документы», проверяются по срокам сами.", style = MaterialTheme.typography.bodyMedium)
        Text("Вернусь не позже:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
        DateTimeRow(until, { until = it; persist() }, showTime = false)
        val done = checked.size
        LinearProgressIndicator(progress = { done / Border.items.size.toFloat() }, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
        Text("Готово $done из ${Border.items.size}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.tourTarget("border_top"))

        status.forEach { st ->
            val key = st.item.key
            val on = key in checked
            Row(
                Modifier.padding(top = 8.dp).fillMaxWidth().softCard()
                    .clickable { checked = if (on) checked - key else checked + key; persist() }
                    .padding(end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(on, { checked = if (on) checked - key else checked + key; persist() })
                Column(Modifier.weight(1f)) {
                    Text(st.item.title, fontWeight = FontWeight.SemiBold)
                    if (st.item.hint.isNotBlank()) Text(st.item.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val (txt, color) = when (st.state) {
                        DocState.OK -> (st.expiry?.let { "действует до ${Fmt.date(it)}" } ?: "есть в «Документах»") to Color(0xFF2E7D32)
                        DocState.EXPIRES -> "закончится ${Fmt.date(st.expiry!!)} — до возвращения!" to Color(0xFFE65100)
                        DocState.EXPIRED -> "просрочен с ${Fmt.date(st.expiry!!)}" to MaterialTheme.colorScheme.error
                        DocState.MISSING -> "нет в «Документах» — срок не проверить" to MaterialTheme.colorScheme.onSurfaceVariant
                        DocState.NONE -> "" to Color.Unspecified
                    }
                    if (txt.isNotEmpty()) Text(txt, color = color, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    if (key == "inspection") TextButton(onClick = onInspection) { Text("Открыть осмотр") }
                }
            }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onAddDocument) { Text("Добавить документ") }
            TextButton(onClick = { checked = emptyList(); persist() }) { Text("Снять отметки") }
        }
        Text(
            "Правила въезда меняются — перед поездкой проверьте требования страны на сайте её пограничной службы.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
    }
}

// ======================= 9 + 30. Передать историю =======================

@Composable
fun TransferDialog(vehicle: Vehicle, records: List<CarRecord>, onDismiss: () -> Unit) {
    val c = LocalAppContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var withDocs by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val code = remember(records) { HistoryCheck.code(records) }
    val fileName = "АвтоЖурнал_${vehicle.name.replace(Regex("[^\\p{L}\\p{N}]+"), "_")}.zip"

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    ctx.contentResolver.openOutputStream(uri)?.use { c.backup.exportVehicle(vehicle.id, withDocs, it) }
                    onDismiss()
                } catch (e: Exception) { error = "Ошибка: ${e.message}" } finally { busy = false }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Передать историю", modifier = Modifier.weight(1f))
                IconButton(onClick = { if (!busy) onDismiss() }) { Icon(Icons.Filled.Close, "Закрыть") }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Для нового владельца: файл со всей историей этой машины — записи, фото, запчасти, регламент, шины. " +
                        "Он установит АвтоЖурнал и откроет файл: Настройки → «Загрузить из файла» → «Объединить».",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(Modifier.fillMaxWidth().clickable { withDocs = !withDocs }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(withDocs, { withDocs = it })
                    Text("Добавить документы (полисы, номера, фото)")
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(10.dp)) {
                    Text("Код истории: $code", fontWeight = FontWeight.Bold)
                    Text(
                        "Этот же код напечатан в PDF-отчёте. Покупатель откроет файл у себя и увидит тот же код в своём отчёте — значит, записи не меняли.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                        val file = File(dir, fileName)
                        file.outputStream().use { c.backup.exportVehicle(vehicle.id, withDocs, it) }
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(send, "Передать историю"))
                        onDismiss()
                    } catch (e: Exception) { error = "Ошибка: ${e.message}" } finally { busy = false }
                }
            }) { Text("Поделиться") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { saveLauncher.launch(fileName) }) { Text("Сохранить") } },
    )
}

// ---------- мелочи ----------

@Composable
private fun SitTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
}

@Composable
private fun SitField(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, single: Boolean = true, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = single,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
    )
}
