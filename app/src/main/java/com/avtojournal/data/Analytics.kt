package com.avtojournal.data

import java.util.Calendar
import kotlin.math.max
import kotlin.math.roundToInt

const val DAY_MS = 24L * 60 * 60 * 1000

/** Где вписан показанный пробег. */
sealed interface OdometerSource {
    /** Вписан через «Обновить» или уведомление; [left] — что останется, если убрать. */
    data class Reading(val id: String, val left: OdometerInfo) : OdometerSource
    data class Record(val id: String, val title: String) : OdometerSource
    /** Вписан при добавлении машины. */
    data object Initial : OdometerSource
}

/**
 * Оценка пробега без GPS: берём все известные точки (записи, отдельные показания,
 * начальный пробег) и считаем средний пробег в день.
 */
data class OdometerInfo(
    /** Наибольший известный пробег. */
    val lastOdometer: Int,
    /** Когда он был известен. */
    val lastDate: Long,
    /** Средний пробег в день, null — мало данных. */
    val kmPerDay: Double?,
    /** Дата последнего внесения любых данных о пробеге. */
    val lastEntryDate: Long,
) {
    /**
     * ПРИКИДКА: последний известный + средний пробег в день × прошедшие дни. Только для вопроса о пробеге
     * ([OdometerAsk]), запаса хода и бюджета. Как пробег не показывать, не сохранять, сроки от неё не считать (V42).
     * Прибавляем не больше [MAX_EXTRAPOLATION_DAYS] дней: если машина стояла или пробег давно не вписывали,
     * оценка не «уезжает» на тысячи км и не зажигает ложные просрочки ТО (приложение просит обновить пробег).
     */
    fun estimate(at: Long = now()): Int {
        val rate = kmPerDay ?: return lastOdometer
        val days = (max(0L, at - lastDate).toDouble() / DAY_MS).coerceAtMost(MAX_EXTRAPOLATION_DAYS.toDouble())
        return lastOdometer + (rate * days).roundToInt()
    }

    /** Сколько дней пробег не вписывали (ни запись с пробегом, ни показание). */
    fun daysSinceEntry(at: Long = now()): Int = if (lastEntryDate <= 0L) 0 else (max(0L, at - lastEntryDate) / DAY_MS).toInt()

    /** Сколько дней назад вписан показанный пробег — по календарю: вчера вечером = 1. */
    fun daysAgo(at: Long = now()): Int = OdometerAsk.nights(lastDate, at)

    /** Пробег, вписанный сегодня: его можно поставить в осмотр или ДТП. Старый — нельзя, машина уже уехала. */
    fun enteredToday(at: Long = now()): Int? = lastOdometer.takeIf { hasData && daysAgo(at) == 0 }

    /** Намного больше последнего — похоже на лишнюю цифру. */
    fun tooFar(odometer: Int, at: Long = now()): Boolean {
        if (!hasData) return false
        val days = max(1.0, (at - lastDate).toDouble() / DAY_MS)
        return odometer - lastOdometer > max(2000.0, days * max(kmPerDay ?: 100.0, 100.0) * 3)
    }

    val hasData get() = lastOdometer > 0

    companion object {
        /** Откуда взялся показанный пробег — чтобы неверный можно было убрать (4.51.0). */
        fun source(info: OdometerInfo, vehicle: Vehicle?, records: List<CarRecord>, readings: List<OdometerReading>): OdometerSource? {
            if (!info.hasData) return null
            readings.firstOrNull { it.odometer == info.lastOdometer && it.date == info.lastDate }?.let { r ->
                return OdometerSource.Reading(r.id, compute(vehicle, records, readings.filter { it.id != r.id }))
            }
            records.firstOrNull { it.odometer == info.lastOdometer && it.date == info.lastDate }?.let { r ->
                return OdometerSource.Record(r.id, r.title.ifBlank { r.type.title })
            }
            return if (vehicle?.initialOdometer == info.lastOdometer) OdometerSource.Initial else null
        }

        /** Дольше этого срока без новых данных пробег не прибавляем. */
        const val MAX_EXTRAPOLATION_DAYS = 60

        fun compute(vehicle: Vehicle?, records: List<CarRecord>, readings: List<OdometerReading>): OdometerInfo {
            val points = ArrayList<Pair<Long, Int>>()
            records.forEach { r -> r.odometer?.let { points += r.date to it } }
            readings.forEach { points += it.date to it.odometer }
            vehicle?.initialOdometer?.let { points += vehicle.createdAt to it }
            if (points.isEmpty()) return OdometerInfo(0, vehicle?.createdAt ?: now(), null, vehicle?.createdAt ?: 0L)

            val last = points.maxWith(compareBy<Pair<Long, Int>> { it.second }.thenBy { it.first })
            val lastEntry = points.maxOf { it.first }

            // Берём точки за последний год до последней известной
            fun rateFor(windowDays: Long, minSpanDays: Long): Double? {
                val from = last.first - windowDays * DAY_MS
                val window = points.filter { it.first in from..last.first && it.second <= last.second }
                if (window.size < 2) return null
                val first = window.minBy { it.first }
                val spanDays = (last.first - first.first).toDouble() / DAY_MS
                if (spanDays < minSpanDays) return null
                val km = last.second - first.second
                if (km <= 0) return null
                return km / spanDays
            }
            val rate = rateFor(365, 14) ?: rateFor(3650, 7)
            return OdometerInfo(last.second, last.first, rate, lastEntry)
        }
    }
}

