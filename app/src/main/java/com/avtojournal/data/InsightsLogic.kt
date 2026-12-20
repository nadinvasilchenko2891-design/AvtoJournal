package com.avtojournal.data

import kotlin.math.roundToInt

// ======================= Необычный расход на одном участке =======================

/**
 * Участок «от полного до полного», расход на котором сильно отличается от обычного.
 * Низкий расход почти всегда значит, что прошлую заправку забыли записать (км посчитаны, литров нет);
 * высокий — что прошлый раз был не до полного бака.
 */
data class FuelOutlier(
    /** Заправка, которой заканчивается участок. */
    val recordId: String,
    val date: Long,
    val value: Double,
    /** Обычный расход (медиана остальных участков). */
    val usual: Double,
    /** true — расход подозрительно низкий. */
    val low: Boolean,
    /** Какую заправку открыть, чтобы поправить: при низком — эту, при высоком — начало участка. */
    val fixRecordId: String,
)

object FuelOutliers {
    /** Нужно столько участков, чтобы было с чем сравнивать. */
    const val MIN_POINTS = 4
    const val LOW = 0.6
    const val HIGH = 1.7

    fun find(records: List<CarRecord>, kind: Int): List<FuelOutlier> {
        val pts = Fuel.stats(records, kind).points
        if (pts.size < MIN_POINTS) return emptyList()
        val fills = records.filter { it.type == RecordType.FUEL && it.fuelKind == kind && it.fullTank && !it.missedPrevious }
        val out = ArrayList<FuelOutlier>()
        pts.forEachIndexed { i, (date, v) ->
            val others = pts.filterIndexed { j, _ -> j != i }.map { it.second }.sorted()
            val usual = median(others)
            if (usual <= 0) return@forEachIndexed
            val low = v < usual * LOW
            val high = v > usual * HIGH
            if (!low && !high) return@forEachIndexed
            val rec = fills.firstOrNull { it.date == date } ?: return@forEachIndexed
            val start = fills.filter { (it.odometer ?: 0) < (rec.odometer ?: 0) }.maxByOrNull { it.odometer ?: 0 }
            out += FuelOutlier(rec.id, date, v, usual, low, if (low) rec.id else start?.id ?: rec.id)
        }
        return out
    }

    /** Подходит ли новая заправка в обычный ряд (для окна после сохранения). */
    fun check(records: List<CarRecord>, r: CarRecord): FuelOutlier? =
        find(records, r.fuelKind).firstOrNull { it.recordId == r.id }

    fun hint(o: FuelOutlier): String =
        if (o.low) "Похоже, прошлую заправку забыли записать. Откройте заправку и отметьте «Пропустил прошлую заправку» — средний расход перестанет «плясать»."
        else "Похоже, прошлый раз заправлялись не до полного. Откройте прошлую заправку и снимите галочку «до полного»."

    private fun median(s: List<Double>): Double =
        if (s.isEmpty()) 0.0 else if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
}

// ======================= Месячная сводка (Telegram) =======================

object MonthDigest {
    private val monthNom = listOf("январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")
    private val monthDat = listOf("январю", "февралю", "марту", "апрелю", "маю", "июню", "июлю", "августу", "сентябрю", "октябрю", "ноябрю", "декабрю")

    private fun monthIndex(t: Long) = java.util.Calendar.getInstance().apply { timeInMillis = t }.get(java.util.Calendar.MONTH)

