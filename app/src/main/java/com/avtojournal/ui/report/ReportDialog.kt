package com.avtojournal.ui.report

import androidx.compose.material.icons.filled.Close

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.core.content.FileProvider
import com.avtojournal.data.Vehicle
import com.avtojournal.report.PdfReport
import com.avtojournal.report.ReportOptions
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer
import kotlinx.coroutines.launch
import java.io.File

/** Выбор содержимого PDF-отчёта, затем «Поделиться» или «Сохранить». */
@Composable
fun ReportDialog(vehicle: Vehicle, onDismiss: () -> Unit) {
    val c = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prices by remember { mutableStateOf(true) }
    var photos by remember { mutableStateOf(true) }
    var fuel by remember { mutableStateOf(false) }
    var parts by remember { mutableStateOf(true) }
    var maint by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val code by androidx.compose.runtime.produceState<String?>(null, vehicle.id) {
        value = com.avtojournal.data.HistoryCheck.code(c.repository.getRecords(vehicle.id))
    }

    fun options() = ReportOptions(withPrices = prices, withPhotos = photos, withFuel = fuel, withParts = parts, withMaintenance = maint)
    val fileName = "История_${vehicle.name.replace(Regex("[^\\p{L}\\p{N}]+"), "_")}_${Fmt.fileStamp(System.currentTimeMillis())}.pdf"

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { PdfReport(c).write(vehicle, options(), it) }
                    onDismiss()
                } catch (e: Exception) {
                    error = "Ошибка: ${e.message}"
                } finally {
                    busy = false
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Отчёт для покупателя", modifier = Modifier.weight(1f))
                androidx.compose.material3.IconButton(onClick = { if (!busy) onDismiss() }) {
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Close, "Закрыть")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "История обслуживания с проверкой: насколько записям можно доверять и код истории.",
                    style = MaterialTheme.typography.bodySmall,
                )
                code?.let { Text("Код истории: $it — будет в отчёте", style = MaterialTheme.typography.labelLarge) }
                Option("Показывать цены", prices) { prices = it }
                Option("Фото чеков и деталей", photos) { photos = it }
                Option("Запчасти (артикулы, магазины)", parts) { parts = it }
                Option("Состояние регламента ТО", maint) { maint = it }
                Option("Включить заправки", fuel) { fuel = it }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val dir = File(context.cacheDir, "share").apply { mkdirs() }
                        val file = File(dir, fileName)
                        PdfReport(c).writeToFile(vehicle, options(), file)
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(send, "Отправить отчёт"))
                        onDismiss()
                    } catch (e: Exception) {
                        error = "Ошибка: ${e.message}"
                    } finally {
                        busy = false
                    }
                }
            }) { Text("Поделиться") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { saveLauncher.launch(fileName) }) { Text("Сохранить") }
        },
    )
}

@Composable
private fun Option(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onChange(!value) },
    ) {
        Checkbox(checked = value, onCheckedChange = onChange)
        Text(label)
    }
}
