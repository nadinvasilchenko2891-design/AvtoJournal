package com.avtojournal.ui.vehicle

import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ShoppingCart
import com.avtojournal.ui.kit.softCard
import com.avtojournal.ui.kit.isDark
import com.avtojournal.ui.kit.glow
import com.avtojournal.ui.tour.tourTarget
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.OilBarrel
import androidx.compose.material3.AlertDialog
import com.avtojournal.ui.kit.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import com.avtojournal.ui.kit.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.avtojournal.ui.kit.OutlinedTextField
import androidx.compose.material3.Text
import com.avtojournal.ui.kit.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtojournal.data.Budget
import com.avtojournal.data.Complaint
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.MonthSummary
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.RangeInfo
import com.avtojournal.data.Recommended
import com.avtojournal.data.RecordType
import com.avtojournal.data.Signal
import com.avtojournal.data.Vehicle
import com.avtojournal.data.now
import com.avtojournal.ui.AutoSizeText
import com.avtojournal.ui.ConfirmDialog
import com.avtojournal.ui.Fmt
import androidx.compose.foundation.layout.width
import com.avtojournal.ui.color
import com.avtojournal.ui.icon
import com.avtojournal.ui.monthIn
import com.avtojournal.ui.StatusChip
import com.avtojournal.ui.StatusColors
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.parseDouble
import com.avtojournal.ui.parseInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Warn = Color(0xFFC2410C)
private val Info: Color
    @Composable get() = MaterialTheme.colorScheme.primary

private fun whenText(t: Long): String {
    val days = Math.floorDiv(t - now(), DAY_MS).toInt()
    val wd = SimpleDateFormat("EEEE", Locale("ru")).format(Date(t))
    return when {
        days <= 0 -> "сегодня"
        days == 1 -> "завтра"
        days < 7 -> "примерно в $wd"
        else -> "примерно ${Fmt.date(t)}"
    }
}

// ======================= Главная =======================

/**
 * Главная машины: сверху пробег, под ним одна цветная полоса «как дела у машины»,
 * затем что требует внимания, 4 плитки с главными цифрами и последние записи.
 */
