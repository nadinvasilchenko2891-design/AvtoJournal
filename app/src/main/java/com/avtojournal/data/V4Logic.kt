package com.avtojournal.data

import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// ======================= Проверка подозрительных цифр =======================

/** Что именно подозрительно: по этому полю форма предложит «Исправить». */
enum class CheckField { ODOMETER, LITERS, PRICE }

data class CheckIssue(val field: CheckField, val text: String)

object Checks {
    /**
     * Проверка перед сохранением. Срабатывает только на явные несостыковки (лишняя цифра,
     * пробег меньше прошлого, литров больше бака, цена литра в разы отличается от прошлой).
     * [cost] — сумма в основной валюте.
     */
    fun record(
        type: RecordType,
        date: Long,
        odometer: Int?,
        liters: Double?,
        cost: Double,
        fuelKind: Int,
        isNew: Boolean,
        info: OdometerInfo,
        history: List<CarRecord>,
        tankVolume: Double?,
        fmt: (Int) -> String = { it.toString() },
        money: (Double) -> String = { String.format("%.2f", it) },
    ): List<CheckIssue> {
        val list = ArrayList<CheckIssue>()
        if (odometer != null && info.hasData && isNew && date >= info.lastDate - DAY_MS) {
            if (odometer < info.lastOdometer) {
                list += CheckIssue(
                    CheckField.ODOMETER,
                    "Пробег ${fmt(odometer)} меньше последнего известного (${fmt(info.lastOdometer)}).",
                )
            } else {
                val days = max(1.0, (date - info.lastDate).toDouble() / DAY_MS)
                val rate = max(info.kmPerDay ?: 100.0, 100.0)
                val allowed = max(2000.0, days * rate * 3)
                if (odometer - info.lastOdometer > allowed) {
                    list += CheckIssue(
                        CheckField.ODOMETER,
                        "Пробег ${fmt(odometer)} намного больше последнего (${fmt(info.lastOdometer)}). Возможно, лишняя цифра?",
                    )
                }
            }
        }
        if (type == RecordType.FUEL && liters != null && liters > 0) {
            if (tankVolume != null && tankVolume > 0 && liters > tankVolume * 1.15) {
                list += CheckIssue(CheckField.LITERS, "Залито ${fmtDec(liters)} л — больше объёма бака (${fmtDec(tankVolume)} л).")
            }
            if (cost > 0) {
                val price = cost / liters
                val prev = history
                    .filter { it.type == RecordType.FUEL && it.fuelKind == fuelKind && (it.liters ?: 0.0) > 0 && it.cost > 0 && it.date <= date }
                    .maxByOrNull { it.date }
                if (prev != null) {
                    val prevPrice = prev.cost / (prev.liters ?: 1.0)
                    if (price > prevPrice * 1.5 || price < prevPrice * 0.6) {
                        list += CheckIssue(
                            CheckField.PRICE,
                            "Цена литра ${money(price)} сильно отличается от прошлой заправки (${money(prevPrice)}). Проверьте сумму и литры.",
                        )
                    }
                }
            }
        }
        return list
    }

