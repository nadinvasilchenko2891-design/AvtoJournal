package com.avtojournal.data

import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ======================= Запас хода и прогноз заправки =======================

data class RangeInfo(
    /** Сколько ещё можно проехать, км. null — неизвестен объём бака или расход. */
    val rangeKm: Int?,
    /** Примерная дата следующей заправки. */
    val nextFillDate: Long?,
)

object Range {
    fun estimate(vehicle: Vehicle, records: List<CarRecord>, info: OdometerInfo, nowMs: Long = now()): RangeInfo {
        val fills = records.filter { it.type == RecordType.FUEL }.sortedBy { it.date }
        val last = fills.lastOrNull() ?: return RangeInfo(null, null)
        val kind = last.fuelKind
        val avg = Fuel.stats(records, kind).avgConsumption ?: if (kind == 0) vehicle.baseConsumption else null
        val tank = vehicle.tankVolume
        val est = info.estimate(nowMs)

        var rangeKm: Int? = null
        if (tank != null && tank > 0 && avg != null && avg > 0) {
            val sameKind = records.filter { it.type == RecordType.FUEL && it.fuelKind == kind && it.odometer != null }
                .sortedWith(compareBy<CarRecord> { it.odometer }.thenBy { it.date })
            val lastFull = sameKind.lastOrNull { it.fullTank }
            if (lastFull != null) {
                val added = sameKind.filter { (it.odometer ?: 0) > (lastFull.odometer ?: 0) }.sumOf { it.liters ?: 0.0 } +
                    fills.filter { it.fuelKind == kind && it.odometer == null && it.date > lastFull.date }.sumOf { it.liters ?: 0.0 }
                val used = max(0, est - (lastFull.odometer ?: est)) * avg / 100.0
                val left = (min(tank, tank - used + added)).coerceAtLeast(0.0)
                rangeKm = (left / avg * 100.0).roundToInt()
            }
        }

        val next = when {
            rangeKm != null && info.kmPerDay != null && info.kmPerDay > 0 -> nowMs + (rangeKm / info.kmPerDay * DAY_MS).toLong()
            else -> {
                val gaps = fills.takeLast(7).zipWithNext { a, b -> (b.date - a.date).toDouble() / DAY_MS }.filter { it > 0.2 }
                if (gaps.size >= 2) last.date + (gaps.average() * DAY_MS).toLong() else null
            }
        }
        return RangeInfo(rangeKm, next)
    }
}

// ======================= Сигналы на Главной =======================

enum class SignalKind { FUEL, OIL, FREQUENT, WARRANTY, RANGE, ODD_FILL }

data class Signal(
    val kind: SignalKind,
    /** true — стоит обратить внимание, false — к сведению. */
    val warn: Boolean,
    val title: String,
    val text: String,
    /** Ключ, чтобы не повторять уведомление. */
    val key: String,
    /** Запись, которую открыть по нажатию (если есть). */
    val recordId: String? = null,
)