@Composable
fun HomeTab(
    vehicle: Vehicle,
    odo: OdometerInfo,
    range: RangeInfo,
    signals: List<Signal>,
    soon: List<SoonItem>,
    /** Что, возможно, уже подошло — просим вписать пробег. */
    maybe: List<com.avtojournal.data.OdometerAsk.Maybe>,
    openComplaints: Int,
    hasRecords: Boolean,
    unit: String,
    health: com.avtojournal.data.HealthSummary,
    docs: com.avtojournal.data.DocsSummary,
    month: MonthSummary,
    consumption: Double?,
    recent: List<com.avtojournal.data.CarRecord>,
    kmPerMonth: Int?,
    currency: String,
    symbolOf: (String) -> String,
    onPhoto: () -> Unit,
    onOdometer: () -> Unit,
    onTank: () -> Unit,
    onSoon: (CarSection) -> Unit,
    onComplaints: () -> Unit,
    onJournal: () -> Unit,
    onOpenRecord: (String) -> Unit,
    firstSteps: com.avtojournal.data.FirstSteps? = null,
    onFirstStep: (com.avtojournal.data.FirstStep) -> Unit = {},
    onHideFirstSteps: () -> Unit = {},
    drafts: List<com.avtojournal.data.Draft> = emptyList(),
    /** Название машины, если черновик от другой. */
    draftCar: (com.avtojournal.data.Draft) -> String? = { null },
    onDraft: (com.avtojournal.data.Draft) -> Unit = {},
) {
    val container = LocalAppContainer.current
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        // ---------- пробег ----------
        item(key = "hero") {
            Row(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .glow(RoundedCornerShape(22.dp), HeroLight, 10.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (isDark()) HeroDark else HeroLight)
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val on = Color.White
                Box(Modifier.clickable(onClick = onPhoto)) { VehiclePhoto(vehicle, container.photos, 52.dp) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Пробег", style = MaterialTheme.typography.labelMedium, color = on.copy(alpha = 0.85f))
                    AutoSizeText(
                        if (!odo.hasData) "не указан"
                        else "${Fmt.number(odo.lastOdometer)} $unit",
                        style = MaterialTheme.typography.headlineSmall, maxSize = 27.sp, fontWeight = FontWeight.ExtraBold, color = on, minSize = 14.sp,
                    )
                    // только вписанный человеком пробег и когда он вписан (V42)
                    val stale = com.avtojournal.data.OdometerAsk.isStale(vehicle.odometerPromptDays, odo)
                    val sub = listOfNotNull(
                        if (odo.hasData) "вписан ${com.avtojournal.data.OdometerAsk.ago(odo.daysAgo())}" + (if (stale) ", обновите" else "") else vehicle.plate.ifBlank { null },
                        kmPerMonth?.takeIf { !stale }?.let { "≈ ${Fmt.number(it)} $unit в месяц" },
                    )
                    sub.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = on.copy(alpha = 0.9f), maxLines = 2) }
                    // запас хода — строкой здесь, а не отдельной плиткой (V26: без повторов)
                    val rangeLine = when {
                        range.rangeKm != null -> "запас ~${Fmt.number(range.rangeKm!!)} $unit" + (range.nextFillDate?.let { " · заправка ≈ ${shortDate(it)}" } ?: "")
                        vehicle.tankVolume == null && hasRecords -> "запас хода: укажите объём бака →"
                        else -> null
                    }
                    rangeLine?.let { line ->
                        Text(
                            line, style = MaterialTheme.typography.bodySmall, color = on.copy(alpha = 0.9f), maxLines = 2,
                            modifier = if (range.rangeKm == null) Modifier.clickable(onClick = onTank) else Modifier,
                        )
                    }
                }
                Button(
                    onClick = onOdometer,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (isDark()) Color(0xFFDCE8FF) else Color.White, contentColor = Color(0xFF1A56BE)),
                ) { Text("Обновить", fontWeight = FontWeight.Bold) }
            }
        }

        // ---------- незаконченные записи (V41) ----------
        items(drafts, key = { "draft_" + it.id }) { d ->
            DraftCard(d, draftCar(d), Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { onDraft(d) }
        }

        // ---------- возможно, скоро: просим пробег, а не пугаем просрочкой (V42) ----------
        // «Всё в порядке» рядом с этим вопросом было бы неправдой — тогда показываем только вопрос
        val onlyAsk = maybe.isNotEmpty() && soon.isEmpty() && openComplaints == 0
        if (maybe.isNotEmpty()) item(key = "ask_odo") {
            AskOdometerCard(maybe, unit, (if (onlyAsk) Modifier.tourTarget("attention") else Modifier).padding(horizontal = 16.dp, vertical = 6.dp), onOdometer)
        }

        // ---------- вывод + что требует внимания: ОДНА карточка (V26) ----------
        // наверху — одна строка-вывод («Всё в порядке» / «Масло — через 300 км» / «Просрочено: 2»),
        // под ней — список; раньше просрочки показывались трижды: плашкой, списком и плиткой «Сроки»
        if (!onlyAsk && (hasRecords || health.level != com.avtojournal.data.Health.EMPTY || soon.isNotEmpty() || openComplaints > 0)) item(key = "status") {
            val noPlan = health.level == com.avtojournal.data.Health.OK && health.planEmpty && soon.isEmpty()
            val firstSoon = soon.firstOrNull { !it.overdue }
            val overdueCount = soon.count { it.overdue }
            val lv = when {
                noPlan -> com.avtojournal.data.Health.EMPTY
                overdueCount > 0 -> com.avtojournal.data.Health.OVERDUE
                firstSoon != null -> com.avtojournal.data.Health.SOON
                else -> com.avtojournal.data.Health.OK
            }
            // пункт, вынесенный в заголовок, в списке ниже не повторяем
            val headItem = if (lv == com.avtojournal.data.Health.SOON) firstSoon else null
            val (title, sub) = when (lv) {
                com.avtojournal.data.Health.EMPTY -> "Регламент не заполнен" to "Добавьте замену масла и др. — напомню вовремя"
                com.avtojournal.data.Health.OVERDUE -> "Просрочено: $overdueCount" to "Сделайте в первую очередь"
                com.avtojournal.data.Health.SOON -> "${firstSoon!!.title} — ${firstSoon.value}" to ""
                else -> "Всё в порядке" to (health.nextUp?.let { "Ближайшее: $it" } ?: "Срочных дел нет")
            }
            val rows = soon.filter { it !== headItem }
            Column(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .then(Modifier.tourTarget("attention"))
                    .softCard()
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(StatusColors.bg(lv))
                        .clickable { onSoon(CarSection.MAINTENANCE) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(if (noPlan) Info else StatusColors.solid(lv)), contentAlignment = Alignment.Center) {
                        Text(if (lv == com.avtojournal.data.Health.OK) "✓" else if (noPlan) "+" else "!", color = Color.White, fontWeight = FontWeight.ExtraBold)
                    }
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(title, fontWeight = FontWeight.Bold, color = if (noPlan) Info else StatusColors.fg(lv))
                        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text("План →", fontWeight = FontWeight.SemiBold, color = if (noPlan) Info else StatusColors.fg(lv), style = MaterialTheme.typography.bodyMedium)
                }
                if (rows.isNotEmpty() || openComplaints > 0 || (health.ok > 0 && lv != com.avtojournal.data.Health.OK)) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        rows.take(6).forEach { s ->
                            val rl = if (s.overdue) com.avtojournal.data.Health.OVERDUE else com.avtojournal.data.Health.SOON
                            AttentionRow(s.title, s.value, StatusColors.solid(rl), StatusColors.fg(rl)) { onSoon(s.section) }
                        }
                        if (openComplaints > 0) AttentionRow("Жалобы к мастеру", "открыто: $openComplaints", Info, Info, onComplaints)
                        if (health.ok > 0 && lv != com.avtojournal.data.Health.OK) {
                            Row(
                                Modifier.fillMaxWidth().clickable { onSoon(CarSection.MAINTENANCE) }.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusChip("✓ ещё ${health.ok} в порядке", com.avtojournal.data.Health.OK)
                                Spacer(Modifier.weight(1f))
                                Text("показать", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // ---------- первые шаги (пока не всё настроено и не скрыто) ----------
        if (firstSteps != null && !firstSteps.allDone) item(key = "first_steps") {
            FirstStepsCard(firstSteps, onFirstStep, onHideFirstSteps)
        }

        // ---------- сигналы (расход вырос и т.п.) ----------
        if (signals.isNotEmpty()) {
            item(key = "sig_t") { HomeTitle("Сигналы") }
            items(signals, key = { it.key }) { s ->
                Row(
                    Modifier
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .fillMaxWidth()
                        .softCard()
                        .then(if (s.recordId != null) Modifier.clickable { onOpenRecord(s.recordId) } else Modifier)
                        .padding(12.dp)
                ) {
                    Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(if (s.warn) Warn else Info))
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(s.title, fontWeight = FontWeight.SemiBold)
                        Text(s.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (s.recordId != null) Text("Открыть заправку ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }

        // ---------- две главные цифры (запас хода — в синей карточке, сроки документов — в списке выше) ----------
        if (hasRecords) item(key = "tiles") {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val pct = com.avtojournal.data.HomeLogic.changePct(month.total, month.prevMonth)
                Tile(
                    Fmt.month(month.start).substringBefore(' '), Fmt.moneyShort(month.total, currency).ifEmpty { Fmt.money(0.0, currency) },
                    when {
                        month.total <= 0.0 -> "трат пока нет"
                        pct != null -> if (pct <= 0) "↓ ${-pct}% к ${prevMonthDative(month.start)}" else "↑ $pct% к ${prevMonthDative(month.start)}"
                        else -> "записей: ${month.count}"
                    },
                    Modifier.weight(1f).fillMaxHeight(), icon = Icons.Filled.AccountBalanceWallet, iconColor = com.avtojournal.ui.Palette.money, tint = TileTint.MONEY,
                ) { onJournal() }
                Tile(
                    "Расход",
                    consumption?.let { "${Fmt.decimal(it)} л/100" } ?: "—",
                    if (consumption != null) "в среднем" else "нужно 2 полных бака",
                    Modifier.weight(1f).fillMaxHeight(), icon = Icons.Filled.LocalGasStation, iconColor = com.avtojournal.ui.Palette.fuel, tint = TileTint.FUEL,
                ) { onSoon(CarSection.STATS) }
            }
        }

        // ---------- последние записи ----------
        if (recent.isNotEmpty()) {
            item(key = "rec_t") {
                Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.weight(1f)) { HomeTitle("Последние записи") }
                    Text("Все →", color = Info, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onJournal).padding(4.dp))
                }
            }
            item(key = "recent") {
                Column(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().softCard()
                ) {
                    recent.forEachIndexed { i, r ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)))
                        RecordLine(
                            r, listOfNotNull(Fmt.date(r.date), r.liters?.takeIf { r.type == RecordType.FUEL }?.let { "${Fmt.decimal(it)} л" }),
                            0, currency, symbolOf,
                        ) { onOpenRecord(r.id) }
                    }
                }
            }
        }

        if (!hasRecords) {
            item { EmptyHint("Нажмите «+» внизу, чтобы записать первую заправку или ТО. Здесь появятся пробег, запас хода и подсказки.") }
        }
    }
}

