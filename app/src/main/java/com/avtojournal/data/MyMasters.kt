package com.avtojournal.data

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Кто делал и где (V33). История ведётся по мастеру (или большому СТО), адрес — отдельно:
 * в одном месте бывает несколько мастеров, мастер может переехать, а старые записи помнят прежнее место.
 */
object MyMasters {
    private val json = Json { ignoreUnknownKeys = true }

    /** Запись этого мастера / места: по id, а у ещё не связанных старых записей — по названию. */
    fun belongs(r: CarRecord, p: Place): Boolean =
        if (r.placeId.isNotBlank()) r.placeId == p.id else r.place.isNotBlank() && r.place.trim().equals(p.name.trim(), ignoreCase = true)

    fun records(p: Place, records: List<CarRecord>): List<CarRecord> =
        records.filter { belongs(it, p) }.sortedByDescending { it.date }

    // ---------- переезды ----------
    fun moves(p: Place): List<PlaceMove> =
        if (p.movesJson.isBlank()) emptyList()
        else runCatching { json.decodeFromString(ListSerializer(PlaceMove.serializer()), p.movesJson) }.getOrDefault(emptyList())

    private fun encode(list: List<PlaceMove>) = if (list.isEmpty()) "" else json.encodeToString(ListSerializer(PlaceMove.serializer()), list)

    /** Мастер переехал из точки «[fromName]» в [to]. Нажали по ошибке и вернули обратно в тот же день — следа не остаётся. */
    fun move(p: Place, fromName: String, to: MyPoint?, now: Long): Place {
        val old = moves(p)
        val back = to != null && old.lastOrNull()?.let { it.pointId == to.id && now - it.until < DAY_MS } == true
        val list = when {
            back -> old.dropLast(1)
            fromName.isBlank() -> old
            else -> old + PlaceMove(p.pointId, fromName, now)
        }
        return p.copy(pointId = to?.id.orEmpty(), address = "", mapId = "", lat = null, lon = null, movesJson = encode(list))
    }

    /** Где мастер был [date]: (id точки, название). Запись задним числом получает место на тот день, а не нынешнее. */
    fun whereAt(p: Place, points: List<MyPoint>, date: Long): Pair<String, String> {
        moves(p).filter { it.until >= date }.minByOrNull { it.until }?.let { return it.pointId to it.name }
        return points.firstOrNull { it.id == p.pointId }?.let { it.id to it.name } ?: ("" to p.address)
    }

    /** Нынешнее место словами: моя точка или адрес. */
    fun where(p: Place, points: List<MyPoint>): String = points.firstOrNull { it.id == p.pointId }?.name ?: p.address

    /** Объединение дублей: чего нет у оставшегося — берём у второго. */
    fun absorb(keep: Place, o: Place): Place {
        val noWhere = keep.pointId.isBlank() && keep.mapId.isBlank()
        return keep.copy(
            phone = keep.phone.ifBlank { o.phone },
            address = keep.address.ifBlank { o.address },
            notes = keep.notes.ifBlank { o.notes },
            pointId = if (noWhere) o.pointId else keep.pointId,
            mapId = if (noWhere) o.mapId else keep.mapId,
            lat = if (noWhere) o.lat else keep.lat,
            lon = if (noWhere) o.lon else keep.lon,
            movesJson = encode((moves(keep) + moves(o)).distinct().sortedBy { it.until }),
        )
    }

    // ---------- карточка точки ----------
    /** Кто сейчас работает в точке — недавние сверху. */
    fun at(point: MyPoint, places: List<Place>, records: List<CarRecord>): List<Place> =
        places.filter { it.pointId == point.id }.sortedByDescending { p -> records(p, records).firstOrNull()?.date ?: 0L }

    /** Кто работал здесь раньше: мастер и когда уехал. */
    fun formerAt(point: MyPoint, places: List<Place>): List<Pair<Place, Long>> =
        places.filter { it.pointId != point.id }.mapNotNull { p ->
            moves(p).filter { it.pointId == point.id }.maxOfOrNull { it.until }?.let { p to it }
        }.sortedByDescending { it.second }

    /** Моя точка рядом — «Я сейчас у него» не плодит вторую точку в тех же гаражах. */
    fun nearPoint(points: List<MyPoint>, lat: Double, lon: Double, radiusM: Double = 60.0): MyPoint? =
        points.map { it to MapLogic.distanceM(lat, lon, it.lat, it.lon) }.filter { it.second <= radiusM }.minByOrNull { it.second }?.first

    // ---------- чем занимается ----------
    private val works = listOf(
        "диагностика" to listOf("диагност", "скан"),
        "сварка" to listOf("сварк", "сварить", "сваривал", "заварить", "заварил", "варить порог"),
        "развал-схождение" to listOf("развал", "схожден"),
        "шиномонтаж" to listOf("шиномонтаж", "переобув", "балансир", "прокол", " шин", "резин"),
        "кузов и покраска" to listOf("кузов", "покраск", "полиров", "рихтов", "бампер", "крыло"),
        "замена масла" to listOf("масл", "фильтр"),
        "тормоза" to listOf("тормоз", "колодк", "суппорт"),
        "ходовая" to listOf("ходов", "стойк", "рычаг", "амортиз", "сайлент", "шаров", "ступи", "подшипник", " опор", "втулк", "рулев", "шрус", "пружин"),
        "сцепление и КПП" to listOf("сцеплен", "кпп", "коробк", "dsg"),
        "кондиционер" to listOf("кондиц", "фреон"),
        "электрика" to listOf("электр", "генератор", "стартер", "проводк", "аккумулятор", "фара", "лампоч"),
        "двигатель" to listOf("двигател", "грм", "турбин", "форсунк", "свеч", "термостат", "помп", "антифриз"),
    )

    fun work(r: CarRecord): String? {
        val t = " " + r.title.lowercase() // « шин» — с начала слова, иначе «мойка машины» станет шиномонтажом
        return works.firstOrNull { (_, keys) -> keys.any { t.contains(it) } }?.first ?: when (r.type) {
            RecordType.DIAG -> "диагностика"
            RecordType.TIRES -> "шиномонтаж"
            else -> null
        }
    }

    /** Чем занимается мастер — по вашим записям, спрашивать не нужно: «ходовая, тормоза». */
    fun does(own: List<CarRecord>): String =
        own.mapNotNull { work(it) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(2).joinToString(", ") { it.key }

    // ---------- поле «Кто делал» ----------
    /** Кого предложить: пустое поле — кто делал чаще; набрали «Са» — сначала те, чьё имя так начинается. */
    fun suggest(query: String, places: List<Place>, usage: Map<String, Int>, limit: Int = 4): List<Place> {
        val q = query.trim().lowercase()
        return places.filter { it.kind == PlaceKind.SERVICE && (q.isEmpty() || it.name.lowercase().contains(q)) }
            .sortedWith(compareByDescending<Place> { q.isNotEmpty() && it.name.lowercase().startsWith(q) }.thenByDescending { Places.uses(usage, it) }.thenBy { it.name.lowercase() })
            .take(limit)
    }

    /** Гарантия на работу: дата записи + месяцы. */
    fun warrantyUntil(from: Long, months: Int): Long =
        java.util.Calendar.getInstance().apply { timeInMillis = from; add(java.util.Calendar.MONTH, months) }.timeInMillis
}