    /** Что впереди в ближайшие 30 дней: регламент и документы. */
    fun upcoming(
        maintenance: List<MaintenanceItem>,
        documents: List<CarDocument>,
        info: OdometerInfo,
        unit: String,
        nowMs: Long = now(),
        number: (Int) -> String = { it.toString() },
    ): List<String> {
        val est = info.estimate(nowMs)
        val kmMonth = info.kmPerDay?.let { (it * 30).roundToInt() }
        val out = ArrayList<Pair<Int, String>>() // «срочность» (дней) → строка
        for (m in maintenance.filter { it.enabled && !(it.oneTime && it.done) }) {
            val d = Maintenance.due(m, est, nowMs)
            val byDays = d.daysLeft?.takeIf { it <= 30 }
            val byKm = d.kmLeft?.takeIf { kmMonth != null && it <= kmMonth || it <= 0 }
            when {
                (byDays != null && byDays < 0) || (byKm != null && byKm <= 0) -> out += -1 to "${m.title} — просрочено"
                byKm != null -> out += ((byKm.toDouble() / (info.kmPerDay ?: 1.0)).roundToInt()) to "${m.title} — через ~${number(byKm)} $unit"
                byDays != null -> out += byDays to "${m.title} — ${HomeLogic.inDays(byDays)}"
            }
        }
        for (doc in documents) {
            val exp = doc.expiryDate ?: continue
            val days = Math.floorDiv(exp - nowMs, DAY_MS).toInt()
            if (days > 30 || days < -30) continue
            val name = doc.title.ifBlank { doc.type }
            out += days to (if (days < 0) "$name — срок истёк" else "$name — ${HomeLogic.inDays(days)}")
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    /**
     * Текст сводки за месяц [m]. Пусто, если записей за месяц нет.
     * Деньги и числа форматирует вызывающий (валюта, разделители).
     */
    fun text(
        carName: String,
        m: MonthSummary,
        upcoming: List<String>,
        unit: String,
        money: (Double) -> String,
        money2: (Double) -> String,
        number: (Int) -> String,
        date: (Long) -> String,
    ): String {
        if (m.count == 0) return ""
        val mi = monthIndex(m.start)
        val lines = ArrayList<String>()
        lines += "📊 $carName — итоги: ${monthNom[mi]}"
        val prev = m.prevMonth
        val cmp = if (prev != null && prev > 0 && m.total > 0) {
            val pct = ((m.total / prev - 1) * 100).roundToInt()
            when {
                pct > 0 -> " (↑ $pct% к ${monthDat[(mi + 11) % 12]})"
                pct < 0 -> " (↓ ${-pct}% к ${monthDat[(mi + 11) % 12]})"
                else -> " (как в прошлом месяце)"
            }
        } else ""
        lines += "Потрачено ${money(m.total)}$cmp"
        m.byType.filter { it.second > 0 }.take(3).forEach { (t, sum) -> lines += "• ${t.title} — ${money(sum)}" }
        val km = m.km
        if (km != null) lines += "Пробег ${number(km)} $unit" + (m.costPerKm?.let { " · 1 $unit ≈ ${money2(it)}" } ?: "")
        m.biggest?.takeIf { m.count >= 2 }?.let { b ->
            lines += "Крупнее всего: ${b.title.ifBlank { b.type.title }}, ${date(b.date)} — ${money(b.cost)}"
        }
        val cheap = m.cheapest
        val saving = m.saving
        if (cheap != null && saving != null && saving >= 100) {
            lines += "Дешевле всего топливо на «${cheap.name}» — сэкономили бы ${money(saving)}"
        }
        if (upcoming.isNotEmpty()) {
            lines += ""
            lines += "Впереди (30 дней):"
            upcoming.take(4).forEach { lines += "• $it" }
            if (upcoming.size > 4) lines += "• и ещё ${upcoming.size - 4}"
        }
        return lines.joinToString("\n")
    }

    /** Ключ «уже отправляли сводку за этот месяц». */
    fun key(vehicleId: String, monthStart: Long) = "digest_${vehicleId}_$monthStart"
}

// ======================= Первые шаги =======================
// Карточка на Главной появляется после первой записи (до неё на Главной своя подсказка «Нажмите +»).

enum class FirstStep(val title: String) {
    PLAN("Заполнить регламент ТО"),
    DOCUMENT("Добавить страховку или техосмотр"),
    BACKUP("Включить автокопию журнала"),
    TELEGRAM("Подключить Telegram"),
}

data class FirstSteps(val done: Set<FirstStep>) {
    val total get() = FirstStep.entries.size
    val count get() = done.size
    val allDone get() = done.size == total
    val next: FirstStep? get() = FirstStep.entries.firstOrNull { it !in done }
}

object FirstStepsLogic {
    fun build(
        hasPlan: Boolean,
        hasDocument: Boolean,
        backupOn: Boolean,
        telegramOn: Boolean,
    ): FirstSteps = FirstSteps(buildSet {
        if (hasPlan) add(FirstStep.PLAN)
        if (hasDocument) add(FirstStep.DOCUMENT)
        if (backupOn) add(FirstStep.BACKUP)
        if (telegramOn) add(FirstStep.TELEGRAM)
    })
}

// ======================= «Надгробия» при слиянии копий =======================

object Tombstones {
    /** Сколько хранить: старше — забываем (копии такой давности почти не восстанавливают). */
    const val KEEP_DAYS = 730

    /** Объединить свои и пришедшие: для каждого id — самое позднее удаление. */
    fun merge(local: List<Tombstone>, incoming: List<Tombstone>): Map<String, Tombstone> {
        val out = HashMap<String, Tombstone>()
        (local + incoming).forEach { t -> val ex = out[t.id]; if (ex == null || t.deletedAt > ex.deletedAt) out[t.id] = t }
        return out
    }

    /**
     * Брать ли запись из копии: да, если её не удаляли, или изменили уже после удаления
     * (например, на другом телефоне поправили позже). [updatedAt] = null — запись не меняется (фото).
     */
    fun alive(tombs: Map<String, Tombstone>, id: String, updatedAt: Long?): Boolean {
        val t = tombs[id] ?: return true
        return updatedAt != null && updatedAt > t.deletedAt
    }

    /** Удалить ли у себя запись, которую удалили на другом телефоне (если здесь её не меняли позже). */
    fun shouldDeleteLocal(t: Tombstone, localUpdatedAt: Long?): Boolean = localUpdatedAt == null || localUpdatedAt <= t.deletedAt
}