/** «Возможно, скоро менять масло» + «Вписать пробег» (V42). */
@Composable
private fun AskOdometerCard(maybe: List<com.avtojournal.data.OdometerAsk.Maybe>, unit: String, modifier: Modifier, onOdometer: () -> Unit) {
    Column(modifier.fillMaxWidth().softCard().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.avtojournal.ui.IconTile(Icons.Filled.Speed, Warn, 38.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(com.avtojournal.data.OdometerAsk.title(maybe), fontWeight = FontWeight.Bold)
                Text(
                    "По вписанному пробегу ещё ${Fmt.number(maybe.first().kmLeft)} $unit. Уточните, сколько на приборе сейчас.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        com.avtojournal.ui.kit.OutlinedButton(onClick = onOdometer, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Вписать пробег") }
    }
}

private fun shortDate(t: Long): String = SimpleDateFormat("dd.MM", Locale.ROOT).format(Date(t))

/** «к ноябрю» — месяц перед [start]. */
private fun prevMonthDative(start: Long): String {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = start; add(java.util.Calendar.MONTH, -1) }
    return listOf("январю", "февралю", "марту", "апрелю", "маю", "июню", "июлю", "августу", "сентябрю", "октябрю", "ноябрю", "декабрю")[c.get(java.util.Calendar.MONTH)]
}

