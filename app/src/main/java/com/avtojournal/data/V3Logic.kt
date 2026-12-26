package com.avtojournal.data

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.min

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

/** Коды ошибок OBD-II и коды производителей (VAG и др.). */
object ErrorCodes {
    /** «p 0128» → «P0128», «16 502» → «16502». */
    fun normalize(s: String): String = s.filterNot { it.isWhitespace() || it == '-' }.uppercase()

    /**
     * Стандартный (общий для всех марок) код: P0xxx, P2xxx, P34xx–P39xx, B0/B2, C0/C2, U0/U2.
     * Коды производителя (P1xxx, P30–P33, B1/B3, C1/C3, U1/U3) и 5-значные коды VAG — у каждой машины свои.
     */
    fun isGeneric(code: String): Boolean {
        val c = normalize(code)
        if (c.length != 5 || c[0] !in "PBCU") return false
        if (!c.substring(1).all { it.isDigit() || it in 'A'..'F' }) return false
        return when (c[1]) {
            '0', '2' -> true
            '3' -> c[0] == 'P' && c[2] in '4'..'9'
            else -> false
        }
    }

    /** Подпись типа кода для бейджа. */
    fun kindTitle(code: String): String {
        val c = normalize(code)
        return when {
            isGeneric(c) -> "общий"
            c.length == 5 && c.all { it.isDigit() } -> "VAG"
            c.isNotEmpty() && c[0] in "PBCU" -> "марки"
            else -> "свой"
        }
    }

    /** Ключ справочника: для общих кодов — "" (одно описание на все машины), иначе id машины. */
    fun descriptionOwner(code: String, vehicleId: String): String = if (isGeneric(code)) "" else vehicleId
}

object Passport {
    val suggestedLabels = listOf(
        "Двигатель",
        "Масло в двигатель (объём, допуск)",
        "Масло в КПП",
        "Антифриз",
        "Размер шин",
        "Давление в шинах",
        "Аккумулятор",
        "Лампы (ближний / дальний / габариты)",
        "Щётки стеклоочистителя",
        "Код краски",
        "Код радио / ключа",
    )

    fun decode(s: String): List<PassportField> =
        if (s.isBlank()) emptyList()
        else runCatching { json.decodeFromString(ListSerializer(PassportField.serializer()), s) }.getOrDefault(emptyList())

    fun encode(list: List<PassportField>): String {
        val clean = list.map { PassportField(it.label.trim(), it.value.trim()) }.filter { it.label.isNotBlank() && it.value.isNotBlank() }
        return if (clean.isEmpty()) "" else json.encodeToString(ListSerializer(PassportField.serializer()), clean)
    }
}

object Kits {
    fun decode(s: String): List<KitPart> =
        if (s.isBlank()) emptyList()
        else runCatching { json.decodeFromString(ListSerializer(KitPart.serializer()), s) }.getOrDefault(emptyList())

    fun encode(list: List<KitPart>): String =
        if (list.isEmpty()) "" else json.encodeToString(ListSerializer(KitPart.serializer()), list)

    fun fromPart(p: Part) = KitPart(p.name, p.brand, p.partNumber, p.quantity, p.price, p.shop)

    fun toPart(k: KitPart, recordId: String) = Part(
        recordId = recordId, name = k.name, brand = k.brand, partNumber = k.partNumber,
        quantity = k.quantity, price = k.price, shop = k.shop,
    )
}

/** «Что стоит сейчас»: последняя установленная запчасть каждого вида и что было до неё. */
data class InstalledPart(
    val current: PartWithRecord,
    val previous: PartWithRecord?,
)

object Installed {
    fun key(name: String) = name.trim().lowercase().replace(Regex("\\s+"), " ")

    fun compute(parts: List<PartWithRecord>): List<InstalledPart> =
        parts.filter { it.part.name.isNotBlank() }
            .groupBy { key(it.part.name) }
            .values
            .map { list ->
                val sorted = list.sortedByDescending { it.recordDate }
                InstalledPart(sorted[0], sorted.getOrNull(1))
            }
            .sortedByDescending { it.current.recordDate }

    /** Прошлая такая же запчасть, у которой на дату [at] ещё действует гарантия. */
    fun underWarranty(parts: List<PartWithRecord>, name: String, at: Long): PartWithRecord? {
        val k = key(name)
        if (k.length < 3) return null
        return parts.filter { key(it.part.name) == k && (it.part.warrantyUntil ?: 0L) >= at && it.recordDate <= at }
            .maxByOrNull { it.recordDate }
    }
}

object Places {
    /** Место по названию. Одинаковых несколько (два Саши) — сначала того же вида, затем заведённое раньше. */
    fun byName(places: List<Place>, name: String, kind: String): Place? =
        places.filter { it.name.trim().equals(name.trim(), ignoreCase = true) }
            .minWithOrNull(compareBy<Place> { it.kind != kind }.thenBy { it.createdAt }.thenBy { it.id })

