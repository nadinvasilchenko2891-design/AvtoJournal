package com.avtojournal.data

import kotlin.math.roundToInt

/**
 * Главная машины и Гараж: общее состояние «одним цветом».
 * Правило цвета: красный — только просрочено, оранжевый — скоро, зелёный — всё в порядке.
 */
enum class Health { OVERDUE, SOON, OK, EMPTY }

data class HealthSummary(
    val level: Health,
    val overdue: Int,
    val soon: Int,
    /** Сколько пунктов регламента и документов в порядке. */
    val ok: Int,
    /** Ближайшее дело, если всё в порядке: «Замена масла — через 3 200 км». */
    val nextUp: String?,
    /** Регламент не заполнен — «всё в порядке» сказать честно нельзя. */
    val planEmpty: Boolean = false,
)

/** Плитка «Документы»: уровень и короткий текст. */
data class DocsSummary(val level: Health, val title: String, val sub: String)

object HomeLogic {

    fun health(
        maintenance: List<MaintenanceItem>,
        documents: List<CarDocument>,
        odometer: Int,
        hasRecords: Boolean,
        unit: String,
        nowMs: Long = now(),
    ): HealthSummary {
        var overdue = 0
        var soon = 0
        var ok = 0
        // ближайшее из того, что пока в порядке
        var best: Pair<Double, String>? = null
        maintenance.forEach { m ->
            val d = Maintenance.due(m, odometer, nowMs)
            when (d.status) {
                DueStatus.OVERDUE -> overdue++
                DueStatus.SOON -> soon++
                DueStatus.OK -> {
                    ok++
                    // «расстояние» до дела: км переводим в дни грубо (~40 км в день), чтобы сравнивать с датами
                    val byKm = d.kmLeft?.let { it / 40.0 }
                    val byDays = d.daysLeft?.toDouble()
                    val score = listOfNotNull(byKm, byDays).minOrNull()
                    if (score != null && (best == null || score < best!!.first)) {
                        val text = when {
                            byKm != null && (byDays == null || byKm <= byDays) -> "через ${fmt(d.kmLeft!!)} $unit"
                            else -> inDays(d.daysLeft!!)
                        }
                        best = score to "${m.title} — $text"
                    }
                }
                else -> Unit
            }
        }
        documents.forEach { doc ->
            val exp = doc.expiryDate ?: return@forEach
            val days = Math.floorDiv(exp - nowMs, DAY_MS).toInt()
            when {
                days < 0 -> overdue++
                days <= doc.notifyDays -> soon++
                else -> ok++
            }
        }
        val level = when {
            overdue > 0 -> Health.OVERDUE
            soon > 0 -> Health.SOON
            hasRecords || maintenance.isNotEmpty() -> Health.OK
            else -> Health.EMPTY
        }
        val planEmpty = maintenance.none { it.enabled && !it.oneTime }
        return HealthSummary(level, overdue, soon, ok, best?.second, planEmpty)
    }

    fun documents(documents: List<CarDocument>, nowMs: Long = now()): DocsSummary {
        val withDate = documents.filter { it.expiryDate != null }
        if (documents.isEmpty()) return DocsSummary(Health.EMPTY, "не добавлены", "страховка, права, техосмотр")
        val expired = withDate.filter { it.expiryDate!! < nowMs }
        if (expired.isNotEmpty()) return DocsSummary(Health.OVERDUE, "истёк: ${expired.size}", name(expired.minBy { it.expiryDate!! }))
        val soon = withDate.filter { Math.floorDiv(it.expiryDate!! - nowMs, DAY_MS) <= it.notifyDays }
        if (soon.isNotEmpty()) {
            val d = soon.minBy { it.expiryDate!! }
            val days = Math.floorDiv(d.expiryDate!! - nowMs, DAY_MS).toInt()
            return DocsSummary(Health.SOON, "скоро: ${soon.size}", "${name(d)} — ${inDays(days)}")
        }
        val next = withDate.minByOrNull { it.expiryDate!! }
        return DocsSummary(
            Health.OK, "в порядке",
            next?.let { "${name(it)} до ${date(it.expiryDate!!)}" } ?: "${documents.size} без срока",
        )
    }

    /**
     * Сколько км в месяц — только если данных о пробеге хватает хотя бы на полтора месяца,
     * иначе цифра по нескольким дням получается случайной.
     */
    fun kmPerMonth(kmPerDay: Double?, firstPoint: Long?, lastPoint: Long): Int? {
        if (kmPerDay == null || kmPerDay <= 0.5 || firstPoint == null) return null
        if (lastPoint - firstPoint < 45 * DAY_MS) return null
        return (kmPerDay * 30).roundToInt()
    }

