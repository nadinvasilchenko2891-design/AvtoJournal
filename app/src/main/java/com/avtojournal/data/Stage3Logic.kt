package com.avtojournal.data

import kotlin.math.abs

// ======================= Голосовой ввод =======================

/** Что удалось понять из фразы. null — не сказано (поле не трогаем). */
data class VoiceResult(
    val text: String,
    val type: RecordType? = null,
    val amount: Double? = null,
    /** Код иностранной валюты; "" — основная; null — не сказано. */
    val currency: String? = null,
    val odometer: Int? = null,
    val liters: Double? = null,
    val place: String? = null,
    val fuelKind: Int? = null,
    val fullTank: Boolean? = null,
    val title: String? = null,
)

/**
 * Разбор фразы без ИИ, только по правилам: числа, единицы («литров», «км», «гривен»), ключевые слова
 * и названия мест из справочника. Ничего не выдумывает: не нашли — поле остаётся пустым.
 */
object VoiceParser {
    private val units = mapOf(
        "ноль" to 0, "один" to 1, "одна" to 1, "одну" to 1, "два" to 2, "две" to 2, "три" to 3, "четыре" to 4,
        "пять" to 5, "шесть" to 6, "семь" to 7, "восемь" to 8, "девять" to 9, "десять" to 10,
        "одиннадцать" to 11, "двенадцать" to 12, "тринадцать" to 13, "четырнадцать" to 14, "пятнадцать" to 15,
        "шестнадцать" to 16, "семнадцать" to 17, "восемнадцать" to 18, "девятнадцать" to 19,
        "двадцать" to 20, "тридцать" to 30, "сорок" to 40, "пятьдесят" to 50, "шестьдесят" to 60,
        "семьдесят" to 70, "восемьдесят" to 80, "девяносто" to 90,
        "сто" to 100, "двести" to 200, "триста" to 300, "четыреста" to 400, "пятьсот" to 500,
        "шестьсот" to 600, "семьсот" to 700, "восемьсот" to 800, "девятьсот" to 900,
    )

    /** «двести десять тысяч девятьсот» → «210900», «210 637» → «210637», «40,5» → «40.5». */
    fun normalizeNumbers(text: String): String {
        var t = " " + text.lowercase().replace('ё', 'е') + " "
        // «210 637» → «210637» (группы тысяч)
        t = Regex("""(?<=\d) (?=\d{3}(?!\d))""").replace(t, "")
        t = Regex("""(\d)[,](\d)""").replace(t) { "${it.groupValues[1]}.${it.groupValues[2]}" }
        val tokens = t.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var total = 0L
        var group = 0L
        var inNum = false
        fun flush() {
            if (inNum) out += (total + group).toString()
            total = 0; group = 0; inNum = false
        }
        val unitWords = Regex("^(грн|гривен|гривн|лей|ле|евро|долл|литр|л$|км|километр|тысяч|рубл|злот)")
        for ((idx, raw) in tokens.withIndex()) {
            val w = raw.trim(',', '.', '!', '?')
            var u = units[w]
            // «СТО» (станция) — не число, если дальше нет числа или единицы
            if (w == "сто" && !inNum) {
                val next = tokens.getOrNull(idx + 1)?.trim(',', '.') ?: ""
                if (units[next] == null && next.toDoubleOrNull() == null && !unitWords.containsMatchIn(next)) u = null
            }
            val d = w.toLongOrNull()
            when {
                d != null && !w.contains('.') -> {
                    // «210 тысяч 900»: после «тысяч» цифры продолжают число, иначе — новое число
                    if (inNum && group == 0L && total > 0) group = d
                    else { flush(); group = d; inNum = true }
                }
                u != null -> { group += u; inNum = true }
                w.startsWith("тысяч") && (inNum || w == "тысяча") -> {
                    total += (if (group == 0L) 1 else group) * 1000; group = 0; inNum = true
                }
                w == "полтора" || w == "полторы" -> { out += "1.5" }
                else -> { flush(); out += raw }
            }
        }
        flush()
        // «45 запятая 5» → «45.5»
        return out.joinToString(" ").replace(Regex("""(\d+) (?:запятая|точка) (\d+)""")) { "${it.groupValues[1]}.${it.groupValues[2]}" }
    }

