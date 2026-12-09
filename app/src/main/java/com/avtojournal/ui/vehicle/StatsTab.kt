package com.avtojournal.ui.vehicle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtojournal.data.CarRecord
import com.avtojournal.data.Costs
import com.avtojournal.data.Fuel
import com.avtojournal.data.OdometerReading
import com.avtojournal.data.Vehicle
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.Period
import com.avtojournal.data.PlaceStats
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.color
import com.avtojournal.ui.icon
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun StatsTab(
    vehicle: Vehicle,
    allRecords: List<CarRecord>,
    allReadings: List<OdometerReading>,
    allParts: List<PartWithRecord>,
    currency: String,
    unit: String,
) {
    var periodName by rememberSaveable { mutableStateOf(Period.ALL.name) }
    val period = Period.valueOf(periodName)
    val records = remember(allRecords, period) { allRecords.filter { period.contains(it.date) } }
    val readings = remember(allReadings, period) { allReadings.filter { period.contains(it.date) } }
    val parts = remember(allParts, period) { allParts.filter { period.contains(it.recordDate) } }
    val fuel = remember(vehicle, records, readings) { Fuel.summary(vehicle, records, readings) }
    val monthly = remember(allRecords) { Costs.monthly(allRecords, 12) }
    val years = remember(records) { Costs.byYear(records) }
    val year = Calendar.getInstance().get(Calendar.YEAR)
    val total = records.sumOf { it.cost }
    val thisYear = years.firstOrNull { it.first == year }?.second ?: 0.0
    val foreign = records.filter { it.isForeign }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Period.entries.forEach { p ->
                FilterChip(selected = period == p, onClick = { periodName = p.name }, label = { Text(p.title) })
            }
        }
        if (records.isEmpty()) {
            EmptyHint(if (allRecords.isEmpty()) "Статистика появится, когда в журнале будут записи." else "За этот период записей нет.")
            return@Column
        }

        // ---- Итоги ----
        StatCard {
            Row {
                StatCell(
                    when (period) { Period.ALL -> "Всего потрачено"; Period.YEAR -> "За $year год"; Period.MONTH -> "За этот месяц" },
                    Fmt.money(total, currency), Modifier.weight(1f),
                )
                if (period == Period.ALL) StatCell("За $year год", Fmt.money(thisYear, currency), Modifier.weight(1f))
                else StatCell("Записей", "${records.size}", Modifier.weight(1f))
            }
            if (foreign.isNotEmpty()) {
                Text(
                    "Включая записи в другой валюте: " + foreign.groupBy { it.currency }.entries.joinToString(", ") { (c, l) ->
                        "${Fmt.decimal(l.sumOf { it.amountOriginal ?: 0.0 })} $c = ${Fmt.money(l.sumOf { it.cost }, currency)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row {
                StatCell("1 $unit (все расходы)", fuel.totalCostPerKm?.let { Fmt.money2(it, currency) } ?: "—", Modifier.weight(1f))
                StatCell("1 $unit (топливо)", fuel.fuelCostPerKm?.let { Fmt.money2(it, currency) } ?: "—", Modifier.weight(1f))
            }
            if (fuel.distance > 0) {
                Text(
                    "Учтённый пробег: ${Fmt.number(fuel.distance)} $unit",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        // ---- По месяцам ----
        StatCard {
            Text("Расходы за 12 месяцев", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            val fmt = remember { SimpleDateFormat("LLL", Locale("ru")) }
            if (monthly.count { it.second > 0 } < 2) {
                Text(
                    "График появится, когда наберутся расходы хотя бы за 2 месяца.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else StackedMonths(
                months = monthly.map { (start, _) -> fmt.format(Date(start)).take(3) },
                stacks = monthly.mapIndexed { i, (start, _) ->
                    val end = monthly.getOrNull(i + 1)?.first ?: Long.MAX_VALUE
                    allRecords.filter { it.date in start until end && it.cost > 0 }
                        .groupBy { it.type }.mapValues { e -> e.value.sumOf { it.cost } }
                },
                currency = currency,
            )
        }

        // ---- По категориям ----
        StatCard {
            Text("По категориям", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            val byType = records.groupBy { it.type }.mapValues { e -> e.value.sumOf { it.cost } }
                .filterValues { it > 0 }.toList().sortedByDescending { it.second }
            byType.forEach { (type, sum) ->
                val share = if (total > 0) (sum / total).toFloat() else 0f
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    com.avtojournal.ui.IconTile(type.icon, type.color, 26.dp)
                    Text("  ${type.title}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(100.dp), maxLines = 1)
                    Box(Modifier.weight(1f).height(8.dp).background(MaterialTheme.colorScheme.surface, CircleShape)) {
                        Box(Modifier.fillMaxWidth(share).height(8.dp).background(type.color, CircleShape))
                    }
                    Text(
                        "${(share * 100).toInt()}%  " + Fmt.money(sum, currency),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(120.dp),
                        maxLines = 1,
                    )
                }
            }
        }

        // ---- По годам ----
        if (years.size > 1) {
            StatCard {
                Text("По годам", style = MaterialTheme.typography.titleSmall)
                years.forEach { (y, sum) ->
                    Row(Modifier.padding(vertical = 2.dp)) {
                        Text("$y", modifier = Modifier.weight(1f))
                        Text(Fmt.money(sum, currency), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // ---- По местам ----
        val spend = PlaceStats.spend(records)
        if (spend.isNotEmpty()) {
            StatCard {
                Text("По местам (СТО, мастера)", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                PlaceBars(spend.take(8), currency)
            }
        }
        val shops = PlaceStats.shops(parts)
        if (shops.isNotEmpty()) {
            StatCard {
                Text("Запчасти по магазинам", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                PlaceBars(shops.take(8), currency)
            }
        }
        // ---- по способу оплаты ----
        val byPay = records.filter { it.paymentMethod.isNotBlank() && it.cost > 0 }.groupBy { it.paymentMethod }
            .map { (k, l) -> com.avtojournal.data.PlaceSpend(k, l.sumOf { it.cost }, l.size) }.sortedByDescending { it.total }
        if (byPay.isNotEmpty()) {
            StatCard {
                Text("По способу оплаты", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                PlaceBars(byPay, currency)
                val none = records.filter { it.paymentMethod.isBlank() }.sumOf { it.cost }
                if (none > 0) Text("Без отметки: ${Fmt.money(none, currency)}", style = MaterialTheme.typography.bodySmall)
            }
        }

        // ---- динамика цены топлива ----
        val trends = remember(allRecords, vehicle) {
            (if (vehicle.isBiFuel) listOf(0, 1) else listOf(0)).mapNotNull { k ->
                (0 downTo -11).firstNotNullOfOrNull { off ->
                    com.avtojournal.data.MonthSummaries.trend(
                        allRecords, k,
                        com.avtojournal.data.MonthSummaries.monthStart(off), com.avtojournal.data.MonthSummaries.monthStart(off + 1),
                    )
                }
            }
        }
        if (trends.any { it.monthPct != null || it.yearPct != null }) {
            StatCard {
                Text("Динамика цены топлива", style = MaterialTheme.typography.titleSmall)
                trends.forEach { p ->
                    val name = if (vehicle.isBiFuel) vehicle.fuelName(p.kind) else vehicle.fuelType.ifBlank { "Топливо" }
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("$name · ${Fmt.money2(p.price, currency)}", modifier = Modifier.weight(1f))
                        Text(
                            listOfNotNull(
                                p.monthPct?.let { "${if (it >= 0) "+" else ""}$it% мес." },
                                p.yearPct?.let { "${if (it >= 0) "+" else ""}$it% год" },
                            ).joinToString(" · "),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        val stations = PlaceStats.fuel(records)
        if (stations.isNotEmpty()) {
            StatCard {
                Text("Цена литра по АЗС", style = MaterialTheme.typography.titleSmall)
                stations.forEach { st ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text(
                            st.name + (if (vehicle.isBiFuel) " · ${vehicle.fuelName(st.kind)}" else ""),
                            modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(Fmt.money2(st.avgPrice, currency), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // ---- Топливо ----
        fuel.stats.filter { it.totalLiters > 0 }.forEach { s ->
            StatCard {
                Text("Топливо: ${vehicle.fuelName(s.kind)}", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Row {
                    StatCell("Средний расход", s.avgConsumption?.let { "${Fmt.decimal(it)} л/100" } ?: "—", Modifier.weight(1f))
                    StatCell("Цена литра", s.avgPrice?.let { Fmt.money2(it, currency) } ?: "—", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    StatCell("Заправлено", "${Fmt.decimal(s.totalLiters)} л", Modifier.weight(1f))
                    StatCell("Потрачено", Fmt.money(s.totalCost, currency), Modifier.weight(1f))
                }
                if (s.points.size >= 2) {
                    Spacer(Modifier.height(12.dp))
                    Text("Расход по заправкам, л/100 $unit", style = MaterialTheme.typography.labelMedium)
                    LineChart(s.points.map { it.second }, MaterialTheme.colorScheme.tertiary)
                    Row {
                        Text(Fmt.date(s.points.first().first), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        Text(Fmt.date(s.points.last().first), style = MaterialTheme.typography.labelSmall)
                    }
                } else if (s.avgConsumption == null) {
                    Text(
                        "Для расчёта расхода нужны минимум две заправки «до полного бака» с указанным пробегом.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (vehicle.isBiFuel) {
                    Text(
                        "Для машин с ГБО расход каждого топлива считается на общий пробег.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        if (vehicle.isBiFuel) {
            StatCard {
                Text("Экономия от ГБО", style = MaterialTheme.typography.titleSmall)
                val savings = fuel.lpgSavings
                if (savings != null) {
                    Text(
                        Fmt.money(savings, currency),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (savings >= 0) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                    )
                    Text(
                        "Оценка: сколько стоило бы проехать тот же пробег только на «${vehicle.fuelName(0)}» " +
                            "(расход ${Fmt.decimal(vehicle.baseConsumption ?: 0.0)} л/100) минус фактические траты на топливо.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        "Укажите в настройках автомобиля «Расход без ГБО» и вносите заправки с пробегом — " +
                            "здесь появится оценка экономии.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaceBars(list: List<com.avtojournal.data.PlaceSpend>, currency: String) {
    val max = list.maxOf { it.total }.takeIf { it > 0 } ?: 1.0
    list.forEach { p ->
        Row(Modifier.padding(top = 4.dp)) {
            Text(p.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1)
            Text(Fmt.money(p.total, currency), fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surface, CircleShape)) {
            Box(Modifier.fillMaxWidth((p.total / max).toFloat()).height(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
        }
    }
}

@Composable
private fun StatCard(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

/** Столбчатая диаграмма без сторонних библиотек. */
@Composable
private fun BarChart(values: List<Pair<String, Double>>, barColor: Color, currency: String) {
    val max = values.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1.0
    Text("макс. ${Fmt.money(max, currency)}", style = MaterialTheme.typography.labelSmall)
    Row(
        Modifier.fillMaxWidth().height(140.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEach { (_, v) ->
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                val frac = (v / max).toFloat().coerceIn(0f, 1f)
                if (frac > 0f) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(frac.coerceAtLeast(0.02f))
                            .background(barColor, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    )
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEach { (label, _) ->
            Text(
                label,
                fontSize = 9.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Столбики по месяцам, разбитые на цвета категорий; текущий (последний) месяц выделен рамкой. */
@Composable
private fun StackedMonths(months: List<String>, stacks: List<Map<com.avtojournal.data.RecordType, Double>>, currency: String) {
    val max = stacks.maxOfOrNull { it.values.sum() }?.takeIf { it > 0 } ?: 1.0
    val totals = stacks.fold(mutableMapOf<com.avtojournal.data.RecordType, Double>()) { acc, m -> m.forEach { (k, v) -> acc[k] = (acc[k] ?: 0.0) + v }; acc }
    val order = totals.entries.sortedByDescending { it.value }.map { it.key }
    val legend = order.take(4)
    val onBg = MaterialTheme.colorScheme.onSurface
    Text("макс. ${Fmt.money(max, currency)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        legend.forEach { t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(t.color, CircleShape))
                Text(" ${t.title}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
    Row(Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        stacks.forEachIndexed { i, m ->
            val current = i == stacks.lastIndex
            val sum = m.values.sum()
            Column(
                Modifier.weight(1f).fillMaxHeight()
                    .then(if (current) Modifier.border(1.5.dp, onBg, RoundedCornerShape(5.dp)).padding(2.dp) else Modifier),
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (sum <= 0.0) Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.outlineVariant))
                else {
                    val parts = order.filter { (m[it] ?: 0.0) > 0 }
                    Column(Modifier.fillMaxWidth().fillMaxHeight((sum / max).toFloat().coerceIn(0.02f, 1f)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))) {
                        parts.reversed().forEach { t ->
                            Box(Modifier.fillMaxWidth().weight(((m[t] ?: 0.0) / sum).toFloat().coerceAtLeast(0.001f)).background(t.color))
                        }
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        months.forEachIndexed { i, label ->
            Text(
                label, fontSize = 9.sp, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f),
                fontWeight = if (i == months.lastIndex) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

/** Простой линейный график. */
@Composable
private fun LineChart(values: List<Double>, color: Color) {
    val min = values.minOrNull() ?: 0.0
    val max = values.maxOrNull() ?: 1.0
    val range = (max - min).takeIf { it > 0.0001 } ?: 1.0
    val grid = MaterialTheme.colorScheme.outlineVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(40.dp).height(120.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(Fmt.decimal(max), style = MaterialTheme.typography.labelSmall)
            Text(Fmt.decimal(min), style = MaterialTheme.typography.labelSmall)
        }
        Canvas(Modifier.weight(1f).height(120.dp).padding(vertical = 6.dp)) {
            val w = size.width
            val h = size.height
            drawLine(grid, Offset(0f, 0f), Offset(w, 0f))
            drawLine(grid, Offset(0f, h), Offset(w, h))
            val step = if (values.size > 1) w / (values.size - 1) else w
            val path = Path()
            values.forEachIndexed { i, v ->
                val x = i * step
                val y = h - ((v - min) / range).toFloat() * h
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(width = 3.dp.toPx()))
            values.forEachIndexed { i, v ->
                val x = i * step
                val y = h - ((v - min) / range).toFloat() * h
                drawCircle(color, radius = 4.dp.toPx(), center = Offset(x, y))
            }
        }
    }
}