    /** Изменение расходов к прошлому месяцу, %. null — не с чем сравнивать. */
    fun changePct(total: Double, prev: Double?): Int? {
        if (total <= 0.0) return null
        if (prev == null || prev <= 0.0) return null
        return ((total - prev) / prev * 100).roundToInt()
    }

    private fun name(d: CarDocument) = d.title.ifBlank { d.type }

    /** «сегодня», «завтра», «через 5 дней» — вместо «через 0 дней». */
    fun inDays(days: Int): String = when {
        days <= 0 -> "сегодня"
        days == 1 -> "завтра"
        else -> "через ${daysText(days)}"
    }

    /** Короткая плашка срока: «сегодня», «завтра», «70 дн.», а дальше года — «до 2051» вместо «8 909 дн.». */
    fun shortDays(days: Int, until: Long? = null): String = when {
        days <= 0 -> "сегодня"
        days == 1 -> "завтра"
        days > 365 && until != null -> "до " + java.util.Calendar.getInstance().apply { timeInMillis = until }.get(java.util.Calendar.YEAR)
        else -> days.toString().reversed().chunked(3).joinToString(" ").reversed() + " дн."
    }

    /** Насколько просрочено: «на 3 654 км», «на 55 дн.» — вместо слова «просрочено» у каждой строки. Ровно в срок — «пора». */
    fun overdueText(kmLeft: Int?, daysLeft: Int?, unit: String): String {
        fun n(v: Int) = v.toString().reversed().chunked(3).joinToString("\u00A0").reversed()
        return when {
            kmLeft != null && kmLeft < 0 -> "на ${n(-kmLeft)}\u00A0$unit"
            daysLeft != null && daysLeft < 0 -> "на ${n(-daysLeft)}\u00A0дн."
            else -> "пора"
        }
    }

    /** Как часто: «раз в 15 000 км или год», «раз в 2 года». Месяцы, кратные 12, — годами: короче и понятнее. */
    fun intervalText(km: Int?, months: Int?, unit: String): String {
        fun n(v: Int) = v.toString().reversed().chunked(3).joinToString("\u00A0").reversed()
        val time = months?.takeIf { it > 0 }?.let { m ->
            val y = m / 12
            when {
                m % 12 != 0 -> "$m\u00A0мес."
                y == 1 -> "год"
                y % 10 in 2..4 && y % 100 !in 12..14 -> "$y\u00A0года"
                y % 10 == 1 && y % 100 != 11 -> "$y\u00A0год"
                else -> "$y\u00A0лет"
            }
        }
        val parts = listOfNotNull(km?.takeIf { it > 0 }?.let { "${n(it)}\u00A0$unit" }, time)
        return if (parts.isEmpty()) "" else "раз в " + parts.joinToString(" или ")
    }

    /**
     * Срок пункта регламента для правого края строки: главное (что наступит раньше) и второе серым.
     * «на 380 км» / «через 3 969 км» + «или до 21.03.2027». Дальше двух месяцев — датой: «через 531 день» никто не считает.
     */
    fun dueShort(kmLeft: Int?, daysLeft: Int?, dueDate: Long?, approx: Boolean, unit: String, date: (Long) -> String): Pair<String, String?> {
        fun n(v: Int) = v.toString().reversed().chunked(3).joinToString("\u00A0").reversed()
        val overKm = kmLeft != null && kmLeft <= 0
        val overDays = daysLeft != null && daysLeft < 0
        if (overKm || overDays) return overdueText(kmLeft, daysLeft, unit) to
            (if (overKm && kmLeft!! < 0 && overDays) "и на ${n(-daysLeft!!)}\u00A0дн." else null)
        val km = kmLeft?.let { (if (approx) "~" else "") + n(it) + "\u00A0" + unit }
        val time = daysLeft?.let { d -> if (d <= 60 || dueDate == null) inDays(d) else "до ${date(dueDate)}" }
        val kmFirst = kmLeft != null && (daysLeft == null || kmLeft / 40 <= daysLeft)
        return when {
            kmFirst -> "через $km" to time?.let { "или $it" }
            time != null -> time to km?.let { "или $it" }
            else -> "в порядке" to null
        }
    }

    /** Сколько осталось документу на Главной: «ещё 5 дн.», «завтра», «сегодня». */
    fun docLeft(days: Int, until: Long? = null): String = shortDays(days, until).let { if (it.endsWith("дн.")) "ещё $it" else it }