enum class DueStatus { OK, SOON, OVERDUE, UNKNOWN, DISABLED, DONE }

data class DueInfo(
    val dueOdometer: Int?,
    val dueDate: Long?,
    val kmLeft: Int?,
    val daysLeft: Int?,
    val status: DueStatus,
)

object Maintenance {
    fun addMonths(time: Long, months: Int): Long =
        Calendar.getInstance().apply { timeInMillis = time; add(Calendar.MONTH, months) }.timeInMillis

    /** Когда следующее обслуживание по пункту регламента («что наступит раньше»). */
    fun due(item: MaintenanceItem, currentOdometer: Int, nowMs: Long = now()): DueInfo {
        if (item.oneTime && item.done) return DueInfo(null, null, null, null, DueStatus.DONE)
        if (!item.enabled) return DueInfo(null, null, null, null, DueStatus.DISABLED)
        val dueOdo = if (item.oneTime) item.dueOdometer
        else if (item.intervalKm != null && item.lastDoneOdometer != null) item.lastDoneOdometer + item.intervalKm else null
        val dueDate = if (item.oneTime) item.dueDate
        else if (item.intervalMonths != null && item.lastDoneDate != null) addMonths(item.lastDoneDate, item.intervalMonths) else null
        if (dueOdo == null && dueDate == null) return DueInfo(null, null, null, null, DueStatus.UNKNOWN)

        val kmLeft = dueOdo?.let { it - currentOdometer }
        val daysLeft = dueDate?.let { ((it - nowMs).toDouble() / DAY_MS).let { d -> kotlin.math.floor(d).toInt() } }
        val status = when {
            (kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft < 0) -> DueStatus.OVERDUE
            (kmLeft != null && kmLeft <= item.notifyKm) || (daysLeft != null && daysLeft <= item.notifyDays) -> DueStatus.SOON
            else -> DueStatus.OK
        }
        return DueInfo(dueOdo, dueDate, kmLeft, daysLeft, status)
    }

    const val OIL_TITLE = "Замена масла и фильтра"
    /** Так этот же пункт назывался в типовом регламенте до 4.42.0 — и получалось два масла. */
    const val OIL_TITLE_OLD = "Моторное масло и масляный фильтр"

    private fun MaintenanceItem.isNamed(name: String) = !oneTime && title.trim().equals(name, ignoreCase = true)

    /** Что получилось из старых пунктов про масло: какой остаётся, какие убрать. */
    data class OilMerge(val keep: MaintenanceItem, val remove: List<MaintenanceItem>)