    private fun fmtDec(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else String.format(java.util.Locale("ru"), "%.1f", v)
}

// ======================= Итог после заправки =======================

data class FillReport(
    /** Первая заправка этого топлива — расход появится после следующей. */
    val first: Boolean,
    /** Заправка не до полного — расход посчитается на следующем полном баке. */
    val notFull: Boolean,
    val missedPrevious: Boolean,
    val consumption: Double?,
    val km: Int?,
    val days: Int?,
    /** Стоимость топлива на 1 км на этом участке. */
    val costPerKm: Double?,
    /** Среднее за последние 5 участков (до этого). */
    val avg5: Double?,
    /** -1 ниже, 0 на уровне, 1 выше последних 5. */
    val vsAvg: Int?,
    /** Через сколько дней примерно следующая заправка. */
    val nextInDays: Int?,
    /** Расход на участке сильно отличается от обычного — подсказка, что поправить. */
    val oddHint: String? = null,
)

object FillReports {
    fun build(records: List<CarRecord>, r: CarRecord): FillReport {
        val same = records.filter { it.type == RecordType.FUEL && it.fuelKind == r.fuelKind && it.odometer != null }
            .sortedWith(compareBy<CarRecord> { it.odometer }.thenBy { it.date })
        val first = same.none { it.id != r.id && (it.odometer ?: 0) <= (r.odometer ?: Int.MAX_VALUE) }

        val stats = Fuel.stats(records, r.fuelKind)
        val point = stats.points.lastOrNull { it.first == r.date }?.second

        var km: Int? = null
        var days: Int? = null
        var costPerKm: Double? = null
        if (point != null && r.odometer != null) {
            // предыдущий полный бак — начало участка
            val before = same.filter { it.id != r.id && (it.odometer ?: 0) < r.odometer }
            val prevFull = before.lastOrNull { it.fullTank }
            if (prevFull != null) {
                km = r.odometer - (prevFull.odometer ?: r.odometer)
                days = ((r.date - prevFull.date) / DAY_MS).toInt()
                val segCost = before.filter { (it.odometer ?: 0) > (prevFull.odometer ?: 0) }.sumOf { it.cost } + r.cost
                if (km > 0) costPerKm = segCost / km
            }
        }
        val prevPoints = stats.points.filter { it.first < r.date }.takeLast(5).map { it.second }
        val avg5 = if (prevPoints.isNotEmpty()) prevPoints.average() else null
        val vs = if (point != null && avg5 != null) when {
            point > avg5 * 1.05 -> 1
            point < avg5 * 0.95 -> -1
            else -> 0
        } else null

        // интервал между заправками (любого топлива) — по последним 6
        val all = records.filter { it.type == RecordType.FUEL }.sortedBy { it.date }.takeLast(7)
        val gaps = all.zipWithNext { a, b -> (b.date - a.date).toDouble() / DAY_MS }.filter { it > 0.2 }
        val next = if (gaps.size >= 2) gaps.average().roundToInt().coerceAtLeast(1) else null

        return FillReport(
            first = first, notFull = !r.fullTank, missedPrevious = r.missedPrevious,
            consumption = point, km = km, days = days, costPerKm = costPerKm,
            avg5 = avg5, vsAvg = vs, nextInDays = next,
            oddHint = FuelOutliers.check(records, r)?.let { FuelOutliers.hint(it) },
        )
    }
}

// ======================= Марки и модели =======================

object CarModels {
    /** Популярные марки и модели (Украина, Молдова, Румыния, ЕС). Если нет в списке — можно вписать свою. */
    val data: Map<String, List<String>> = linkedMapOf(
        "Audi" to listOf("A3", "A4", "A6", "A8", "Q3", "Q5", "Q7", "80", "100"),
        "BMW" to listOf("1 серии", "3 серии", "5 серии", "7 серии", "X1", "X3", "X5", "X6"),
        "Chevrolet" to listOf("Aveo", "Lacetti", "Cruze", "Captiva", "Epica", "Spark", "Niva"),
        "Citroen" to listOf("C3", "C4", "C5", "Berlingo", "C-Elysee", "Jumper", "Jumpy"),
        "Dacia" to listOf("Logan", "Sandero", "Duster", "Lodgy", "Dokker", "Spring", "Jogger"),
        "Daewoo" to listOf("Lanos", "Sens", "Nexia", "Matiz", "Nubira", "Leganza"),
        "Fiat" to listOf("Doblo", "Punto", "Tipo", "500", "Ducato", "Panda", "Linea"),
        "Ford" to listOf("Focus", "Fiesta", "Mondeo", "Kuga", "Fusion", "C-Max", "S-Max", "Transit", "Connect"),
        "Honda" to listOf("Civic", "Accord", "CR-V", "Jazz", "HR-V"),
        "Hyundai" to listOf("Accent", "Elantra", "Sonata", "Tucson", "Santa Fe", "i10", "i20", "i30", "Getz", "Creta"),
        "Kia" to listOf("Rio", "Ceed", "Cerato", "Sportage", "Sorento", "Optima", "Picanto", "Soul", "Niro"),
        "Lada (ВАЗ)" to listOf("2107", "2109", "2110", "Priora", "Kalina", "Granta", "Vesta", "Niva", "Largus"),
        "Land Rover" to listOf("Range Rover", "Range Rover Sport", "Discovery", "Freelander", "Evoque"),
        "Lexus" to listOf("RX", "NX", "ES", "IS", "GX", "LX"),
        "Mazda" to listOf("2", "3", "6", "CX-3", "CX-5", "CX-7", "CX-30"),
        "Mercedes-Benz" to listOf("A-класс", "C-класс", "E-класс", "S-класс", "GLC", "GLE", "ML", "Sprinter", "Vito", "Viano"),
        "Mitsubishi" to listOf("Lancer", "Outlander", "ASX", "Pajero", "L200", "Colt"),
        "Nissan" to listOf("Qashqai", "X-Trail", "Juke", "Note", "Micra", "Almera", "Primera", "Leaf", "Navara"),
        "Opel" to listOf("Astra", "Vectra", "Insignia", "Corsa", "Zafira", "Meriva", "Mokka", "Combo", "Vivaro"),
        "Peugeot" to listOf("206", "207", "208", "307", "308", "407", "508", "2008", "3008", "Partner", "Expert"),
        "Renault" to listOf("Logan", "Megane", "Scenic", "Clio", "Duster", "Kangoo", "Laguna", "Fluence", "Trafic", "Master"),
        "Seat" to listOf("Leon", "Ibiza", "Toledo", "Altea", "Ateca", "Alhambra"),
        "Skoda" to listOf("Octavia", "Fabia", "Superb", "Rapid", "Kodiaq", "Karoq", "Yeti", "Roomster", "Scala", "Kamiq"),
        "Subaru" to listOf("Forester", "Outback", "Impreza", "Legacy", "XV"),
        "Suzuki" to listOf("Vitara", "Grand Vitara", "SX4", "Swift", "Jimny"),
        "Tesla" to listOf("Model 3", "Model Y", "Model S", "Model X"),
        "Toyota" to listOf("Corolla", "Camry", "RAV4", "Land Cruiser", "Prado", "Auris", "Yaris", "Avensis", "C-HR", "Hilux"),
        "Volkswagen" to listOf("Golf", "Passat", "Jetta", "Polo", "Touran", "Tiguan", "Touareg", "Caddy", "Transporter", "Sharan", "Bora", "ID.4"),
        "Volvo" to listOf("XC60", "XC90", "XC40", "S60", "S80", "V70", "V40"),
        "ЗАЗ" to listOf("Sens", "Lanos", "Forza", "Vida", "Таврия", "Славута"),
        "ГАЗ" to listOf("Газель", "Соболь", "3110 Волга"),
        "УАЗ" to listOf("Patriot", "Хантер", "Буханка"),
    )