    fun daysText(days: Int): String {
        val n = days.coerceAtLeast(0)
        val a = n % 100
        val b = n % 10
        val w = when {
            a in 11..14 -> "дней"
            b == 1 -> "день"
            b in 2..4 -> "дня"
            else -> "дней"
        }
        return "$n $w"
    }

    private fun fmt(n: Int): String = String.format("%,d", n).replace(',', ' ').replace(' ', ' ')

    private fun date(t: Long): String = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.ROOT).format(java.util.Date(t))

    // ---------- регламент: дубли ----------

    private val stop = setOf("и", "в", "на", "с", "замена", "замены", "проверка", "заменить", "моторное", "моторного", "двигателя", "двигатель")

    fun stems(title: String): Set<String> =
        title.lowercase().split(Regex("[^a-zа-яёіїє0-9]+")).filter { it.length >= 2 && it !in stop }.map { it.take(4) }.toSet()

    /**
     * Пункты регламента, которые похожи на одно и то же («Замена масла и фильтра» и «Моторное масло и масляный фильтр»).
     * Возвращает пары (оставить, лишний): лишним считаем тот, где меньше данных (не отмечено, когда делали), иначе более новый.
     */
    fun duplicates(items: List<MaintenanceItem>): List<Pair<MaintenanceItem, MaintenanceItem>> {
        val list = items.filter { it.enabled && !it.oneTime }
        val out = ArrayList<Pair<MaintenanceItem, MaintenanceItem>>()
        val used = HashSet<String>()
        for (a in list.indices) for (b in a + 1 until list.size) {
            val x = list[a]
            val y = list[b]
            if (x.id in used || y.id in used) continue
            val sx = stems(x.title)
            val sy = stems(y.title)
            val small = if (sx.size <= sy.size) sx else sy
            val big = if (sx.size <= sy.size) sy else sx
            if (small.isEmpty()) continue
            val same = sx == sy || (small.size >= 2 && big.containsAll(small))
            if (!same) continue
            fun known(m: MaintenanceItem) = m.lastDoneDate != null || m.lastDoneOdometer != null
            val (keep, extra) = when {
                known(x) && !known(y) -> x to y
                known(y) && !known(x) -> y to x
                x.createdAt <= y.createdAt -> x to y
                else -> y to x
            }
            out += keep to extra
            used += extra.id
        }
        return out
    }

    // ---------- документы ----------

    /** Какая часть срока прошла (0..1). Без даты выдачи считаем срок годовым. null — бессрочный. */
    fun docProgress(d: CarDocument, nowMs: Long = now()): Float? {
        val exp = d.expiryDate ?: return null
        val start = d.issueDate?.takeIf { it < exp } ?: (exp - 365L * DAY_MS)
        val total = (exp - start).toFloat()
        if (total <= 0f) return 1f
        return ((nowMs - start) / total).coerceIn(0f, 1f)
    }

    /** Пункты регламента, подходящие к названию записи («Замена масла» → «Моторное масло и масляный фильтр»). */
    fun matchItems(title: String, items: List<MaintenanceItem>, max: Int = 2): List<MaintenanceItem> {
        val t = stems(title)
        if (t.isEmpty()) return emptyList()
        return items.map { it to stems(it.title).intersect(t).size }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<MaintenanceItem, Int>> { it.second }.thenBy { it.first.oneTime })
            .take(max).map { it.first }
    }

    /**
     * Подсказки названия: сначала то, что вы уже вводили (чаще — выше), потом типовые.
     * Пустой запрос — ваши частые работы.
     */
    fun titleSuggestions(query: String, history: List<String>, defaults: List<String>, max: Int = 5): List<String> {
        val q = query.trim().lowercase()
        val mine = history.filter { it.isNotBlank() }.groupingBy { it.trim() }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
        val all = (mine + defaults).distinctBy { it.lowercase() }
        if (q.isEmpty()) return all.take(max)
        return all.filter { it.lowercase().contains(q) && it.lowercase() != q }
            .sortedBy { if (it.lowercase().startsWith(q)) 0 else 1 }
            .take(max)
    }

    /**
     * Документ на экране: крупно — что это (ОСАГО, Зелёная карта), мелко — название (страховая, своё имя).
     * Для «Другое» крупно — своё название.
     */
    fun docHeadline(type: String, title: String): Pair<String, String?> {
        val t = type.trim(); val n = title.trim()
        val short = if (t == "Страховка (ОСАГО)") "ОСАГО" else t
        return when {
            t.isEmpty() || t == "Другое" -> (n.ifEmpty { t.ifEmpty { "Документ" } }) to null
            n.isEmpty() || n.equals(t, true) || n.equals(short, true) -> short to null
            else -> short to n
        }
    }
}