    /**
     * Одно масло в плане машины (владелец, 27.12). Старое название — переименовать; есть оба — слить в один пункт:
     * последняя замена — самая поздняя (дата и пробег вместе), интервал — от того, по которому считались сроки,
     * набор запчастей и заметки не теряем. Своих названий («Масло двигателя») не трогаем. null — менять нечего.
     */
    fun mergeOil(items: List<MaintenanceItem>): OilMerge? {
        val old = items.filter { it.isNamed(OIL_TITLE_OLD) }
        if (old.isEmpty()) return null
        val all = items.filter { it.isNamed(OIL_TITLE) } + old
        // при равенстве — первый: пункт с новым названием
        val main = all.maxWith(compareBy({ if (it.lastDoneDate != null || it.lastDoneOdometer != null) 1 else 0 }, { it.lastDoneDate ?: 0L }, { it.lastDoneOdometer ?: 0 }))
        val keep = main.copy(
            title = OIL_TITLE, enabled = all.any { it.enabled },
            kitJson = main.kitJson.ifBlank { all.firstOrNull { it.kitJson.isNotBlank() }?.kitJson.orEmpty() },
            notes = (listOf(main) + (all - main)).map { it.notes.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n"),
        )
        return OilMerge(keep, all.filter { it.id != main.id })
    }

    /** Типовой регламент — можно добавить одной кнопкой и потом отредактировать. */
    fun template(vehicle: Vehicle): List<MaintenanceItem> {
        val v = vehicle.id
        val list = mutableListOf(
            MaintenanceItem(vehicleId = v, title = OIL_TITLE, intervalKm = 10_000, intervalMonths = 12),
            MaintenanceItem(vehicleId = v, title = "Воздушный фильтр", intervalKm = 20_000, intervalMonths = 24),
            MaintenanceItem(vehicleId = v, title = "Салонный фильтр", intervalKm = 15_000, intervalMonths = 12),
            MaintenanceItem(vehicleId = v, title = "Топливный фильтр", intervalKm = 40_000, intervalMonths = 48),
            MaintenanceItem(vehicleId = v, title = "Свечи зажигания", intervalKm = 30_000, intervalMonths = 36),
            MaintenanceItem(vehicleId = v, title = "Тормозная жидкость", intervalMonths = 24),
            MaintenanceItem(vehicleId = v, title = "Антифриз", intervalKm = 60_000, intervalMonths = 48),
            MaintenanceItem(vehicleId = v, title = "Ремень ГРМ", intervalKm = 60_000, intervalMonths = 60),
            MaintenanceItem(vehicleId = v, title = "Масло в КПП", intervalKm = 60_000),
            MaintenanceItem(vehicleId = v, title = "Проверка тормозных колодок", intervalKm = 15_000, intervalMonths = 12),
        )
        if (vehicle.fuelType.contains("Дизель", ignoreCase = true)) {
            list.removeAll { it.title == "Свечи зажигания" }
        }
        if (vehicle.isBiFuel) {
            list += MaintenanceItem(vehicleId = v, title = "Фильтры ГБО (жидкой и паровой фазы)", intervalKm = 10_000, intervalMonths = 12)
            list += MaintenanceItem(vehicleId = v, title = "Регулировка / диагностика ГБО", intervalKm = 20_000, intervalMonths = 12)
        }
        return list
    }
}

/** Статистика расхода по одному виду топлива (метод «от полного до полного бака»). */
data class FuelStats(
    val kind: Int,
    val points: List<Pair<Long, Double>>, // дата → л/100 км
    val avgConsumption: Double?,          // л/100 км
    val totalLiters: Double,
    val totalCost: Double,
    val avgPrice: Double?,                // цена литра
)

data class FuelSummary(
    val stats: List<FuelStats>,
    /** Стоимость топлива на 1 км (все виды топлива). */
    val fuelCostPerKm: Double?,
    /** Общая стоимость 1 км (все расходы). */
    val totalCostPerKm: Double?,
    /** Оценка экономии от ГБО (если указан базовый расход). */
    val lpgSavings: Double?,
    val distance: Int,
)

object Fuel {
    fun stats(records: List<CarRecord>, kind: Int): FuelStats {
        val fills = records
            .filter { it.type == RecordType.FUEL && it.fuelKind == kind && it.odometer != null && (it.liters ?: 0.0) > 0 }
            .sortedWith(compareBy<CarRecord> { it.odometer }.thenBy { it.date })
        val all = records.filter { it.type == RecordType.FUEL && it.fuelKind == kind }
        // заправки без пробега: литры добавляем к следующей заправке с пробегом, иначе расход вышел бы меньше настоящего
        val noOdo = HashMap<String, MutableList<CarRecord>>()
        all.filter { it.odometer == null && (it.liters ?: 0.0) > 0 }.forEach { r ->
            fills.firstOrNull { it.date >= r.date }?.let { noOdo.getOrPut(it.id) { ArrayList() } += r }
        }
        val totalLiters = all.sumOf { it.liters ?: 0.0 }
        val totalCost = all.sumOf { it.cost }

        val points = ArrayList<Pair<Long, Double>>()
        var lastFull: Int? = null
        var acc = 0.0
        var segLiters = 0.0
        var segKm = 0
        for (f in fills) {
            val odo = f.odometer ?: continue
            val between = noOdo[f.id].orEmpty()
            if (f.missedPrevious || between.any { it.missedPrevious }) {
                // прошлую заправку забыли записать: участок до этой заправки не считаем
                lastFull = if (f.fullTank) odo else null
                acc = 0.0
                continue
            }
            if (lastFull == null) {
                if (f.fullTank) { lastFull = odo; acc = 0.0 }
                continue
            }
            acc += (f.liters ?: 0.0) + between.sumOf { it.liters ?: 0.0 }
            if (f.fullTank) {
                val dist = odo - lastFull
                if (dist > 0) {
                    points += f.date to acc / dist * 100.0
                    segLiters += acc
                    segKm += dist
                }
                lastFull = odo
                acc = 0.0
            }
        }
        val avg = if (segKm > 0) segLiters / segKm * 100.0 else null
        val pricedLiters = all.filter { (it.liters ?: 0.0) > 0 && it.cost > 0 }
        val avgPrice = if (pricedLiters.isNotEmpty())
            pricedLiters.sumOf { it.cost } / pricedLiters.sumOf { it.liters ?: 0.0 } else null
        return FuelStats(kind, points.sortedBy { it.first }, avg, totalLiters, totalCost, avgPrice)
    }