    val brands: List<String> get() = data.keys.toList()

    fun models(brand: String): List<String> =
        data.entries.firstOrNull { it.key.equals(brand.trim(), ignoreCase = true) || it.key.substringBefore(" (").equals(brand.trim(), true) }
            ?.value.orEmpty()
}

// ======================= Импорт CSV =======================

/** Результат разбора CSV: готовые записи для выбранной машины. */
data class CsvParsed(
    val rows: List<CsvRow>,
    /** Названия машин из колонки «Автомобиль» (если файл с несколькими машинами). */
    val vehicleNames: List<String>,
    val unreadable: Int,
)

data class CsvRow(
    val vehicleName: String,
    val type: RecordType,
    val title: String,
    val date: Long,
    val odometer: Int?,
    val cost: Double,
    val liters: Double?,
    val fullTank: Boolean,
    val missedPrevious: Boolean,
    val place: String,
    val notes: String,
    val payment: String = "",
)

/**
 * Импорт истории из CSV: наш экспорт, Drivvo, Fuelio, Fuelly и обычные таблицы Excel.
 * Колонки ищутся по названиям (рус/укр/англ/порт), порядок не важен.
 * Файл может состоять из нескольких разделов (заправки, обслуживание, расходы) — у каждого свой заголовок.
 */
object CsvImport {
    private enum class Col { DATE, TIME, ODO, TOTAL, LITERS, UNIT_PRICE, TYPE, TITLE, FULL, PARTIAL, MISSED, PLACE, NOTES, VEHICLE, FUEL, PAY }

