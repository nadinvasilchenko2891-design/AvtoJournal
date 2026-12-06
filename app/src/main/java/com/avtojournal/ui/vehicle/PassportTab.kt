package com.avtojournal.ui.vehicle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.avtojournal.data.Installed
import com.avtojournal.data.Passport
import com.avtojournal.data.PassportField
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.Vehicle
import com.avtojournal.data.now
import com.avtojournal.ui.Fmt

/**
 * Паспорт машины: постоянные данные (VIN, объём масла, размер шин…) +
 * «Стоит сейчас» — последняя установленная запчасть каждого вида, обновляется само по записям.
 */
@Composable
fun PassportTab(vehicle: Vehicle, parts: List<PartWithRecord>, unit: String, onSave: (Vehicle) -> Unit) {
    var edit by remember { mutableStateOf(false) }
    val fields = Passport.decode(vehicle.passportJson)
    val installed = remember(parts) { Installed.compute(parts) }
    val t = now()

    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth()) {
                Text("Постоянное", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f).padding(top = 12.dp))
                TextButton(onClick = { edit = true }) { Text("Изменить") }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                val rows = listOfNotNull(
                    vehicle.vin.ifBlank { null }?.let { PassportField("VIN", it) },
                    listOf(vehicle.brand, vehicle.model, vehicle.year?.toString().orEmpty()).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null }
                        ?.let { PassportField("Машина", it) },
                    vehicle.fuelType.ifBlank { null }?.let { PassportField("Топливо", it + (if (vehicle.isBiFuel) " + ${vehicle.secondFuel}" else "")) },
                ) + fields
                if (rows.isEmpty()) {
                    Text(
                        "Нажмите «Изменить» и впишите то, что нужно знать под рукой: объём и допуск масла, размер и давление шин, артикулы ламп…",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                rows.forEach { f ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(f.label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(f.value, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.weight(1.3f))
                    }
                }
            }
        }
        item {
            Text(
                "Стоит сейчас — обновляется само",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        if (installed.isEmpty()) {
            item {
                EmptyHint("Здесь появятся запчасти из записей журнала: какое масло, фильтр, колодки стоят сейчас и что было до них.")
            }
        }
        items(installed, key = { it.current.part.id }) { ip ->
            val p = ip.current.part
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp)
            ) {
                Text(p.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    listOf(p.brand, p.partNumber).filter { it.isNotBlank() }.joinToString(" ").ifBlank { p.name },
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    listOfNotNull(
                        "с ${Fmt.date(ip.current.recordDate)}",
                        ip.current.recordOdometer?.let { "${Fmt.number(it)} $unit" },
                        p.shop.ifBlank { null },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ip.previous?.let { prev ->
                    val pp = prev.part
                    Text(
                        "было: " + listOf(pp.brand, pp.partNumber).filter { it.isNotBlank() }.joinToString(" ").ifBlank { pp.name } +
                            " (с ${Fmt.date(prev.recordDate)} до ${Fmt.date(ip.current.recordDate)})",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                p.warrantyUntil?.let { w ->
                    Text(
                        "гарантия до ${Fmt.date(w)}" + if (w >= t) "" else " — истекла",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (w >= t) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (edit) {
        PassportDialog(fields, onSave = { onSave(vehicle.copy(passportJson = Passport.encode(it))); edit = false }, onDismiss = { edit = false })
    }
}

@Composable
private fun PassportDialog(initial: List<PassportField>, onSave: (List<PassportField>) -> Unit, onDismiss: () -> Unit) {
    val rows = remember {
        mutableStateListOf<PassportField>().apply {
            addAll(initial)
            Passport.suggestedLabels.filter { l -> initial.none { it.label == l } }.forEach { add(PassportField(it, "")) }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Паспорт машины") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Заполните нужное, пустые поля не показываются. VIN и марка берутся из данных автомобиля.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                rows.forEachIndexed { i, f ->
                    OutlinedTextField(f.value, { rows[i] = f.copy(value = it) }, label = { Text(f.label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                var newLabel by remember { mutableStateOf("") }
                Row {
                    OutlinedTextField(newLabel, { newLabel = it }, label = { Text("Своё поле") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(enabled = newLabel.isNotBlank(), onClick = { rows.add(PassportField(newLabel.trim(), "")); newLabel = "" }) { Text("Добавить") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(rows.toList()) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