@Composable
private fun AttentionRow(title: String, value: String, bar: Color, valueColor: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(22.dp).clip(RoundedCornerShape(2.dp)).background(bar))
        Text(title, style = com.avtojournal.ui.nameStyle(), modifier = Modifier.weight(1f).padding(start = 10.dp, end = 8.dp), maxLines = com.avtojournal.ui.nameLines(), overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

/** Цветные плитки Главной (выбор владельца, V30): фон и рамка для светлой и тёмной темы. */
private enum class TileTint(val light: Pair<Color, Color>, val dark: Pair<Color, Color>) {
    MONEY(Color(0xFFDDF3FF) to Color(0xFFB9E4FB), Color(0xFF103248) to Color(0xFF1D4F6E)),
    FUEL(Color(0xFFDDF8E6) to Color(0xFFB7EBC8), Color(0xFF123A26) to Color(0xFF1F5C3C)),
}

private val HeroLight = Color(0xFF1A66E0)
private val HeroDark = Color(0xFF1B4B9B)

@Composable
private fun Tile(
    label: String, value: String, sub: String, modifier: Modifier,
    link: String? = null, valueColor: Color = Color.Unspecified, small: Boolean = false,
    icon: ImageVector? = null, iconColor: Color = Info, tint: TileTint? = null, onClick: () -> Unit,
) {
    val look = if (tint == null) null else if (isDark()) tint.dark else tint.light
    val shape = RoundedCornerShape(20.dp)
    Column(
        (if (look == null) modifier.softCard(20.dp) else modifier.clip(shape).background(look.first).border(1.5.dp, look.second, shape))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { com.avtojournal.ui.IconTile(icon, iconColor, 26.dp, bg = if (look == null) null else if (isDark()) Color.White.copy(alpha = 0.12f) else Color.White); Spacer(Modifier.width(7.dp)) }
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (link != null) {
            Text(link, color = Info, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        } else {
            AutoSizeText(
                value, style = if (small) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold, color = valueColor, minSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
            )
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (small) 2 else 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FirstStepsCard(
    steps: com.avtojournal.data.FirstSteps,
    onStep: (com.avtojournal.data.FirstStep) -> Unit,
    onHide: () -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Первые шаги · ${steps.count} из ${steps.total}", fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onHide) { Text("Скрыть") }
        }
        Row(Modifier.padding(end = 8.dp, bottom = 8.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surface)) {
            if (steps.count > 0) Box(Modifier.weight(steps.count.toFloat()).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            if (steps.count < steps.total) Spacer(Modifier.weight((steps.total - steps.count).toFloat()))
        }
        val list = if (open) com.avtojournal.data.FirstStep.entries else listOfNotNull(steps.next)
        list.forEach { st ->
            val done = st in steps.done
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = !done) { onStep(st) }.padding(vertical = 6.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (done) "✓" else "○", color = if (done) com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.OK) else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text(
                    (if (!open) "Дальше: " else "") + st.title,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (!done) Text("›", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
            }
        }
        Text(
            if (open) "свернуть" else "все шаги",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { open = !open }.padding(top = 4.dp, bottom = 2.dp, end = 8.dp),
        )
    }
}

@Composable
private fun HomeTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp),
    )
}

// ======================= Окно «+» =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(
    onRecord: (RecordType) -> Unit,
    /** Покупка в гараж: на склад или общий расход. */
    onStock: () -> Unit,
    onCost: () -> Unit,
    carName: String,
    onComplaint: () -> Unit,
    onOil: () -> Unit,
    onDismiss: () -> Unit,
    draft: com.avtojournal.data.Draft? = null,
    onDraft: (com.avtojournal.data.Draft) -> Unit = {},
) {
    var purchase by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        if (purchase) Column(Modifier.padding(bottom = 24.dp)) {
            Row(Modifier.padding(start = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { purchase = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад к выбору") }
                Text("Куда покупку?", style = MaterialTheme.typography.titleMedium)
            }
            SheetRow(Icons.Filled.DirectionsCar, Color(0xFF0F766E), "На эту машину", "$carName · расход пойдёт на неё") { onRecord(RecordType.PARTS) }
            SheetRow(Icons.Filled.Inventory2, com.avtojournal.ui.Palette.service, "В гараж, на склад", "поставлю потом", onStock)
            SheetRow(Icons.Filled.AccountBalanceWallet, Color(0xFF0369A1), "Общий расход", "не деталь: инструмент, перчатки", onCost)
        } else Column(Modifier.padding(bottom = 24.dp)) {
            Text("Что записать?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            // пока есть незаконченная — первой строкой, чтобы не набирать то же второй раз
            draft?.let { d ->
                val type = d.recordType()
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(com.avtojournal.ui.StatusColors.bg(com.avtojournal.data.Health.SOON)).clickable { onDraft(d) }.padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    com.avtojournal.ui.IconTile(type.icon, type.color, 38.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Продолжить незаконченную", fontWeight = FontWeight.Bold)
                        Text("${type.title} · ${Fmt.recent(d.savedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            SheetRow(Icons.Filled.LocalGasStation, com.avtojournal.ui.Palette.fuel, "Заправка", "литры, сумма, пробег") { onRecord(RecordType.FUEL) }
            SheetRow(Icons.Filled.Build, com.avtojournal.ui.Palette.service, "ТО, ремонт", "работа, запчасти, коды ошибок") { onRecord(RecordType.SERVICE) }
            SheetRow(Icons.Filled.ShoppingCart, Color(0xFF7C3AED), "Покупка", "на машину, в гараж или общий расход") { purchase = true }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetTile(Icons.Filled.ChatBubbleOutline, com.avtojournal.ui.Palette.repair, "Жалоба", "стучит, тянет…", Modifier.weight(1f), onComplaint)
                SheetTile(Icons.Filled.WaterDrop, com.avtojournal.ui.Palette.oil, "Долив масла", "сколько литров", Modifier.weight(1f), onOil)
            }
        }
    }
}

private fun com.avtojournal.data.Draft.recordType() = RecordType.entries.firstOrNull { it.name == type } ?: RecordType.OTHER

/** «Незаконченная запись» — на «Мои машины» (с неё открывается приложение) и на Главной машины (V41). */
@Composable
fun DraftCard(d: com.avtojournal.data.Draft, car: String?, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val container = LocalAppContainer.current
    val type = d.recordType()
    val currency = if (d.currency.isBlank()) container.settings.currency.value else container.settings.symbolOf(d.currency)
    var askDrop by remember { mutableStateOf(false) }
    if (askDrop) com.avtojournal.ui.ConfirmDialog(
        title = "Удалить незаконченную?",
        text = if (d.recordId == null) "«${d.title}» — набранное и снятые фото пропадут." else "Правки пропадут, сама запись «${d.title}» останется прежней.",
        onConfirm = { askDrop = false; container.repository.dropDraft(d) }, onDismiss = { askDrop = false },
    )
    Column(modifier.fillMaxWidth().softCard().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.avtojournal.ui.IconTile(type.icon, type.color, 40.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    if (d.recordId == null) "Незаконченная запись" else "Незаконченные правки", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                    color = com.avtojournal.ui.StatusColors.fg(com.avtojournal.data.Health.SOON),
                )
                Text(d.title, style = com.avtojournal.ui.nameStyle(), maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(car, d.amount.takeIf { it > 0 }?.let { Fmt.moneyShort(it, currency) }, d.photos.takeIf { it > 0 }?.let { "$it фото" }, Fmt.recent(d.savedAt)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpen, modifier = Modifier.weight(1f)) { Text("Продолжить", fontWeight = FontWeight.Bold) }
            com.avtojournal.ui.kit.OutlinedButton(onClick = { askDrop = true }) { Text("Удалить") }
        }
    }
}

@Composable
private fun SheetRow(
    icon: ImageVector, tint: Color, title: String, sub: String, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.avtojournal.ui.IconTile(icon, tint, 40.dp)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SheetTile(icon: ImageVector, tint: Color, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.avtojournal.ui.IconTile(icon, tint, 30.dp)
        Column(Modifier.padding(start = 8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

// ======================= Жалоба и долив масла =======================

@Composable
fun ComplaintDialog(initial: Complaint, exists: Boolean, unit: String, onSave: (Complaint) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial.text) }
    var notes by remember { mutableStateOf(initial.notes) }
    var resolved by remember { mutableStateOf(initial.resolved) }
    var askDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exists) "Жалоба" else "Жалоба к мастеру") },
        text = {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    text, { text = it }, label = { Text("Что беспокоит") },
                    placeholder = { Text("Стучит справа на кочках") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(notes, { notes = it }, label = { Text("Подробности (когда, при каких условиях)") })
                Text(
                    "Заметили ${Fmt.date(initial.date)}" + (initial.odometer?.let { " на ${Fmt.number(it)} $unit" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (exists) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { resolved = !resolved }) {
                        Checkbox(resolved, { resolved = it })
                        Text("Решено")
                    }
                    TextButton(onClick = { askDelete = true }) { Text("Удалить жалобу", color = MaterialTheme.colorScheme.error) }
                } else {
                    Text(
                        "Покажите список мастеру. После ремонта отметьте жалобу в записи — она закроется.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = {
                onSave(
                    initial.copy(
                        text = text.trim(), notes = notes.trim(), resolved = resolved,
                        resolvedDate = if (resolved) initial.resolvedDate ?: now() else null,
                        resolvedRecordId = if (resolved) initial.resolvedRecordId else null,
                    )
                )
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
    if (askDelete) ConfirmDialog(title = "Удалить жалобу?", text = "«$text» будет удалена.", onConfirm = onDelete, onDismiss = { askDelete = false })
}

@Composable
fun OilDialog(lastOdometer: Int, unit: String, currency: String, onSave: (Double, Double, Int?) -> Unit, onDismiss: () -> Unit) {
    var liters by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var odo by remember { mutableStateOf("") }
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Долив масла") },
        text = {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(liters, { liters = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("Сколько долили") }, suffix = { Text("л") }, singleLine = true, keyboardOptions = dec)
                OutlinedTextField(odo, { odo = it.filter(Char::isDigit) }, label = { Text("Пробег") }, suffix = { Text(unit) }, singleLine = true,
                    supportingText = if (lastOdometer > 0) ({ Text("Последний: ${Fmt.number(lastOdometer)}") }) else null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(cost, { cost = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("Стоимость (необязательно)") }, suffix = { Text(currency) }, singleLine = true, keyboardOptions = dec)
                Text(
                    "Приложение посчитает расход масла на 1000 $unit и подскажет, если он растёт.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = (parseDouble(liters) ?: 0.0) > 0, onClick = {
                onSave(parseDouble(liters) ?: 0.0, parseDouble(cost) ?: 0.0, parseInt(odo))
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

// ======================= План =======================

enum class PlanPage(val title: String) { MAINTENANCE("Регламент"), BUDGET("Бюджет"), COMPLAINTS("Жалобы") }

@Composable
fun PlanHeader(page: PlanPage, openComplaints: Int, onPage: (PlanPage) -> Unit) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlanPage.entries.forEach { p ->
            FilterChip(
                selected = page == p, onClick = { onPage(p) },
                label = {
                    AutoSizeText(
                        if (p == PlanPage.COMPLAINTS && openComplaints > 0) "${p.title} · $openComplaints" else p.title,
                        style = MaterialTheme.typography.labelLarge, minSize = 9.sp,
                    )
                },
            )
        }
    }
}

@Composable
fun RecommendedCards(list: List<Recommended>, onSetup: (Recommended) -> Unit) {
    if (list.isEmpty()) return
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Рекомендуемые", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        list.forEach { r ->
            Row(
                Modifier.fillMaxWidth().softCard().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.question, fontWeight = FontWeight.SemiBold)
                    Text(
                        com.avtojournal.data.HomeLogic.intervalText(r.km, r.months, "км"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onSetup(r) }) { Text("Настроить") }
            }
        }
    }
}

@Composable
fun BudgetView(b: Budget, currency: String, onAddMaintenance: () -> Unit) {
    val months = remember { (0..11).map { Fmt.month(com.avtojournal.data.MonthSummaries.monthStart(it)).take(3) } }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Column(Modifier.fillMaxWidth().softCard().padding(14.dp)) {
                Text("Бюджет на 12 месяцев", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("~${Fmt.money(b.total, currency)}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (b.total > 0) Text("откладывайте ~${Fmt.money(b.total / 12, currency)} в месяц", style = MaterialTheme.typography.bodySmall)
                b.fuelPerMonth?.let { Text("плюс топливо ~${Fmt.money(it, currency)} в месяц", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val max = b.perMonth.maxOrNull()?.takeIf { it > 0 } ?: 1.0
                Row(Modifier.fillMaxWidth().height(56.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                    b.perMonth.forEach { v ->
                        Box(
                            Modifier.weight(1f).fillMaxHeight((v / max).toFloat().coerceAtLeast(0.04f))
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (v == b.perMonth.max() && v > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    months.forEach { m -> Text(m, fontSize = 8.sp, modifier = Modifier.weight(1f), maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        if (b.items.isEmpty()) {
            item {
                EmptyHint("Бюджет складывается из регламента и документов со сроком. Отметьте в регламенте, когда что делали последний раз, — и здесь появится прогноз трат.")
                TextButton(onClick = onAddMaintenance) { Text("Открыть регламент") }
            }
        }
        items(b.items) { i ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(i.title)
                    Text("${Fmt.month(i.date)} · ${i.source}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(i.cost?.let { "~${Fmt.money(it, currency)}" } ?: "цена ?", fontWeight = FontWeight.SemiBold)
            }
        }
        if (b.unknown > 0) {
            item {
                Text(
                    "«цена ?» — ещё не было записи с этой работой. После первой записи цена подставится сама.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun ComplaintsView(list: List<Complaint>, unit: String, onAdd: () -> Unit, onEdit: (Complaint) -> Unit) {
    var showResolved by rememberSaveable { mutableStateOf(false) }
    val open = list.filter { !it.resolved }
    val done = list.filter { it.resolved }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
        item { AddRowButton("Добавить жалобу", onAdd, Modifier.padding(16.dp)) }
        if (list.isEmpty()) {
            item {
                EmptyHint(
                    "Заметили, что что-то стучит или тянет? Запишите сразу — жалобы копятся здесь. " +
                        "На СТО откройте этот список и покажите мастеру. После ремонта отметьте жалобу в записи."
                )
            }
        }
        items(open, key = { it.id }) { c -> ComplaintRow(c, unit) { onEdit(c) } }
        if (done.isNotEmpty()) {
            item {
                TextButton(onClick = { showResolved = !showResolved }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(if (showResolved) "Скрыть решённые" else "Решённые: ${done.size}")
                }
            }
            if (showResolved) items(done, key = { it.id }) { c -> ComplaintRow(c, unit) { onEdit(c) } }
        }
    }
}

@Composable
private fun ComplaintRow(c: Complaint, unit: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text(
            c.text, fontWeight = FontWeight.SemiBold,
            textDecoration = if (c.resolved) TextDecoration.LineThrough else null,
            color = if (c.resolved) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            listOfNotNull(
                "с ${Fmt.date(c.date)}",
                c.odometer?.let { "${Fmt.number(it)} $unit" },
                if (c.resolved) c.resolvedDate?.let { "решено ${Fmt.date(it)}" } ?: "решено" else null,
                c.notes.ifBlank { null },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ======================= Итоги месяца =======================

@Composable
fun MonthTab(build: (Int) -> MonthSummary, vehicle: Vehicle, currency: String, unit: String) {
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val m = remember(offset, build) { build(offset) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.tourTarget("month_head"), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Предыдущий месяц") }
            Text(Fmt.month(m.start), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { if (offset < 0) offset++ }, enabled = offset < 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Следующий месяц") }
        }
        if (m.count == 0) {
            EmptyHint("В этом месяце записей нет.")
            return@Column
        }
        MonthCard {
            Text("Потрачено", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Fmt.moneyR(m.total, currency), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            fun cmp(o: Double?, label: String) = o?.takeIf { it > 0 }?.let {
                val d = m.total - it
                "${if (d >= 0) "на ${Fmt.moneyR(d, currency)} больше" else "на ${Fmt.moneyR(-d, currency)} меньше"}, чем $label"
            }
            listOfNotNull(cmp(m.prevMonth, "в прошлом месяце"), cmp(m.sameMonthLastYear, "в этом месяце год назад")).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }
        MonthCard {
            Text("Из чего сложилось", style = MaterialTheme.typography.titleSmall)
            m.byType.forEach { (t, v) ->
                Row(Modifier.padding(top = 4.dp)) { Text(t.title, modifier = Modifier.weight(1f)); Text(Fmt.moneyR(v, currency), fontWeight = FontWeight.SemiBold) }
            }
            m.biggest?.let { b ->
                Text("Самая крупная трата: ${b.title} — ${Fmt.moneyR(b.cost, currency)} (${Fmt.date(b.date)})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (m.km != null) {
            MonthCard {
                Text("Пробег", style = MaterialTheme.typography.titleSmall)
                val days = ((m.end - m.start) / DAY_MS).toInt().coerceAtLeast(1)
                Text("${Fmt.number(m.km)} $unit · ~${Fmt.number(m.km / days)} $unit в день")
                // при маленьком пробеге цена километра получается пугающей и неверной — не показываем
                m.costPerKm?.takeIf { m.km >= 300 }?.let { Text("Каждый $unit обошёлся в ${Fmt.money2(it, currency)}", style = MaterialTheme.typography.bodySmall) }
            }
        }
        if (m.prices.isNotEmpty()) {
            MonthCard {
                Text("Цена топлива", style = MaterialTheme.typography.titleSmall)
                m.prices.forEach { p ->
                    val name = if (vehicle.isBiFuel) vehicle.fuelName(p.kind) else (vehicle.fuelType.ifBlank { "Топливо" })
                    val ch = listOfNotNull(
                        p.monthPct?.let { "${if (it >= 0) "+" else ""}$it% за месяц" },
                        p.yearPct?.let { "${if (it >= 0) "+" else ""}$it% за год" },
                    ).joinToString(", ")
                    // название топлива и цена в одной строке, изменения — строкой ниже:
                    // иначе при крупном шрифте длинная цена сжимала «Дизель» в столбик
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Text(Fmt.money2(p.price, currency) + "/л", fontWeight = FontWeight.SemiBold)
                    }
                    if (ch.isNotBlank()) Text(ch, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                m.cheapest?.let { c ->
                    Text("Самая выгодная АЗС: ${c.name} — ${Fmt.money2(c.avgPrice, currency)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                }
                m.saving?.takeIf { it >= 100 }?.let { s ->
                    Text("Заправляясь только там, сэкономили бы ~${Fmt.moneyR(s, currency)}", style = MaterialTheme.typography.bodySmall, color = Color(0xFF2E7D32))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MonthCard(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().softCard().padding(14.dp)) { content() }
}
