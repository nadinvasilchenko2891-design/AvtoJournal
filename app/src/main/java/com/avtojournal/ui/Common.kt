package com.avtojournal.ui

import androidx.compose.material.icons.Icons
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
    fun time(t: Long): String = time.format(Date(t))
    fun month(t: Long): String = month.format(Date(t)).replaceFirstChar { it.titlecase(ru) }
    fun fileStamp(t: Long): String = fileStamp.format(Date(t))

    fun money(v: Double, currency: String): String {
        val s = if (v % 1.0 == 0.0) String.format(ru, "%,.0f", v) else String.format(ru, "%,.2f", v)
        return "$s $currency"
    }

    fun number(v: Int): String = String.format(ru, "%,d", v)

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

val RecordType.icon: ImageVector
    get() = when (this) {
        RecordType.REPAIR -> Icons.Filled.Handyman
        RecordType.SERVICE -> Icons.Filled.Build
        RecordType.PARTS -> Icons.Filled.Inventory2
        RecordType.FUEL -> Icons.Filled.LocalGasStation
        RecordType.DIAG -> Icons.Filled.Memory
        RecordType.OIL -> Icons.Filled.OilBarrel
        RecordType.TIRES -> Icons.Filled.TireRepair
        RecordType.WASH -> Icons.Filled.LocalCarWash
        RecordType.INSURANCE -> Icons.Filled.Security
        RecordType.FINE -> Icons.Filled.Gavel
        RecordType.INSPECTION -> Icons.Filled.Checklist
        RecordType.ACCIDENT -> Icons.Filled.ReportProblem
        RecordType.OTHER -> Icons.Filled.Receipt
    }

val RecordType.color: Color
    get() = when (this) {
        RecordType.REPAIR -> Color(0xFFE53935)
        RecordType.SERVICE -> Color(0xFF1E88E5)
        RecordType.PARTS -> Color(0xFF8E24AA)
        RecordType.FUEL -> Color(0xFF43A047)
        RecordType.DIAG -> Color(0xFF00897B)
        RecordType.OIL -> Color(0xFFB45309)
        RecordType.TIRES -> Color(0xFF546E7A)
        RecordType.WASH -> Color(0xFF00ACC1)
        RecordType.INSURANCE -> Color(0xFF3949AB)
        RecordType.FINE -> Color(0xFFF4511E)
        RecordType.INSPECTION -> Color(0xFF7CB342)
        RecordType.ACCIDENT -> Color(0xFFC62828)
        RecordType.OTHER -> Color(0xFF757575)
    }
