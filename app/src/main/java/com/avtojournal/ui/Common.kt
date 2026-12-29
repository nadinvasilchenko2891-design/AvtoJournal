package com.avtojournal.ui

import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.DiscFull
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.OilBarrel
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalCarWash
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TireRepair
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.avtojournal.AppContainer
import com.avtojournal.data.RecordType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer не задан") }

/** Создаёт ViewModel с доступом к контейнеру зависимостей. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: (AppContainer) -> VM,
): VM {
    val c = LocalAppContainer.current
    return viewModel(key = key, factory = viewModelFactory { initializer { create(c) } })
}

object Fmt {
    private val ru = Locale("ru")
    private val dateTime = SimpleDateFormat("dd.MM.yyyy  HH:mm", ru)
    private val date = SimpleDateFormat("dd.MM.yyyy", ru)
    private val time = SimpleDateFormat("HH:mm", ru)
    private val month = SimpleDateFormat("LLLL yyyy", ru)
    private val fileStamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", ru)

    fun dateTime(t: Long): String = dateTime.format(Date(t))
    fun date(t: Long): String = date.format(Date(t))
    /** «сегодня, 14:20» / «28.12.2026, 14:20». */
    fun recent(t: Long): String = (if (date(t) == date(System.currentTimeMillis())) "сегодня" else date(t)) + ", " + time(t)
    fun time(t: Long): String = time.format(Date(t))
    fun month(t: Long): String = month.format(Date(t)).replaceFirstChar { it.titlecase(ru) }
    fun fileStamp(t: Long): String = fileStamp.format(Date(t))

    fun money(v: Double, currency: String): String {
        val s = if (v % 1.0 == 0.0) String.format(ru, "%,.0f", v) else String.format(ru, "%,.2f", v)
        return "$s $currency"
    }

    fun number(v: Int): String = String.format(ru, "%,d", v)

    /** Деньги без копеек: 5 966 ₴ — для итогов и статистики. */
    fun moneyR(v: Double, currency: String): String = String.format(ru, "%,.0f", Math.round(v).toDouble()) + " " + currency

    /** Деньги в списках: без копеек (3 200 ₴); мелочь до 10 — как есть (4,50 ₴). Ноль — пусто: бесплатный осмотр не «0 ₴». */
    fun moneyShort(v: Double, currency: String): String = when {
        v == 0.0 -> ""
        Math.abs(v) < 10 -> money(v, currency)
        else -> moneyR(v, currency)
    }

    /** Деньги всегда с копейками: 2,35 ₴ — для цены литра и стоимости км. */
    fun money2(v: Double, currency: String): String = String.format(ru, "%,.2f", v) + " " + currency

    /** Дробное число без лишних нулей: 9,4 / 45 / 0,75 */
    fun decimal(v: Double): String {
        val s = String.format(ru, "%.2f", v).trimEnd('0').trimEnd(',', '.')
        return s.ifEmpty { "0" }
    }
}

/** Разбор чисел, введённых пользователем («1 250,50» → 1250.5). */
fun parseDouble(s: String): Double? =
    s.filterNot { it.isWhitespace() || it == ' ' || it == ' ' }
        .replace(',', '.')
        .takeIf { it.isNotBlank() }
        ?.toDoubleOrNull()

fun parseInt(s: String): Int? = s.filter { it.isDigit() }.takeIf { it.isNotBlank() }?.toIntOrNull()

fun Double.asInput(): String {
    val r = Math.round(this * 100) / 100.0
    return if (r % 1.0 == 0.0) r.toLong().toString() else r.toString()
}

/** Сумма записи: «1 250 ₴» или «500 лей» (если запись в иностранной валюте). */
fun recordMoney(r: com.avtojournal.data.CarRecord, main: String, symbolOf: (String) -> String): String =
    if (r.isForeign) Fmt.money(r.amountOriginal ?: 0.0, symbolOf(r.currency)) else Fmt.money(r.cost, main)

/** То же для списков: без копеек, ноль — пусто. Точная сумма — внутри записи. */
fun recordMoneyShort(r: com.avtojournal.data.CarRecord, main: String, symbolOf: (String) -> String): String =
    if (r.isForeign) Fmt.moneyShort(r.amountOriginal ?: 0.0, symbolOf(r.currency)) else Fmt.moneyShort(r.cost, main)

/** Число не отрывается от своего слова: «7 дней» всегда на одной строке. */
fun glueNumbers(s: String): String = s.replace(Regex("(\\d) (?=\\p{L})"), "$1\u00A0")

val RecordType.icon: ImageVector
    get() = when (this) {
        RecordType.REPAIR -> Icons.Filled.Handyman
        RecordType.SERVICE -> Icons.Filled.Build
        RecordType.PARTS -> Icons.Filled.Settings
        RecordType.FUEL -> Icons.Filled.LocalGasStation
        RecordType.DIAG -> Icons.Filled.Memory
        RecordType.OIL -> Icons.Filled.WaterDrop
        RecordType.TIRES -> Icons.Filled.TireRepair
        RecordType.WASH -> Icons.Filled.LocalCarWash
        RecordType.INSURANCE -> Icons.Filled.Security
        RecordType.FINE -> Icons.Filled.Gavel
        RecordType.INSPECTION -> Icons.Filled.Checklist
        RecordType.ACCIDENT -> Icons.Filled.CarCrash
        RecordType.OTHER -> Icons.Filled.Receipt
    }