    private val tr = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i",
        'й' to "i", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s",
        'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "c", 'ч' to "ch", 'ш' to "sh", 'щ' to "sh", 'ы' to "y",
        'э' to "e", 'ю' to "yu", 'я' to "ya", 'і' to "i", 'ї' to "i", 'є' to "e", 'ь' to "", 'ъ' to "",
    )

    /** «окко» и «okko» → одинаково, чтобы находить места, записанные латиницей. */
    fun translit(s: String): String = s.lowercase().map { c -> tr[c] ?: c.toString() }.joinToString("")
        .replace("w", "v").replace("ck", "k")

    /** «болградской» ~ «болградская»: общее начало почти во всё слово. */
    private fun stemMatch(a: String, b: String): Boolean {
        if (a.length < 4 || b.length < 4) return false
        val common = a.zip(b).takeWhile { it.first == it.second }.size
        return common >= maxOf(4, minOf(a.length, b.length) - 3)
    }

    private data class Num(val value: Double, val start: Int, val end: Int)

    fun parse(text: String, places: List<String> = emptyList(), biFuel: Boolean = false, lastOdometer: Int = 0): VoiceResult {
        val t = normalizeNumbers(text)
        val nums = Regex("""\d+(?:\.\d+)?""").findAll(t).map { Num(it.value.toDouble(), it.range.first, it.range.last + 1) }.toMutableList()
        fun after(n: Num, len: Int = 14) = t.substring(n.end, minOf(t.length, n.end + len)).trim()
        fun before(n: Num, len: Int = 16) = t.substring(maxOf(0, n.start - len), n.start).trim()

        var liters: Double? = null
        var odometer: Int? = null
        var amount: Double? = null
        var currency: String? = null
        val used = HashSet<Num>()

        // литры
        nums.firstOrNull { Regex("""^(литр|л(?!\p{L}))""").containsMatchIn(after(it)) }?.let { liters = it.value; used += it }
        // пробег: «пробег 210900», «210900 км»
        nums.filter { it !in used }.firstOrNull {
            Regex("""(пробег|одометр|пробеге)\s*$""").containsMatchIn(before(it)) || Regex("""^(км|километр)""").containsMatchIn(after(it))
        }?.let { odometer = it.value.toInt(); used += it }
        // сумма с валютой
        val curRe = Regex("""^(грн|гривен|гривн|гривны|гривна|₴|лей|леев|лея|lei|евро|€|доллар|долл|\$|злот|рон)""")
        nums.filter { it !in used }.firstOrNull { curRe.containsMatchIn(after(it)) }?.let { n ->
            amount = n.value; used += n
            val w = after(n)
            currency = when {
                w.startsWith("ле") || w.startsWith("lei") -> "MDL"
                w.startsWith("евро") || w.startsWith("€") -> "EUR"
                w.startsWith("дол") || w.startsWith("$") -> "USD"
                w.startsWith("злот") -> "PLN"
                w.startsWith("рон") -> "RON"
                else -> ""
            }
        }
        // сумма после «на / за / стоимость»
        if (amount == null) {
            nums.filter { it !in used }.firstOrNull { Regex("""(?<!\p{L})(на|за|стоимость|сумма|заплатил|стоило|стоит|отдал)\s*$""").containsMatchIn(before(it)) }
                ?.let { amount = it.value; used += it }
        }
        // пробег по смыслу: большое число рядом с последним известным
        if (odometer == null && lastOdometer > 0) {
            nums.filter { it !in used && it.value >= 1000 && abs(it.value - lastOdometer) < 50_000 }.minByOrNull { abs(it.value - lastOdometer) }
                ?.let { odometer = it.value.toInt(); used += it }
        }

        val type = when {
            Regex("долил|долив").containsMatchIn(t) && t.contains("масл") -> RecordType.OIL
            Regex("заправ|залил|заливал").containsMatchIn(t) || (liters != null && Regex("дизел|бензин|газ|пропан|топлив|солярк").containsMatchIn(t)) -> RecordType.FUEL
            t.contains("диагност") || t.contains("ошибк") -> RecordType.DIAG
            Regex("мойк|помыл|мыл машину").containsMatchIn(t) -> RecordType.WASH
            t.contains("штраф") -> RecordType.FINE
            Regex("страхов|осаго|каско|зелен").containsMatchIn(t) -> RecordType.INSURANCE
            Regex("шин|резин|переобу").containsMatchIn(t) -> RecordType.TIRES
            Regex("(?<!\\p{L})то(?!\\p{L})|техобслуж|поменял масло|замена масла|заменил масло").containsMatchIn(t) -> RecordType.SERVICE
            Regex("ремонт|починил|заменил|поменял|меняли").containsMatchIn(t) -> RecordType.REPAIR
            Regex("купил|покупк").containsMatchIn(t) -> RecordType.PARTS
            else -> null
        }

        // если сумма не найдена — оставшееся число (не литры, не пробег)
        if (amount == null) {
            nums.filter { it !in used && (odometer == null || it.value < 1000 || type != RecordType.FUEL) }
                .firstOrNull { it.value > 0 }?.let { if (!(type == RecordType.OIL && liters == null)) { amount = it.value; used += it } }
        }
        // «долил пол литра / 0.5»
        if (type == RecordType.OIL && liters == null) {
            val small = nums.firstOrNull { it !in used && it.value <= 5 }
            if (small != null) { liters = small.value; used += small }
            else if (t.contains("пол литра") || t.contains("пол-литра")) liters = 0.5
        }

        val kind = when {
            biFuel && Regex("(?<!\\p{L})газ|пропан|гбо").containsMatchIn(t) -> 1
            Regex("бензин|дизел|солярк|(?<!\\p{L})дт(?!\\p{L})").containsMatchIn(t) -> 0
            else -> null
        }
        val full = when {
            Regex("не полн|неполн|не до полного").containsMatchIn(t) -> false
            Regex("полный|до полного|под горлышко|полный бак").containsMatchIn(t) -> true
            else -> null
        }

        // место: слово из названия места есть во фразе («окко» = «OKKO»)
        val words = t.split(Regex("[^\\p{L}\\d]+")).filter { it.length >= 3 }.map { translit(it) }.toSet()
        val place = places.mapNotNull { p ->
            val pw = p.lowercase().split(Regex("[^\\p{L}\\d]+")).filter { it.length >= 3 }.map { translit(it) }
            val hit = pw.count { w -> words.any { it == w || stemMatch(it, w) } }
            if (hit > 0) p to hit else null
        }.maxByOrNull { it.second }?.first

        // название — начало фразы до первого числа (для работ и покупок)
        val title = if (type != null && type != RecordType.FUEL) {
            val firstNum = nums.minOfOrNull { it.start } ?: t.length
            t.substring(0, firstNum).replace(Regex("(?<!\\p{L})(на|за|пробег|и)\\s*$"), "").trim().trim(',', '.')
                .takeIf { it.length >= 3 }?.replaceFirstChar { it.uppercase() }
        } else null

        return VoiceResult(text, type, amount, currency, odometer, liters, place, kind, full, title)
    }
}