    fun summary(vehicle: Vehicle, records: List<CarRecord>, readings: List<OdometerReading>): FuelSummary {
        val kinds = if (vehicle.isBiFuel) listOf(0, 1) else listOf(0)
        val stats = kinds.map { stats(records, it) }

        val fuelFills = records.filter { it.type == RecordType.FUEL && it.odometer != null }.sortedBy { it.odometer }
        val fuelDist = if (fuelFills.size >= 2) (fuelFills.last().odometer!! - fuelFills.first().odometer!!) else 0
        // стоимость топлива после первой заправки, на пройденную дистанцию
        // (заправки без пробега между ними — тоже на этой дистанции)
        val fuelCost = if (fuelFills.size >= 2) fuelFills.drop(1).sumOf { it.cost } + records.filter {
            it.type == RecordType.FUEL && it.odometer == null && it.date > fuelFills.first().date && it.date <= fuelFills.last().date
        }.sumOf { it.cost } else 0.0
        val fuelCostPerKm = if (fuelDist > 0 && fuelCost > 0) fuelCost / fuelDist else null

        val odo = (records.mapNotNull { it.odometer } + readings.map { it.odometer } +
            listOfNotNull(vehicle.initialOdometer))
        val distance = if (odo.size >= 2) odo.max() - odo.min() else 0
        val totalCost = records.sumOf { it.cost }
        val totalCostPerKm = if (distance > 0 && totalCost > 0) totalCost / distance else null

        val savings = run {
            val base = vehicle.baseConsumption ?: return@run null
            if (!vehicle.isBiFuel || fuelDist <= 0) return@run null
            val petrolPrice = stats.firstOrNull { it.kind == 0 }?.avgPrice ?: return@run null
            val wouldCost = base / 100.0 * fuelDist * petrolPrice
            wouldCost - fuelCost
        }
        return FuelSummary(stats, fuelCostPerKm, totalCostPerKm, savings, distance)
    }
}

object Costs {
    /** Суммы по месяцам за последние [months] месяцев: (начало месяца → сумма). */
    fun monthly(records: List<CarRecord>, months: Int = 12, nowMs: Long = now()): List<Pair<Long, Double>> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -(months - 1))
        }
        val result = ArrayList<Pair<Long, Double>>()
        repeat(months) {
            val start = cal.timeInMillis
            cal.add(Calendar.MONTH, 1)
            val end = cal.timeInMillis
            result += start to records.filter { it.date in start until end }.sumOf { it.cost }
        }
        return result
    }

    fun byYear(records: List<CarRecord>): List<Pair<Int, Double>> {
        val cal = Calendar.getInstance()
        return records.groupBy { cal.timeInMillis = it.date; cal.get(Calendar.YEAR) }
            .map { (y, list) -> y to list.sumOf { it.cost } }
            .sortedByDescending { it.first }
    }
}
