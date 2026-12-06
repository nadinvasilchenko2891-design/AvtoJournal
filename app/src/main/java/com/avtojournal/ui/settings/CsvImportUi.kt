package com.avtojournal.ui.settings

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.avtojournal.data.CsvImport
import com.avtojournal.data.CsvParsed
import com.avtojournal.data.CsvRow
import com.avtojournal.data.RecordType
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.LocalAppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Прочитать и разобрать CSV-файл. null — файл не прочитался. */
suspend fun readCsv(ctx: Context, uri: Uri): CsvParsed? = withContext(Dispatchers.IO) {
    runCatching {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        CsvImport.parse(CsvImport.decode(bytes))
    }.getOrNull()
}

/** «Заправки: 120 · ТО: 8 · Другое: 3». */
fun csvSummary(rows: List<CsvRow>): String =
    rows.groupBy { it.type }.entries.sortedByDescending { it.value.size }
        .joinToString(" · ") { (t, l) -> "${if (t == RecordType.FUEL) "Заправки" else t.title}: ${l.size}" }

/** Кнопка «Импорт из другого приложения (CSV)» для Настроек. */
@Composable
fun CsvImportSection(enabled: Boolean) {
    val c = LocalAppContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var parsed by remember { mutableStateOf<CsvParsed?>(null) }
    var vehicles by remember { mutableStateOf<List<Vehicle>>(emptyList()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val p = readCsv(ctx, uri)
            vehicles = c.repository.getVehicles()
            when {
                p == null -> Toast.makeText(ctx, "Не удалось прочитать файл", Toast.LENGTH_LONG).show()
                p.rows.isEmpty() -> Toast.makeText(ctx, "В файле не найдено записей. Нужны колонки с датой и пробегом или суммой.", Toast.LENGTH_LONG).show()
                vehicles.isEmpty() -> Toast.makeText(ctx, "Сначала добавьте автомобиль", Toast.LENGTH_LONG).show()
                else -> parsed = p
            }
        }
    }
    OutlinedButton(
        onClick = { picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "*/*")) },
        enabled = enabled, modifier = Modifier.fillMaxWidth(),
    ) { Icon(Icons.Filled.UploadFile, null); Text("  Импорт из CSV (Drivvo, Fuelio, Excel)") }
    Text(
        "Перенос истории из другого приложения или таблицы. Колонки распознаются по названиям; повторы не задваиваются.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    parsed?.let { p ->
        CsvImportDialog(p, vehicles, onDismiss = { parsed = null }) { vehicle, rows ->
            parsed = null
            scope.launch {
                val (added, dup) = c.repository.importCsv(vehicle.id, rows)
                Toast.makeText(
                    ctx,
                    "Добавлено записей: $added" + (if (dup > 0) ", повторов пропущено: $dup" else ""),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CsvImportDialog(p: CsvParsed, vehicles: List<Vehicle>, onDismiss: () -> Unit, onImport: (Vehicle, List<CsvRow>) -> Unit) {
    var target by remember { mutableStateOf(vehicles.firstOrNull()) }
    var source by remember { mutableStateOf(p.vehicleNames.firstOrNull()) }
    val rows = if (source == null || p.vehicleNames.size < 2) p.rows else p.rows.filter { it.vehicleName == source }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Импорт из файла") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.vehicleNames.size >= 2) {
                    Text("В файле несколько машин. Какую переносим?", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        p.vehicleNames.forEach { n -> FilterChip(selected = source == n, onClick = { source = n }, label = { Text(n) }) }
                    }
                }
                Text("Найдено записей: ${rows.size}", style = MaterialTheme.typography.titleSmall)
                Text(csvSummary(rows), style = MaterialTheme.typography.bodySmall)
                if (p.unreadable > 0) {
                    Text("Строк без даты или суммы пропущено: ${p.unreadable}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("В какой автомобиль:", style = MaterialTheme.typography.labelLarge)
                vehicles.forEach { v ->
                    Row(Modifier.fillMaxWidth().clickable { target = v }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = target?.id == v.id, onClick = { target = v })
                        Text(v.name)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = target != null && rows.isNotEmpty(), onClick = { target?.let { onImport(it, rows) } }) {
                Text("Импортировать ${rows.size}")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
