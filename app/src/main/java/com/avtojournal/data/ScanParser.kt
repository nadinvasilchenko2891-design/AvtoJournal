package com.avtojournal.data

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.round

// ======================= Распознавание фото =======================

/** null — не уверены: поле остаётся пустым, человек впишет сам. */
data class FuelScan(val liters: Double?, val sum: Double?, val price: Double?)

/**
 * Разбор текста, распознанного с фото (одометр, табло колонки, чек заправки).
 * Кириллицу ML Kit читает похожими латинскими буквами («СУМА» → «CYMA», «л» → «n»), а столбцы чека
 * может отдать по очереди: суммы из правого столбца — в самом конце. На порядок строк не полагаемся.
 */
object ScanParser {
    /** Число и подсказка, что стоит сразу после него: «л» или «грн/л». */
    private class Num(val v: Double, val decimal: Boolean, val litersMark: Boolean, val priceMark: Boolean)

    private val date = Regex("""(?<!\d)(\d{1,2})\s?[./-]\s?(\d{1,2})\s?[./-]\s?(\d{4}|\d{2})(?!\d)""")
    private val time = Regex("""(?<!\d)([01]?\d|2[0-3])[:;]([0-5]\d)(?:[:;]([0-5]\d))?(?!\d)""")
    private val percent = Regex("""\d+(?:[.,]\d+)?\s?%""")
    private val thousands = Regex("""(?<![\d.,])\d{1,3}(?: \d{3})+(?!\d)""")
    private val brokenDecimal = Regex("""(?<=\d)(?: ([.,])|([.,]) )(?=\d{2}(?![\d.,]))""")
    private val number = Regex("""\d+(?:[.,]\d{1,3})?(?!\d)""")
    /** «ЛІТР» кассовым шрифтом: первая буква читается как угодно — «NITP», «/IITP», «JITP». */
    private val litersWord = Regex("""^\s{0,3}[^\s\d]{0,3}[IІИH1l][TТ][PРR]""", RegexOption.IGNORE_CASE)
    private val litersMark = Regex("""^\s{0,2}(?:л|n|l|п|лит\p{L}*|літ\p{L}*|lit\p{L}*|ltr)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    private val priceMark = Regex("""^\s{0,2}[\p{L}₴]{1,4}\.?\s?/\s?\p{L}{1,2}(?!\p{L})""")
    /** «СУМА», «РАЗОМ», «ВСЬОГО», «ИТОГО», «TOTAL» — и число сразу за словом. */
    private val total = Regex(
        """(?:[СC][УYVUЧ94][МM]{1,2}[АA]|[РP][АA][3З][ОO0][МM]|[ВB][СC][ЬbЕE][ОO0]?[ГIr][ОO0]|[ИN][ТT][ОO0][ГIr][ОO0]|TOTAL|SUM)[\s:=.]{0,6}(\d+(?:[.,]\d{1,2})?)(?!\d)""",
        RegexOption.IGNORE_CASE,
    )

    private fun clean(text: String): String {
        val t = percent.replace(time.replace(date.replace(text, " "), " "), " ")
        return thousands.replace(brokenDecimal.replace(t) { it.groupValues[1] + it.groupValues[2] }) { it.value.replace(" ", "") }
    }

    /** Деньги и литры. Номера чека, кассы, ПН, ФН — целые с нулём впереди или длиннее 6 цифр — не берём. */
    private fun numbers(t: String): List<Num> = number.findAll(t).mapNotNull { m ->
        val raw = m.value
        val decimal = raw.any { it == '.' || it == ',' }
        val whole = raw.takeWhile { it.isDigit() }
        if (whole.length > 6 || (!decimal && whole.length > 1 && whole[0] == '0')) return@mapNotNull null
        val v = raw.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        val tail = t.substring(m.range.last + 1, minOf(t.length, m.range.last + 14))
        Num(v, decimal, litersMark.containsMatchIn(tail) || litersWord.containsMatchIn(tail), priceMark.containsMatchIn(tail))
    }.toList()

    /** Пробег: целое 3–7 цифр; если знаем последний пробег — ближайшее к нему (не меньше). */
    fun odometer(text: String, last: Int = 0): Int? {
        val t = text.replace(Regex("""(?<=\d)[ .](?=\d{3}\b)"""), "")
        val ints = Regex("""\d{3,7}""").findAll(t).map { it.value.toInt() }.toList()
        if (ints.isEmpty()) return null
        if (last > 0) {
            ints.filter { it >= last - 100 && it <= last + 30_000 }.minByOrNull { abs(it - last) }?.let { return it }
        }
        return ints.filter { it >= 1000 }.maxOrNull() ?: ints.max()
    }

    /**
     * Колонка или чек: ищем три числа, где сумма ≈ литры × цена. Так находится правильная тройка,
     * даже если подписи («ЛІТРИ», «СУМА», «ГРН») распознались с ошибками. Что из двух — литры, а что — цена,
     * решают подписи «л» и «грн/л», объём бака и цена прошлой заправки.
     */
    fun fuel(text: String, lastPrice: Double? = null, tank: Double? = null): FuelScan {
        val t = clean(text)
        val all = numbers(t)
        // одно и то же число встречается несколько раз — подсказки складываем
        val n = all.groupBy { it.v }.map { (v, l) -> Num(v, l.any { it.decimal }, l.any { it.litersMark }, l.any { it.priceMark }) }.take(80)
        val last = lastPrice?.takeIf { it > 0 }
        val prices = if (last != null) (last * 0.4)..(last * 2.5) else 0.8..150.0
        val maxLiters = if (tank != null && tank > 0) minOf(200.0, tank * 1.3) else 200.0
        val labelled = total.findAll(t).mapNotNull { it.groupValues[1].replace(',', '.').toDoubleOrNull() }.toList()

        fun litersPenalty(x: Num) = (if (x.litersMark) -1.0 else 0.0) + (if (x.priceMark) 1.0 else 0.0) + (if (tank != null && tank > 0 && x.v > tank * 1.05) 0.7 else 0.0)
        fun pricePenalty(x: Num) = (if (x.priceMark) -1.0 else 0.0) + (if (x.litersMark && !x.priceMark) 1.0 else 0.0) + (if (last != null) abs(x.v - last) / last else 0.0)

        // старый чек: цена далека от последней, но числа подписаны — верим
        fun fits(c: Num, b: Num) = c.v in prices || (c.v in 0.8..150.0 && (b.litersMark || c.priceMark))

        var best: Triple<Num, Num, Num>? = null
        var bestScore = Double.MAX_VALUE
        for (c in n) for (b in n) if (b !== c && b.v in 0.5..maxLiters && fits(c, b)) for (a in n) {
            if (a === b || a === c || a.v <= c.v) continue
            val err = abs(a.v - b.v * c.v) / a.v
            if (err >= 0.015) continue
            // целые числа на чеке — чаще номера, чем литры: одного дробного мало, если сошлось неточно
            val decimals = listOf(a, b, c).count { it.decimal }
            if (decimals == 0 || (decimals == 1 && err > 0.003)) continue
            val score = err * 20 + (3 - decimals) * 0.4 + litersPenalty(b) + pricePenalty(c) +
                (if (last == null && c.v < b.v) 0.5 else 0.0) - (if (a.v in labelled) 0.3 else 0.0)
            if (score < bestScore) { bestScore = score; best = Triple(a, b, c) }
        }
        best?.let { (a, b, c) ->
            // скидка: заплачено меньше, чем литры × цена, — верим строке «СУМА» или вычитанию «1676,17 − 35,17 = 1641,00»
            val paid = labelled.filter { it < a.v && it >= a.v * 0.7 }.minOrNull() ?: afterDiscount(a.v, n)
            // подписей нет, обе стороны похожи на цену, а от прошлой далеки обе — где литры, не угадываем
            val marked = b.litersMark || b.priceMark || c.litersMark || c.priceMark
            if (!marked && last != null && abs(c.v - last) / last > 0.25 && b.v in prices && c.v in 0.5..maxLiters &&
                litersPenalty(c) + pricePenalty(b) - litersPenalty(b) - pricePenalty(c) < 0.5
            ) return FuelScan(null, paid ?: a.v, null)
            return FuelScan(b.v, paid ?: a.v, c.v)
        }

        // тройки нет — берём только то, что подписано
        val liters = n.filter { it.litersMark && !it.priceMark && it.decimal && it.v in 0.5..maxLiters }.singleOrNull()?.v
        val price = n.filter { it.priceMark && it.v in prices }.singleOrNull()?.v
        val byLabel = labelled.filter { it <= 200_000 }.distinct().singleOrNull()
        val sum = byLabel ?: if (liters != null && price != null) round(liters * price * 100) / 100 else null
        if (liters != null || sum != null) return FuelScan(liters, sum, price)

        // табло без цены: два числа, которые дают цену, близкую к прошлой
        if (last != null) {
            val d = n.filter { it.decimal }
            val pairs = d.flatMap { a -> d.map { b -> a.v to b.v } }
                .filter { (a, b) -> a > b && b in 0.5..maxLiters && a / b in (last * 0.75)..(last * 1.35) }
            pairs.singleOrNull()?.let { (a, b) -> return FuelScan(b, a, null) }
        }
        return FuelScan(null, null, null)
    }

    /** Сумма минус скидка есть на чеке отдельным числом. Сумма без НДС получается так же — её пропускаем. */
    private fun afterDiscount(sum: Double, n: List<Num>): Double? = n.filter { x ->
        x.decimal && x.v < sum && x.v >= sum * 0.7 &&
            listOf(1.2, 1.19, 1.21, 1.09, 1.07, 1.05).none { abs(sum / x.v - it) < 0.0005 } &&
            n.any { it.decimal && abs(sum - it.v - x.v) < 0.011 }
    }.singleOrNull()?.v

    /**
     * Когда выдан чек: «27.12.2026 14:36:27». Время не прочиталось — полдень того дня.
     * Будущее, дата без времени старше трёх лет (может быть опечаткой чтения) или несколько разных дат без времени — null: не уверены.
     */
    fun receiptDate(text: String, now: Long = now(), zone: ZoneId = ZoneId.systemDefault()): Long? {
        fun at(m: MatchResult, h: Int, min: Int, years: Int = 3): Long? {
            val (d, mo, y) = m.destructured
            val year = y.toInt().let { if (it < 100) 2000 + it else it }
            val ms = runCatching { LocalDateTime.of(year, mo.toInt(), d.toInt(), h, min) }.getOrNull()?.atZone(zone)?.toInstant()?.toEpochMilli()
            return ms?.takeIf { it <= now + 5 * 60_000L && it > now - years * 366 * DAY_MS }
        }
        val dates = date.findAll(text).toList()
        val exact = dates.mapNotNull { m ->
            val tail = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 16))
            time.find(tail)?.let { at(m, it.groupValues[1].toInt(), it.groupValues[2].toInt(), years = 20) }
        }
        if (exact.isNotEmpty()) return exact.max()
        // время могло уйти в другой столбец; если оно на чеке одно — берём его
        val times = time.findAll(text).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.distinct().toList()
        val (h, min) = times.singleOrNull() ?: (12 to 0)
        // сегодня, а полдень ещё не наступил — дата верна, время ставим текущее
        return dates.mapNotNull { m -> at(m, h, min) ?: at(m, 0, 0)?.let { minOf(it + 12 * 3_600_000L, now) } }.distinct().singleOrNull()
    }
}