// ======================= Распознавание фото =======================

data class FuelScan(val liters: Double?, val sum: Double?, val price: Double?)

/** Разбор текста, распознанного с фото (одометр, табло колонки, чек заправки). */
object ScanParser {
    fun numbers(text: String): List<Double> {
        val t = text.replace(Regex("""(?<=\d)[ ](?=\d{3}\b)"""), "")
        return Regex("""\d+(?:[.,]\d{1,3})?""").findAll(t)
            .mapNotNull { it.value.replace(',', '.').toDoubleOrNull() }.toList()
    }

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
     * даже если подписи («ЛІТРИ», «СУМА», «ГРН») распознались с ошибками.
     */
    fun fuel(text: String, lastPrice: Double? = null): FuelScan {
        val n = numbers(text).filter { it > 0 }.distinct().take(16)
        val pr = if (lastPrice != null && lastPrice > 0) (lastPrice * 0.6)..(lastPrice * 1.6) else 0.8..150.0
        // кандидаты «сумма = литры × цена»; если цена прошлой заправки известна — ближайшая к ней,
        // иначе считаем ценой большее из двух чисел
        var best: Triple<Double, Double, Double>? = null
        var bestScore = Double.MAX_VALUE
        for (a in n) for (b in n) for (c in n) {
            if (a == b || a == c || b == c) continue
            if (c !in pr || b !in 0.5..200.0 || a <= c) continue
            val err = abs(a - b * c) / a
            if (err >= 0.015) continue
            val score = err + if (lastPrice != null && lastPrice > 0) abs(c - lastPrice) / lastPrice else (if (c >= b) 0.0 else 0.5)
            if (score < bestScore) { bestScore = score; best = Triple(a, b, c) }
        }
        best?.let { (sum, liters, price) -> return FuelScan(liters, sum, price) }
        // запасной вариант: число перед «л / l / литр»
        val litersRe = Regex("""(\d+(?:[.,]\d+)?)\s*(л|l|литр|lit)""", RegexOption.IGNORE_CASE)
        val liters = litersRe.find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        val sum = n.filter { it != liters }.maxOrNull()
        return FuelScan(liters, sum, null)
    }
}

// ======================= Поиск запчасти по артикулу =======================

data class PartStore(val name: String, val template: String) {
    fun url(query: String): String = template.replace("{q}", java.net.URLEncoder.encode(query.trim(), "UTF-8"))
}

object PartSearch {
    /** По умолчанию — поиск по сайту магазина через Google: работает всегда, даже если сайт сменит адреса. */
    val defaults = listOf(
        PartStore("Autodoc", "https://www.google.com/search?q={q}+site%3Aautodoc.ua"),
        PartStore("Exist.ua", "https://www.google.com/search?q={q}+site%3Aexist.ua"),
        PartStore("Elit.ua", "https://www.google.com/search?q={q}+site%3Aelit.ua"),
    )

    fun parse(s: String): List<PartStore> = s.split('\n').mapNotNull { l ->
        val i = l.indexOf('|')
        if (i <= 0) null else PartStore(l.substring(0, i).trim(), l.substring(i + 1).trim())
    }.filter { it.template.contains("{q}") }

    fun format(list: List<PartStore>) = list.joinToString("\n") { "${it.name}|${it.template}" }

    /** Что искать: артикул, а если его нет — производитель + название. */
    fun query(name: String, brand: String, number: String): String =
        if (number.isNotBlank()) listOf(brand, number).filter { it.isNotBlank() }.joinToString(" ")
        else listOf(brand, name).filter { it.isNotBlank() }.joinToString(" ")
}

// ======================= Способы оплаты =======================

object PayMethods {
    val defaults = listOf("Наличные", "Карта")
    fun parse(s: String) = s.split(';').map { it.trim() }.filter { it.isNotEmpty() }
    fun format(l: List<String>) = l.joinToString(";")
}