object Signals {
    fun build(
        vehicle: Vehicle,
        records: List<CarRecord>,
        parts: List<PartWithRecord>,
        info: OdometerInfo,
        range: RangeInfo?,
        unit: String = "км",
        dec: (Double) -> String = { String.format(java.util.Locale("ru"), "%.1f", it) },
        nowMs: Long = now(),
    ): List<Signal> {
        val out = ArrayList<Signal>()

        // --- рост расхода: последние 3 участка против 5 до них ---
        val kinds = if (vehicle.isBiFuel) listOf(0, 1) else listOf(0)
        for (k in kinds) {
            val pts = Fuel.stats(records, k).points.map { it.second }
            if (pts.size < 5) continue
            val recent = pts.takeLast(3)
            val base = pts.dropLast(3).takeLast(5)
            val r = recent.average(); val b = base.average()
            if (b > 0 && r > b * 1.10) {
                val pct = ((r / b - 1) * 100).roundToInt()
                val fuel = if (vehicle.isBiFuel) " (${vehicle.fuelName(k)})" else ""
                out += Signal(
                    SignalKind.FUEL, true, "Расход вырос на $pct%$fuel",
                    "Последние заправки ${dec(b)} → ${dec(r)} л/100. Проверьте давление в шинах, воздушный фильтр, термостат, форсунки.",
                    "sig_fuel_${vehicle.id}_${pts.size}",
                )
            }
        }

        // --- один участок с необычным расходом: скорее всего ошибка в записях ---
        for (k in kinds) {
            val o = FuelOutliers.find(records, k).filter { it.date >= nowMs - 365 * DAY_MS }.maxByOrNull { it.date } ?: continue
            val fuel = if (vehicle.isBiFuel) " (${vehicle.fuelName(k)})" else ""
            out += Signal(
                SignalKind.ODD_FILL, false,
                "Странный расход$fuel: ${dec(o.value)} л/100 при обычных ${dec(o.usual)}",
                FuelOutliers.hint(o),
                "sig_odd_${o.recordId}",
                o.fixRecordId,
            )
        }

        // --- долив масла за последние 12 месяцев ---
        val oil = records.filter { it.type == RecordType.OIL && (it.liters ?: 0.0) > 0 && it.date >= nowMs - 365 * DAY_MS }
            .sortedBy { it.date }
        if (oil.isNotEmpty()) {
            val liters = oil.sumOf { it.liters ?: 0.0 }
            val fromOdo = oil.firstNotNullOfOrNull { it.odometer }
            val km = if (fromOdo != null) info.lastOdometer - fromOdo else null
            if (km != null && km >= 500 && liters >= 0.3) {
                val per1000 = liters / km * 1000
                if (per1000 >= 0.3) {
                    out += Signal(
                        SignalKind.OIL, true, "Масло: долито ${dec(liters)} л за ${km} $unit",
                        "≈${dec(per1000)} л на 1000 $unit. Для большинства моторов это много — стоит показать мастеру.",
                        "sig_oil_${vehicle.id}_${oil.size}",
                    )
                }
            }
        }

        // --- подозрительно частая замена ---
        parts.filter { it.part.name.isNotBlank() }.groupBy { Installed.key(it.part.name) }.values.forEach { list ->
            val s = list.sortedBy { it.recordDate }
            if (s.size < 2) return@forEach
            val a = s[s.size - 2]; val b = s.last()
            val gapKm = if (a.recordOdometer != null && b.recordOdometer != null) b.recordOdometer - a.recordOdometer else null
            val gapDays = ((b.recordDate - a.recordDate) / DAY_MS).toInt()
            val prevGapKm = if (s.size >= 3) {
                val p = s[s.size - 3]
                if (p.recordOdometer != null && a.recordOdometer != null) a.recordOdometer - p.recordOdometer else null
            } else null
            val suspicious = when {
                gapKm != null && prevGapKm != null && prevGapKm > 0 -> gapKm < prevGapKm * 0.4
                gapKm != null -> gapKm in 1..2999 && gapDays < 120
                else -> gapDays in 1..59
            }
            // запчасть в той же записи несколько раз (2 фильтра) — не сигнал
            if (suspicious && a.part.recordId != b.part.recordId && b.recordDate >= nowMs - 180 * DAY_MS) {
                val what = if (gapKm != null) "${gapKm} $unit" else "$gapDays дн."
                out += Signal(
                    SignalKind.FREQUENT, true, "«${b.part.name}» меняли снова через $what",
                    "Подозрительно часто" + (prevGapKm?.let { " — в прошлый раз хватило на $it $unit" } ?: "") +
                        ". Возможна причина глубже или некачественная деталь." +
                        (if ((a.part.warrantyUntil ?: 0) >= b.recordDate) " Прошлая была на гарантии." else ""),
                    "sig_freq_${b.part.id}",
                )
            }
        }

        // --- гарантия заканчивается в ближайшие 30 дней ---
        parts.forEach { pw ->
            val w = pw.part.warrantyUntil ?: return@forEach
            val days = Math.floorDiv(w - nowMs, DAY_MS).toInt()
            if (days in 0..30) {
                out += Signal(
                    SignalKind.WARRANTY, false, "Гарантия на «${pw.part.name}» — ещё $days дн.",
                    "Если есть претензии к детали — сейчас самое время" + (pw.part.shop.ifBlank { null }?.let { " (${it})" } ?: "") + ".",
                    "sig_w_${pw.part.id}",
                )
            }
        }

        // --- гарантия на работу мастера: за две недели до конца (приходит и уведомлением) ---
        records.forEach { r ->
            val days = Math.floorDiv((r.workWarrantyUntil ?: return@forEach) - nowMs, DAY_MS).toInt()
            if (days in 0..14) out += Signal(
                SignalKind.WARRANTY, true,
                if (days == 0) "Гарантия на работу заканчивается сегодня" else "Гарантия на работу — ещё $days дн.",
                "«${r.title}»" + (if (r.place.isBlank()) "" else ", ${r.place.trim()}") + ". Проверьте, всё ли в порядке: пока мастер должен исправить бесплатно.",
                "sig_ww_${r.id}", r.id,
            )
        }

        // --- мало топлива ---
        val rk = range?.rangeKm
        if (rk != null && rk < 80) {
            out += Signal(SignalKind.RANGE, true, "Пора заправиться", "Запас хода ~$rk $unit.", "sig_range_${vehicle.id}_${records.count { it.type == RecordType.FUEL }}")
        }
        return out.sortedBy { if (it.warn) 0 else 1 }
    }
}

// ======================= Бюджет на 12 месяцев =======================

data class BudgetItem(val title: String, val date: Long, val cost: Double?, val source: String)