/**
 * Цвет категории: одна палитра на всё приложение (журнал, главная, статистика, фильтры, форма).
 * Красный/оранжевый/зелёный статусов сюда не входят — они только для сроков (StatusColors).
 */
object Palette {
    val fuel = Color(0xFF16A34A)
    val service = Color(0xFF2563EB)
    val repair = Color(0xFFF97316)
    val wash = Color(0xFF0891B2)
    val tires = Color(0xFF475569)
    val oil = Color(0xFFA16207)
    val gearOil = Color(0xFF92400E)
    val docs = Color(0xFF4F46E5)
    val parts = Color(0xFF7C3AED)
    val diag = Color(0xFF0D9488)
    val filter = Color(0xFF65A30D)
    val air = Color(0xFF0D9488)
    val coolant = Color(0xFF0284C7)
    val money = Color(0xFF0EA5E9)
    val winter = Color(0xFF2563EB)
    val summer = Color(0xFFF59E0B)
    val battery = Color(0xFF22C55E)
    val brakes = Color(0xFFBE185D)
    val other = Color(0xFF64748B)
}

val RecordType.color: Color
    get() = when (this) {
        RecordType.REPAIR -> Palette.repair
        RecordType.SERVICE -> Palette.service
        RecordType.PARTS -> Palette.parts
        RecordType.FUEL -> Palette.fuel
        RecordType.DIAG -> Palette.diag
        RecordType.OIL -> Palette.oil
        RecordType.TIRES -> Palette.tires
        RecordType.WASH -> Palette.wash
        RecordType.INSURANCE -> Palette.docs
        RecordType.FINE -> Color(0xFFBE185D)
        RecordType.INSPECTION -> Palette.filter
        RecordType.ACCIDENT -> Color(0xFFE11D48)
        RecordType.OTHER -> Palette.other
    }

/** Мягкий фон и плотный цвет значка для категории (в тёмной теме — тёмный фон, светлый значок). */
@androidx.compose.runtime.Composable
fun softColors(color: Color): Pair<Color, Color> = if (com.avtojournal.ui.kit.isDark())
    lerp(Color(0xFF182233), color, 0.34f) to lerp(color, Color.White, 0.5f)
else // светлые цвета (жёлтый, салатовый) на мягком фоне темнее — иначе значок не виден
    lerp(Color.White, color, 0.16f) to lerp(color, Color.Black, if (color.luminance() > 0.22f) 0.32f else 0.12f)

/** Плашка категории: мягкий фон того же цвета и плотный значок. */
@androidx.compose.runtime.Composable
fun IconTile(icon: ImageVector, color: Color, size: androidx.compose.ui.unit.Dp = 38.dp, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier, bg: Color? = null) {
    val (soft, fg) = softColors(color)
    androidx.compose.foundation.layout.Box(
        modifier.size(size).background(bg ?: soft, androidx.compose.foundation.shape.RoundedCornerShape(size * 0.32f)),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) { androidx.compose.material3.Icon(icon, null, tint = fg, modifier = androidx.compose.ui.Modifier.size(size * 0.58f)) }
}

/** Значок и цвет по названию пункта регламента или запчасти («Масло в МКПП», «Воздушный фильтр»…). */
fun itemVisual(kind: com.avtojournal.data.ItemKind): Pair<ImageVector, Color> = when (kind) {
    com.avtojournal.data.ItemKind.GEAR_OIL -> Icons.Filled.OilBarrel to Palette.gearOil
    com.avtojournal.data.ItemKind.OIL -> Icons.Filled.WaterDrop to Palette.oil
    com.avtojournal.data.ItemKind.COOLANT -> Icons.Filled.Thermostat to Palette.coolant
    com.avtojournal.data.ItemKind.AIR -> Icons.Filled.Air to Palette.air
    com.avtojournal.data.ItemKind.FILTER -> Icons.Filled.FilterAlt to Palette.filter
    com.avtojournal.data.ItemKind.BRAKES -> Icons.Filled.DiscFull to Palette.brakes
    com.avtojournal.data.ItemKind.TIRES -> Icons.Filled.TireRepair to Palette.tires
    com.avtojournal.data.ItemKind.BATTERY -> Icons.Filled.BatteryChargingFull to Palette.battery
    com.avtojournal.data.ItemKind.SPARK -> Icons.Filled.ElectricBolt to Palette.summer
    com.avtojournal.data.ItemKind.INSPECTION -> Icons.Filled.Checklist to Palette.filter
    com.avtojournal.data.ItemKind.WASH -> Icons.Filled.LocalCarWash to Palette.wash
    com.avtojournal.data.ItemKind.PART -> Icons.Filled.Settings to Palette.parts
    com.avtojournal.data.ItemKind.SERVICE -> Icons.Filled.Build to Palette.service
}