    private val synonyms: List<Pair<Col, List<String>>> = listOf(
        Col.VEHICLE to listOf("автомобиль", "автомобіль", "vehicle", "car_name", "car", "veículo", "veiculo"),
        Col.DATE to listOf("дата", "date", "data", "fuelup_date"),
        Col.TIME to listOf("время", "час", "time", "hora"),
        Col.ODO to listOf("пробег", "пробіг", "одометр", "odometer", "odômetro", "odometro", "mileage", "odo"),
        Col.UNIT_PRICE to listOf("цена за", "ціна за", "price/", "price per", "unit price", "preço", "preco", "цена литра", "ціна", "цена", "price"),
        Col.LITERS to listOf("литр", "літр", "liters", "litres", "litros", "volume", "объем", "объём", "обсяг", "quantity", "кол-во"),
        Col.TOTAL to listOf("стоимость", "вартість", "сумма", "сума", "total", "cost", "valor total", "valor", "amount", "итого"),
        Col.TYPE to listOf("тип", "type", "tipo", "категория", "category"),
        Col.TITLE to listOf("название", "назва", "title", "описание", "description", "service", "обслуживание", "serviço", "servico", "despesa", "expense"),
        Col.MISSED to listOf("missed", "пропущ", "esqueceu"),
        Col.PARTIAL to listOf("partial", "частич", "parcial"),
        Col.FULL to listOf("полный", "повний", "full", "tanque cheio", "completo"),
        Col.PLACE to listOf("место", "місце", "азс", "station", "posto", "place", "location", "local"),
        Col.NOTES to listOf("заметк", "нотатк", "примеч", "notes", "note", "observ", "comment", "комментар"),
        Col.FUEL to listOf("топливо", "пальне", "fuel", "combust"),
        Col.PAY to listOf("оплата", "оплати", "payment", "pagamento"),
    )

    fun decode(bytes: ByteArray): String {
        var start = 0
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) start = 3
        val utf = String(bytes, start, bytes.size - start, Charsets.UTF_8)
        return if (utf.contains('�')) String(bytes, charset("windows-1251")) else utf
    }

