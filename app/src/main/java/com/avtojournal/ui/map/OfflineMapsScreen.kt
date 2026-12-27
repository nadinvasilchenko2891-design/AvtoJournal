package com.avtojournal.ui.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtojournal.data.DEFAULT_MAP_LAT
import com.avtojournal.data.DEFAULT_MAP_LON
import com.avtojournal.data.Health
import com.avtojournal.data.MapCities
import com.avtojournal.data.MapCity
import com.avtojournal.data.MapLogic
import com.avtojournal.data.SavedCity
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.IconTile
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.SectionTitle
import com.avtojournal.ui.StatusColors
import com.avtojournal.ui.kit.OutlinedTextField
import com.avtojournal.ui.kit.TextButton
import com.avtojournal.ui.kit.softCard
import com.avtojournal.ui.nameStyle
import com.avtojournal.ui.vehicle.AddRowButton
import com.avtojournal.ui.vehicle.EmptyHint
import kotlin.math.roundToInt

private val MapBlue = Color(0xFF2563EB)

private fun mb(bytes: Long) = "${(bytes / 1_000_000.0).roundToInt().coerceAtLeast(1)} МБ"

/** «Карты в телефоне» (V36, экран 4): скачанные города, докачать, обновить, удалить. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsScreen(pickNow: Boolean, onBack: () -> Unit) {
    val offline = LocalAppContainer.current.offlineMaps
    val cities by offline.cities.collectAsState()
    val progress by offline.progress.collectAsState()
    val error by offline.error.collectAsState()
    var pick by rememberSaveable { mutableStateOf(pickNow) }
    var askDelete by remember { mutableStateOf<SavedCity?>(null) }
    val list = cities.orEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Карты в телефоне")
                        Text("открываются без интернета", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
            )
        },
    ) { p ->
        Column(Modifier.padding(p).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            if (cities != null && list.isEmpty()) EmptyHint("Скачайте карту своего города один раз — она будет открываться сразу и без интернета. Город и 30 км вокруг обычно занимают 10–35 МБ.")
            if (list.isNotEmpty()) Column(Modifier.fillMaxWidth().softCard()) {
                list.forEachIndexed { i, c ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    CityRow(c, progress?.takeIf { it.id == c.id }?.percent, busy = progress != null, onMore = { offline.refresh(c) }, onStop = { offline.cancel() }, onDelete = { askDelete = c })
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp, start = 4.dp)) }
            if (progress == null) AddRowButton(if (list.isEmpty()) "Скачать город" else "Скачать ещё город", { pick = true }, Modifier.padding(top = 14.dp))
            val old = list.filter { it.isOld() }
            if (old.isNotEmpty() && progress == null) {
                SectionTitle("Обновить")
                Column(Modifier.fillMaxWidth().softCard()) {
                    old.forEachIndexed { i, c ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                com.avtojournal.ui.AutoSizeText(c.name, style = nameStyle(), minSize = 11.sp)
                                Text("карте больше 3 месяцев, могли появиться новые улицы", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { offline.refresh(c) }) { Text("Обновить") }
                        }
                    }
                }
            }
            Surface(Modifier.fillMaxWidth().padding(top = 18.dp), shape = RoundedCornerShape(14.dp), color = StatusColors.info.copy(alpha = 0.10f)) {
                Text(
                    "Ваши точки всегда в телефоне. АЗС, СТО и другие места по-прежнему приходят через интернет.",
                    Modifier.padding(horizontal = 14.dp, vertical = 11.dp), style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    if (pick) CityPicker(onDismiss = { pick = false }) { pick = false; offline.download(it) }
    askDelete?.let { c ->
        ConfirmDialog(
            title = "Удалить карту?", text = "${c.name}: улицы снова будут загружаться через интернет. Ваши точки останутся.", confirmText = "Удалить карту",
            onConfirm = { askDelete = null; offline.delete(c.id) }, onDismiss = { askDelete = null },
        )
    }
}

@Composable
private fun CityRow(c: SavedCity, percent: Int?, busy: Boolean, onMore: () -> Unit, onStop: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(Icons.Filled.Map, MapBlue, 42.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            com.avtojournal.ui.AutoSizeText(c.name, style = nameStyle(), minSize = 11.sp)
            if (percent != null) {
                Text("скачиваю · $percent%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            } else if (!c.done) Text("скачано не всё", style = MaterialTheme.typography.bodySmall, color = StatusColors.fg(Health.SOON))
            else Text("${c.radiusKm.roundToInt().coerceAtLeast(1)} км вокруг · ${mb(c.bytes)} · ${Fmt.date(c.savedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (percent != null) TextButton(onClick = onStop) { Text("Стоп") }
            else {
                if (!c.done && !busy) TextButton(onClick = onMore) { Text("Докачать") }
                IconButton(onClick = onDelete) { Icon(Icons.Filled.DeleteOutline, "Удалить: ${c.name}", tint = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

/** Город из списка: ближайшие сверху, поиск по первым буквам; или просто то место, где человек сейчас. */
@Composable
private fun CityPicker(onDismiss: () -> Unit, onPick: (MapCity) -> Unit) {
    val ctx = LocalContext.current
    val here = remember { if (hasLocationOf(ctx)) lastLocationOf(ctx)?.let { it.latitude to it.longitude } else null }
    val (la, lo) = here ?: (DEFAULT_MAP_LAT to DEFAULT_MAP_LON)
    var q by rememberSaveable { mutableStateOf("") }
    val found = remember(q, la, lo) { MapCities.search(q, la, lo) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Какой город скачать?") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, label = { Text("Название города") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 340.dp).padding(top = 6.dp)) {
                    if (here != null && q.isBlank()) item { PickRow("Там, где я сейчас", MapCities.near(la, lo).name.takeIf { it != "Место на карте" }.orEmpty()) { onPick(MapCities.near(la, lo)) } }
                    items(found, key = { it.name }) { c ->
                        PickRow(c.name, if (here != null) MapLogic.distanceText(MapLogic.distanceM(la, lo, c.lat, c.lon)) else "") { onPick(c) }
                    }
                    if (found.isEmpty()) item { Text("Такого города в списке нет. Когда будете там — выберите «Там, где я сейчас».", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium) }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun PickRow(title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = nameStyle(), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