    /**
     * «Объединить» из копии: (что сохранить, чужой id → свой id того же места).
     * То же место с другого телефона (один тёзка с каждой стороны) не дублируем. Два Саши в одной копии — разные люди.
     */
    fun merge(existing: List<Place>, incoming: List<Place>): Pair<List<Place>, Map<String, String>> {
        val byId = existing.associateBy { it.id }
        val incomingIds = incoming.map { it.id }.toSet()
        fun key(p: Place) = p.kind to p.name.trim().lowercase()
        val here = existing.groupBy(::key)
        val there = incoming.groupBy(::key)
        val save = ArrayList<Place>()
        val same = HashMap<String, String>()
        for (inc in incoming) {
            val ex = byId[inc.id]
            if (ex != null) { if (inc.updatedAt > ex.updatedAt) save += inc; continue }
            val twin = here[key(inc)]?.singleOrNull()?.takeIf { it.id !in incomingIds && there[key(inc)]?.size == 1 }
            if (twin != null) same[inc.id] = twin.id else save += inc
        }
        return save to same
    }

    /** Сколько записей и запчастей у места (по карте из CarRepository.placeUsage). */
    fun uses(usage: Map<String, Int>, p: Place): Int = (usage[p.id] ?: 0) + (usage[p.name.trim().lowercase()] ?: 0)

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Похоже ли на одно и то же место: «Болградская СТО» / «болградская сто» / «Болградская CTO». */
    fun similar(a: String, b: String): Boolean {
        val x = norm(a); val y = norm(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        if (min(x.length, y.length) >= 5 && (x.contains(y) || y.contains(x))) return true
        if (min(x.length, y.length) >= 6 && abs(x.length - y.length) <= 2 && distance(x, y) <= 2) return true
        return false
    }

    /** Группы похожих мест одного вида (для подсказки «Объединить»). */
    fun duplicates(places: List<Place>): List<List<Place>> {
        val used = HashSet<String>()
        val groups = ArrayList<List<Place>>()
        for (p in places) {
            if (p.id in used) continue
            val g = places.filter { it.id !in used && it.kind == p.kind && (it.id == p.id || similar(it.name, p.name)) }
                // совсем одинаковые имена заводят нарочно (два Саши) — не предлагаем их склеить
                .distinctBy { it.name.trim() }
            if (g.size > 1) { groups += g; g.forEach { used += it.id } }
        }
        return groups
    }

    private fun distance(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return d[b.length]
    }

    /** Вид места по записи. */
    fun kindFor(type: RecordType): String = when (type) {
        RecordType.FUEL -> PlaceKind.FUEL
        RecordType.PARTS -> PlaceKind.SHOP
        else -> PlaceKind.SERVICE
    }
}

/** Иностранные валюты: код → обозначение. */
data class Currency(val code: String, val symbol: String)

object Currencies {
    val defaults = listOf(
        Currency("MDL", "лей"),
        Currency("EUR", "€"),
        Currency("RON", "lei"),
        Currency("USD", "$"),
        Currency("PLN", "zł"),
    )

    fun parse(s: String): List<Currency> =
        s.split(';').mapNotNull { e ->
            val parts = e.split(':')
            if (parts.size == 2 && parts[0].isNotBlank()) Currency(parts[0].trim().uppercase(), parts[1].trim()) else null
        }

    fun format(list: List<Currency>) = list.joinToString(";") { "${it.code}:${it.symbol}" }
}

/** Период для журнала и статистики. */
enum class Period(val title: String) {
    MONTH("Месяц"), YEAR("Год"), ALL("Всё время");

    fun start(nowMs: Long = now()): Long? {
        if (this == ALL) return null
        return Calendar.getInstance().apply {
            timeInMillis = nowMs
            if (this@Period == YEAR) set(Calendar.MONTH, 0)
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun contains(t: Long, nowMs: Long = now()): Boolean = start(nowMs)?.let { t >= it } ?: true
}

/** Статистика по местам. */
data class PlaceSpend(val name: String, val total: Double, val count: Int)
data class FuelPlacePrice(val name: String, val kind: Int, val avgPrice: Double, val liters: Double)

object PlaceStats {
    fun spend(records: List<CarRecord>): List<PlaceSpend> =
        records.filter { it.type != RecordType.FUEL && it.place.isNotBlank() && it.cost > 0 }
            .groupBy { it.placeId.ifBlank { it.place.trim() } } // два Саши — две строки
            .map { (_, l) -> PlaceSpend(l.first().place.trim(), l.sumOf { it.cost }, l.size) }
            .sortedByDescending { it.total }

    fun shops(parts: List<PartWithRecord>): List<PlaceSpend> =
        parts.filter { it.part.shop.isNotBlank() && (it.part.price ?: 0.0) > 0 }
            .groupBy { it.part.shop.trim() }
            .map { (n, l) -> PlaceSpend(n, l.sumOf { it.part.price ?: 0.0 }, l.size) }
            .sortedByDescending { it.total }

    fun fuel(records: List<CarRecord>): List<FuelPlacePrice> =
        records.filter { it.type == RecordType.FUEL && it.place.isNotBlank() && (it.liters ?: 0.0) > 0 && it.cost > 0 }
            .groupBy { it.place.trim() to it.fuelKind }
            .map { (k, l) ->
                val liters = l.sumOf { it.liters ?: 0.0 }
                FuelPlacePrice(k.first, k.second, l.sumOf { it.cost } / liters, liters)
            }
            .sortedBy { it.avgPrice }
}