data class Budget(
    val items: List<BudgetItem>,
    /** Сумма известных трат. */
    val total: Double,
    /** По месяцам от текущего (12 значений). */
    val perMonth: List<Double>,
    /** Топливо в месяц (среднее за 3 последних месяца), отдельно. */
    val fuelPerMonth: Double?,
    val unknown: Int,
)

object Budgets {
    fun build(
        maintenance: List<MaintenanceItem>,
        documents: List<CarDocument>,
        records: List<CarRecord>,
        info: OdometerInfo,
        nowMs: Long = now(),
    ): Budget {
        val end = Maintenance.addMonths(nowMs, 12)
        val est = info.estimate(nowMs)
        val rate = info.kmPerDay
        val items = ArrayList<BudgetItem>()

        for (m in maintenance.filter { !it.oneTime && it.enabled }) {
            val cost = itemCost(m, records)
            var lastDate = m.lastDoneDate
            var lastOdo = m.lastDoneOdometer
            if (lastDate == null && lastOdo == null) continue
            repeat(12) {
                val byDate = if (m.intervalMonths != null && lastDate != null) Maintenance.addMonths(lastDate!!, m.intervalMonths) else null
                val byKm = if (m.intervalKm != null && lastOdo != null && rate != null && rate > 0) {
                    val left = lastOdo!! + m.intervalKm - est
                    nowMs + (left / rate * DAY_MS).toLong()
                } else null
                val due = listOfNotNull(byDate, byKm).minOrNull() ?: return@repeat
                if (due > end) return@repeat
                val at = max(due, nowMs)
                items += BudgetItem(m.title, at, cost, "Регламент")
                // следующий цикл
                lastDate = at
                lastOdo = if (m.intervalKm != null && rate != null) (est + ((at - nowMs).toDouble() / DAY_MS * rate).roundToInt()) else lastOdo
            }
        }

        for (d in documents) {
            val exp = d.expiryDate ?: continue
            if (exp < nowMs - 30 * DAY_MS || exp > end) continue
            val name = d.title.ifBlank { d.type }
            val key = d.type.substringBefore(" (").lowercase()
            val cost = records.filter { r ->
                r.cost > 0 && (r.title.lowercase().contains(key) || (d.title.isNotBlank() && r.title.lowercase().contains(d.title.lowercase())) ||
                    (r.type == RecordType.INSURANCE && d.type.contains("Страх")))
            }.maxByOrNull { it.date }?.cost
            items += BudgetItem("$name (продление)", max(exp, nowMs), cost, "Документы")
        }

        val months = DoubleArray(12)
        val startCal = Calendar.getInstance().apply { timeInMillis = nowMs }
        items.forEach { i ->
            val c = Calendar.getInstance().apply { timeInMillis = i.date }
            val idx = (c.get(Calendar.YEAR) - startCal.get(Calendar.YEAR)) * 12 + c.get(Calendar.MONTH) - startCal.get(Calendar.MONTH)
            if (idx in 0..11) months[idx] += i.cost ?: 0.0
        }

        // топливо: среднее за 3 полных прошлых месяца
        val m3start = Maintenance.addMonths(Period.MONTH.start(nowMs)!!, -3)
        val m3end = Period.MONTH.start(nowMs)!!
        val fuel3 = records.filter { it.type == RecordType.FUEL && it.date in m3start until m3end }.sumOf { it.cost }
        val fuelPerMonth = if (fuel3 > 0) fuel3 / 3 else null

        val sorted = items.sortedBy { it.date }
        return Budget(sorted, sorted.sumOf { it.cost ?: 0.0 }, months.toList(), fuelPerMonth, sorted.count { it.cost == null })
    }

    /** Цена пункта «как в прошлый раз»: запись, где его отметили, или набор запчастей. */
    fun itemCost(m: MaintenanceItem, records: List<CarRecord>): Double? {
        val last = records.filter { m.id in it.doneItems() && it.cost > 0 }.maxByOrNull { it.date }
        if (last != null) {
            val n = last.doneItems().size
            return if (n <= 1) last.cost else {
                val kit = Kits.decode(m.kitJson).sumOf { it.price ?: 0.0 }
                if (kit > 0) kit else last.cost / n
            }
        }
        val kit = Kits.decode(m.kitJson).sumOf { it.price ?: 0.0 }
        return kit.takeIf { it > 0 }
    }
}

// ======================= Итоги месяца =======================

data class PriceTrend(val kind: Int, val price: Double, val monthPct: Int?, val yearPct: Int?)