    fun parse(text: String): CsvParsed {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val delim = listOf(';', '\t', ',').maxBy { d -> lines.take(30).sumOf { l -> l.count { it == d } } }
        var cols: Map<Col, Int>? = null
        var section: RecordType? = null
        val rows = ArrayList<CsvRow>()
        var bad = 0
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) { section = sectionType(line); cols = null; continue }
            val cells = split(line, delim)
            val header = headerMap(cells)
            if (header != null) { cols = header; continue }
            val c = cols
            if (c == null) {
                // строка-название раздела без «#» («Заправки», «Refuelling»)
                if (cells.count { it.isNotBlank() } == 1) sectionType(cells.first { it.isNotBlank() })?.let { section = it }
                continue
            }
            val row = toRow(cells, c, section)
            if (row == null) bad++ else rows += row
        }
        return CsvParsed(rows, rows.map { it.vehicleName }.filter { it.isNotBlank() }.distinct(), bad)
    }

    private fun headerMap(cells: List<String>): Map<Col, Int>? {
        val m = HashMap<Col, Int>()
        cells.forEachIndexed { i, cell ->
            val h = cell.trim().lowercase()
            if (h.isEmpty() || h.any { it.isDigit() } && h.length < 4) return@forEachIndexed
            for ((col, words) in synonyms) {
                if (col in m) continue
                if (words.any { w -> h == w || h.startsWith(w) || (w.length >= 4 && h.contains(w)) }) {
                    // «Цена» без «за литр» в разделе обслуживания — это сумма
                    m[col] = i; break
                }
            }
        }
        val ok = Col.DATE in m && (Col.ODO in m || Col.TOTAL in m || Col.LITERS in m || Col.UNIT_PRICE in m)
        if (!ok) return null
        // в заголовке не должно быть дат: иначе это строка данных
        if (cells.any { parseDate(it) != null }) return null
        return m
    }

    private fun sectionType(s: String): RecordType? {
        val t = s.lowercase()
        return when {
            listOf("заправ", "refuel", "fuel", "abastec", "пальн").any { it in t } -> RecordType.FUEL
            listOf("обслуж", "servi", "manuten", "maintenance", "ремонт", "repair").any { it in t } -> RecordType.SERVICE
            listOf("расход", "витрат", "expens", "despes", "cost").any { it in t } -> RecordType.OTHER
            else -> null
        }
    }

    fun typeOf(s: String): RecordType? {
        val t = s.trim().lowercase()
        if (t.isEmpty()) return null
        RecordType.entries.firstOrNull { it.title.lowercase() == t || it.name.lowercase() == t }?.let { return it }
        return when {
            listOf("заправ", "refuel", "fuel", "abastec", "пальн").any { it in t } -> RecordType.FUEL
            listOf("диагност", "diagn").any { it in t } -> RecordType.DIAG
            listOf("ремонт", "repair", "reparo").any { it in t } -> RecordType.REPAIR
            listOf("то", "service", "servi", "обслуж", "manuten", "масл", "oil", "óleo").any { it == t || (it.length > 2 && it in t) } -> RecordType.SERVICE
            listOf("запчаст", "part", "peça").any { it in t } -> RecordType.PARTS
            listOf("шин", "tire", "tyre", "pneu").any { it in t } -> RecordType.TIRES
            listOf("мойк", "мийк", "wash", "lavag").any { it in t } -> RecordType.WASH
            listOf("страх", "insur", "seguro", "осаго", "каско").any { it in t } -> RecordType.INSURANCE
            listOf("штраф", "fine", "multa").any { it in t } -> RecordType.FINE
            else -> null
        }
    }

    private fun toRow(cells: List<String>, c: Map<Col, Int>, section: RecordType?): CsvRow? {
        fun cell(col: Col) = c[col]?.let { cells.getOrNull(it) }?.trim().orEmpty()
        val dateStr = cell(Col.DATE)
        var date = parseDate(dateStr) ?: return null
        if (Col.TIME in c) parseTime(cell(Col.TIME))?.let { (h, m) ->
            date = Calendar.getInstance().apply { timeInMillis = date; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }.timeInMillis
        }
        val odo = parseNumber(cell(Col.ODO))?.roundToInt()?.takeIf { it > 0 }
        val liters = parseNumber(cell(Col.LITERS))?.takeIf { it > 0 }
        val unit = parseNumber(cell(Col.UNIT_PRICE))
        var total = parseNumber(cell(Col.TOTAL))
        if (total == null && unit != null) total = if (liters != null) unit * liters else unit
        val typeText = cell(Col.TYPE)
        val type = typeOf(typeText) ?: section ?: if (liters != null) RecordType.FUEL else RecordType.OTHER
        if (odo == null && total == null && liters == null) return null
        val title = cell(Col.TITLE).ifBlank { if (typeOf(typeText) == null) typeText else "" }.ifBlank { type.title }
        val fullCell = cell(Col.FULL).lowercase()
        val partial = yes(cell(Col.PARTIAL))
        val full = when {
            Col.PARTIAL in c -> !partial
            Col.FULL in c -> fullCell.isEmpty() || yes(fullCell)
            else -> true
        }
        return CsvRow(
            vehicleName = cell(Col.VEHICLE),
            type = type,
            title = title,
            date = date,
            odometer = odo,
            cost = total ?: 0.0,
            liters = if (type == RecordType.FUEL) liters else null,
            fullTank = full,
            missedPrevious = yes(cell(Col.MISSED)),
            place = cell(Col.PLACE),
            notes = cell(Col.NOTES),
            payment = cell(Col.PAY),
        )
    }

    private fun yes(s: String): Boolean {
        val t = s.trim().lowercase()
        return t in setOf("1", "да", "так", "yes", "y", "true", "sim", "x", "+", "✓")
    }

    fun split(line: String, d: Char): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && q && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                ch == '"' -> q = !q
                ch == d && !q -> { out += sb.toString(); sb.clear() }
                else -> sb.append(ch)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    /** «1 234,56», «1,234.56», «R$ 1.234,56», «12,5» → число. */
    fun parseNumber(s: String): Double? {
        val t = s.filter { it.isDigit() || it == ',' || it == '.' || it == '-' }
        if (t.isEmpty() || t.none { it.isDigit() }) return null
        val lastComma = t.lastIndexOf(','); val lastDot = t.lastIndexOf('.')
        val norm = when {
            lastComma >= 0 && lastDot >= 0 ->
                if (lastComma > lastDot) t.replace(".", "").replace(',', '.') else t.replace(",", "")
            lastComma >= 0 -> if (t.count { it == ',' } > 1) t.replace(",", "") else t.replace(',', '.')
            t.count { it == '.' } > 1 -> t.replace(".", "")
            else -> t
        }
        return norm.toDoubleOrNull()
    }

    private val dateRe = Regex("""(\d{1,4})[./\-](\d{1,2})[./\-](\d{1,4})(?:[ T]+(\d{1,2}):(\d{2}))?""")

    fun parseDate(s: String): Long? {
        val m = dateRe.find(s.trim()) ?: return null
        val (a, b, c) = Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        val (y, mo, d) = when {
            m.groupValues[1].length == 4 -> Triple(a, b, c)            // 2024-03-15
            b > 12 && a <= 12 -> Triple(c, a, b)                       // 03/15/2024 (американский)
            else -> Triple(c, b, a)                                    // 15.03.2024
        }
        val year = if (y < 100) 2000 + y else y
        if (mo !in 1..12 || d !in 1..31 || year !in 1950..2100) return null
        return Calendar.getInstance().apply {
            clear()
            set(year, mo - 1, d, m.groupValues[4].toIntOrNull() ?: 12, m.groupValues[5].toIntOrNull() ?: 0)
        }.timeInMillis
    }

    private fun parseTime(s: String): Pair<Int, Int>? {
        val m = Regex("""(\d{1,2}):(\d{2})""").find(s) ?: return null
        return m.groupValues[1].toInt() to m.groupValues[2].toInt()
    }

    /** Записи для машины; повторы (та же дата, тип, сумма и пробег) пропускаются. */
    fun toRecords(rows: List<CsvRow>, vehicleId: String, existing: List<CarRecord>): Pair<List<CarRecord>, Int> {
        fun key(type: RecordType, date: Long, cost: Double, odo: Int?) =
            "${type.name}|${date / DAY_MS}|${(cost * 100).roundToInt()}|${odo ?: -1}"
        val seen = existing.map { key(it.type, it.date, it.cost, it.odometer) }.toHashSet()
        var dup = 0
        val out = ArrayList<CarRecord>()
        for (r in rows) {
            val k = key(r.type, r.date, r.cost, r.odometer)
            if (!seen.add(k)) { dup++; continue }
            out += CarRecord(
                vehicleId = vehicleId, type = r.type, title = r.title, date = r.date,
                odometer = r.odometer, cost = (r.cost * 100).roundToInt() / 100.0, liters = r.liters,
                place = r.place, notes = r.notes, fullTank = r.fullTank, missedPrevious = r.missedPrevious,
                paymentMethod = r.payment,
            )
        }
        return out to dup
    }

    /** Для подсказки, что повторный импорт ничего не задвоит. */
    fun sameDay(a: Long, b: Long) = abs(a - b) < DAY_MS
}
