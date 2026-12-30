package com.avtojournal.ui.vehicle

import com.avtojournal.ui.kit.softCard
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import com.avtojournal.ui.kit.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.avtojournal.data.Installed
import com.avtojournal.data.Passport
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.Vehicle
import com.avtojournal.data.now
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.LocalAppContainer

/** Куда сразу поставить курсор при «Изменить». */
object PassportFocus {
    const val TANK = "tank"
    const val SPECS = "specs"
}

/**
 * «Паспорт автомобиля» — всё о машине в одном месте, только для просмотра.
 * Подпись сверху, значение под ней; «Изменить» открывает ту же раскладку с полями.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun PassportTab(vehicle: Vehicle, parts: List<PartWithRecord>, unit: String, odo: com.avtojournal.data.OdometerInfo, onEdit: (focus: String?) -> Unit, onDelete: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val container = LocalAppContainer.current
    val fields = Passport.decode(vehicle.passportJson)
    val installed = remember(parts) { Installed.compute(parts) }
    val t = now()

    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
        item(key = "head") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VehiclePhoto(vehicle, container.photos, 64.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(vehicle.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val sub = listOf("${vehicle.brand} ${vehicle.model}".trim(), vehicle.year?.toString().orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalButton(onClick = { onEdit(null) }) {
                    Icon(Icons.Filled.Edit, null, Modifier.size(18.dp)); Text("  Изменить")
                }
            }
        }

        item(key = "main") {
            Block("Основное") {
                Cells(Cell("Марка", vehicle.brand), Cell("Модель", vehicle.model))
                Cells(Cell("Год", vehicle.year?.toString().orEmpty()), Cell("Гос. номер", vehicle.plate))
                InfoCell(
                    "VIN", vehicle.vin, mono = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = vehicle.vin.takeIf { it.isNotBlank() }?.let { vin -> { copy(ctx, vin); Toast.makeText(ctx, "VIN скопирован", Toast.LENGTH_SHORT).show() } },
                )
            }
        }

        item(key = "fuel") {
            Block("Топливо и бак") {
                Cells(
                    Cell("Топливо", vehicle.fuelType),
                    Cell("ГБО", if (vehicle.isBiFuel) vehicle.secondFuel.ifBlank { "есть" } else "нет"),
                )
                if (vehicle.isBiFuel && vehicle.baseConsumption != null) {
                    InfoCell("Расход без ГБО", "${Fmt.decimal(vehicle.baseConsumption)} л/100", modifier = Modifier.fillMaxWidth())
                }
                val tank = vehicle.tankVolume
                if (tank != null) {
                    InfoCell("Объём бака", "${Fmt.decimal(tank)} л", modifier = Modifier.fillMaxWidth())
                } else {
                    AddCell("Объём бака", "+ Укажите — появится запас хода") { onEdit(PassportFocus.TANK) }
                }
            }
        }

        item(key = "odo") {
            Block("Пробег") {
                Cells(
                    Cell(if (odo.hasData) "Вписан ${com.avtojournal.data.OdometerAsk.ago(odo.daysAgo())}" else "Последний", if (odo.hasData) "${Fmt.number(odo.lastOdometer)} $unit" else ""),
                    Cell("При добавлении", vehicle.initialOdometer?.let { "${Fmt.number(it)} $unit" }.orEmpty()),
                )
            }
        }

        item(key = "specs") {
            Block("Характеристики") {
                if (fields.isEmpty()) {
                    AddCell("Масло, шины, код краски…", "+ Добавить характеристики") { onEdit(PassportFocus.SPECS) }
                } else {
                    fields.chunked(2).forEach { pair ->
                        Cells(*pair.map { Cell(it.label, it.value) }.toTypedArray())
                    }
                }
            }
        }

        item(key = "inst_t") {
            Text(
                "Стоит сейчас — обновляется само",
                style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (installed.isEmpty()) {
            item(key = "inst_e") {
                EmptyHint("Здесь появятся запчасти из записей журнала: какое масло, фильтр, колодки стоят сейчас и что было до них.")
            }
        }
        items(installed, key = { it.current.part.id }) { ip ->
            val p = ip.current.part
            Column(
                Modifier.fillMaxWidth().softCard()
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { com.avtojournal.ui.copyPartArticle(ctx, p.name, p.brand, p.partNumber) },
                        onLongClickLabel = "Скопировать артикул",
                    ).padding(12.dp)
            ) {
                Text(p.name, fontWeight = FontWeight.SemiBold)
                partDetails(p.name, p.brand, p.partNumber)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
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
                        "было: " + (partDetails(pp.name, pp.brand, pp.partNumber) ?: pp.name) +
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

        if (vehicle.notes.isNotBlank()) {
            item(key = "notes") {
                Block("Заметки") { Text(vehicle.notes, modifier = Modifier.padding(4.dp)) }
            }
        }
        // удаление — в самом низу Паспорта, а не в быстром меню: случайно не нажмёшь (подтверждение — как раньше)
        if (onDelete != null) {
            item(key = "delete") {
                com.avtojournal.ui.kit.TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("Удалить автомобиль", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** Вторая строка запчасти: производитель и артикул — только если это не повтор названия («MAHLE / MAHLE»). */
fun partDetails(name: String, brand: String, number: String): String? {
    val n = name.trim().lowercase()
    val b = brand.trim().takeIf { it.isNotEmpty() && it.lowercase() != n && !n.contains(it.lowercase()) }
    val s = listOfNotNull(b, number.trim().ifBlank { null }).joinToString(" ")
    return s.ifBlank { null }
}

private fun copy(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("VIN", text))
}

private data class Cell(val label: String, val value: String)

@Composable
private fun Block(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().softCard().padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 10.dp, bottom = 2.dp))
        content()
    }
}

@Composable
private fun Cells(vararg cells: Cell) {
    Row(Modifier.fillMaxWidth()) {
        cells.forEach { c -> InfoCell(c.label, c.value, modifier = Modifier.weight(1f)) }
        if (cells.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun InfoCell(label: String, value: String, modifier: Modifier = Modifier, mono: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value.ifBlank { "—" },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (value.isBlank()) FontWeight.Normal else FontWeight.SemiBold,
                fontFamily = if (mono) FontFamily.Monospace else null,
                color = if (value.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (onClick != null) Icon(
            Icons.Filled.ContentCopy, null, Modifier.size(18.dp).semantics { contentDescription = "Скопировать $label" },
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AddCell(label: String, action: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(action, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
    }
}