data class MonthSummary(
    val start: Long,
    val end: Long,
    val total: Double,
    val count: Int,
    val byType: List<Pair<RecordType, Double>>,
    val prevMonth: Double?,
    val sameMonthLastYear: Double?,
    val biggest: CarRecord?,
    val km: Int?,
    val costPerKm: Double?,
    val prices: List<PriceTrend>,
    val cheapest: FuelPlacePrice?,
    /** Сколько сэкономили бы, если бы заправлялись только на самой дешёвой АЗС. */
    val saving: Double?,
)

object MonthSummaries {
    fun monthStart(offset: Int, nowMs: Long = now()): Long = Maintenance.addMonths(Period.MONTH.start(nowMs)!!, offset)

    fun build(records: List<CarRecord>, readings: List<OdometerReading>, offset: Int, nowMs: Long = now()): MonthSummary {
        val start = monthStart(offset, nowMs)
        val end = monthStart(offset + 1, nowMs)
        val inMonth = records.filter { it.date in start until end }
        fun sumFor(o: Int): Double? {
            val s = monthStart(o, nowMs); val e = monthStart(o + 1, nowMs)
            val l = records.filter { it.date in s until e }
            return if (l.isEmpty()) null else l.sumOf { it.cost }
        }
        val total = inMonth.sumOf { it.cost }
        val odo = inMonth.mapNotNull { it.odometer } + readings.filter { it.date in start until end }.map { it.odometer }
        // пробег за месяц: от последнего показания до месяца (если есть) до последнего в месяце
        val before = (records.filter { it.date < start }.mapNotNull { it.odometer } + readings.filter { it.date < start }.map { it.odometer }).maxOrNull()
        val km = if (odo.isNotEmpty()) {
            val from = before ?: odo.min()
            (odo.max() - from).takeIf { it > 0 }
        } else null

        val prices = listOf(0, 1).mapNotNull { k -> trend(records, k, start, end, nowMs) }
        val fuelHere = inMonth.filter { it.type == RecordType.FUEL }
        val stations = PlaceStats.fuel(fuelHere)
        val cheapest = stations.firstOrNull()
        val saving = if (cheapest != null && stations.size >= 2) {
            fuelHere.filter { it.fuelKind == cheapest.kind && (it.liters ?: 0.0) > 0 }
                .sumOf { (it.cost / (it.liters ?: 1.0) - cheapest.avgPrice).coerceAtLeast(0.0) * (it.liters ?: 0.0) }
                .takeIf { it >= 1 }
        } else null

        return MonthSummary(
            start = start, end = end, total = total, count = inMonth.size,
            byType = inMonth.groupBy { it.type }.map { (t, l) -> t to l.sumOf { it.cost } }.sortedByDescending { it.second },
            prevMonth = sumFor(offset - 1),
            sameMonthLastYear = sumFor(offset - 12),
            biggest = inMonth.maxByOrNull { it.cost }?.takeIf { it.cost > 0 },
            km = km,
            costPerKm = if (km != null && km > 0 && total > 0) total / km else null,
            prices = prices,
            cheapest = cheapest,
            saving = saving,
        )
    }

    /** Средняя цена литра в месяце и изменение к прошлому месяцу и году. */
    fun trend(records: List<CarRecord>, kind: Int, start: Long, end: Long, nowMs: Long = now()): PriceTrend? {
        fun avg(s: Long, e: Long): Double? {
            val l = records.filter { it.type == RecordType.FUEL && it.fuelKind == kind && it.date in s until e && (it.liters ?: 0.0) > 0 && it.cost > 0 }
            if (l.isEmpty()) return null
            return l.sumOf { it.cost } / l.sumOf { it.liters ?: 0.0 }
        }
        val cur = avg(start, end) ?: return null
        val pm = avg(Maintenance.addMonths(start, -1), start)
        val py = avg(Maintenance.addMonths(start, -12), Maintenance.addMonths(end, -12))
        fun pct(o: Double?) = o?.takeIf { it > 0 }?.let { ((cur / it - 1) * 100).roundToInt() }
        return PriceTrend(kind, cur, pct(pm), pct(py))
    }
}

// ======================= Рекомендуемые пункты регламента =======================

data class Recommended(val title: String, val question: String, val km: Int?, val months: Int?)

object Recommendations {
    val list = listOf(
        Recommended("Замена масла и фильтра", "Знаете, когда менять масло?", 10_000, 12),
        Recommended("Ремень ГРМ", "Знаете, когда менять ремень ГРМ?", 60_000, 60),
        Recommended("Перестановка шин", "Знаете, когда переставлять шины?", 10_000, null),
        Recommended("Тормозная жидкость", "Когда меняли тормозную жидкость?", null, 24),
    )

    /** Что предложить: то, чего ещё нет в регламенте. */
    fun forVehicle(items: List<MaintenanceItem>): List<Recommended> {
        val have = items.map { Installed.key(it.title) }
        return list.filter { r ->
            val k = Installed.key(r.title).substringBefore(" ")
            have.none { it.contains(k) }
        }
    }
}
