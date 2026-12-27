package com.avtojournal.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// ======================= Общая карта: места для машины =======================

/** Место с сервера api.avtojournal.shop (данные OpenStreetMap, позже — правки водителей). */
@Serializable
data class MapPlace(
    val id: String,
    val kind: String,
    val name: String = "",
    val brand: String = "",
    val phone: String = "",
    val website: String = "",
    @SerialName("opening_hours") val openingHours: String = "",
    val address: String = "",
    val services: List<String> = emptyList(),
    val fuels: List<String> = emptyList(),
    val lat: Double,
    val lon: Double,
    @SerialName("distance_m") val distanceM: Int? = null,
    /** Когда водитель уточнил место (правка принята), мс; null — данные только из OSM. */
    @SerialName("fixed_at") val fixedAt: Long? = null,
)

/** Правка места от водителя («Исправить»). Хранится на телефоне, пока проверяется. */
@Serializable
data class PlaceEdit(
    val id: Long = 0,
    @SerialName("place_id") val placeId: String,
    val name: String? = null,
    val phone: String? = null,
    @SerialName("opening_hours") val openingHours: String? = null,
    val services: List<String>? = null,
    val fuels: List<String>? = null,
    val report: String? = null,
    val at: Long = 0,
    /** Новое место (а не правка): что это и где. */
    val kind: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    @SerialName("new") val newPlace: Boolean = false,
) {
    val isEmpty get() = name.isNullOrBlank() && phone.isNullOrBlank() && openingHours.isNullOrBlank() &&
        services == null && fuels == null && report == null
}

@Serializable
data class EditState(val id: Long, @SerialName("place_id") val placeId: String = "", val state: String)

@Serializable
private data class EditStates(val items: List<EditState> = emptyList())

@Serializable
private data class EditCreated(val id: Long, @SerialName("place_id") val placeId: String = "", val state: String = "pending")

@Serializable
private data class NewPlaceBody(
    val kind: String, val lat: Double, val lon: Double,
    @SerialName("my_lat") val myLat: Double, @SerialName("my_lon") val myLon: Double,
    val name: String? = null, val phone: String? = null,
    @SerialName("opening_hours") val openingHours: String? = null,
    val services: List<String>? = null, val fuels: List<String>? = null,
)

@Serializable
data class MapPlacesResponse(val items: List<MapPlace> = emptyList())

/** Вид места на карте: подпись, короткая метка на значке, цвет. */
data class MapKind(val id: String, val title: String, val short: String, val color: Long)

object MapKinds {
    val all = listOf(
        MapKind("fuel", "АЗС", "АЗС", 0xFFF97316),
        MapKind("car_repair", "СТО", "СТО", 0xFF2563EB),
        MapKind("tyres", "Шиномонтаж", "Ш", 0xFF64748B),
        MapKind("car_wash", "Мойки", "М", 0xFF0EA5E9),
        MapKind("car_parts", "Запчасти", "З", 0xFF7C3AED),
        MapKind("charging", "Зарядки", "⚡", 0xFF16A34A),
        MapKind("inspection", "Техосмотр", "ТО", 0xFF0F766E),
        MapKind("car_dealer", "Автосалоны", "А", 0xFF475467),
        MapKind("border", "Граница", "ПП", 0xFFDC2626),
    )
    private val byId = all.associateBy { it.id }
    fun of(id: String) = byId[id] ?: MapKind(id, "Место", "•", 0xFF475467)

    /** Одиночное название вида: «АЗС», «СТО», «Мойка» — для безымянных точек. */
    fun single(id: String) = when (id) {
        "fuel" -> "АЗС"
        "car_repair" -> "СТО"
        "tyres" -> "Шиномонтаж"
        "car_wash" -> "Мойка"
        "car_parts" -> "Магазин запчастей"
        "charging" -> "Зарядка"
        "inspection" -> "Техосмотр"
        "car_dealer" -> "Автосалон"
        "border" -> "Пункт пропуска"
        else -> "Место"
    }

    /** Мой справочник «Места» ← вид точки на карте. */
    fun toLocalKind(id: String) = when (id) {
        "fuel", "charging" -> PlaceKind.FUEL
        "car_parts", "car_dealer" -> PlaceKind.SHOP
        else -> PlaceKind.SERVICE
    }
}

/** Регион по умолчанию, пока нет геолокации, — Измаил. */
const val DEFAULT_MAP_LAT = 45.3516
const val DEFAULT_MAP_LON = 28.8370

object MapLogic {
    /** Название для показа: своё имя → бренд → «АЗС», «СТО»… */
    fun title(p: MapPlace) = p.name.ifBlank { p.brand }.ifBlank { MapKinds.single(p.kind) }
    fun unnamed(p: MapPlace) = p.name.isBlank() && p.brand.isBlank()

    fun hours(p: MapPlace): String = when (val h = p.openingHours.trim()) {
        "" -> ""
        "24/7" -> "круглосуточно"
        else -> h
    }

    /** Расстояние по прямой, метры. */
    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }

    fun distanceText(m: Double): String = when {
        m < 1000 -> "${(m / 10).toInt() * 10} м"
        m < 10_000 -> String.format("%.1f км", m / 1000).replace('.', ',')
        else -> "${(m / 1000).toInt()} км"
    }

    /**
     * Бледный значок: АЗС, где по данным карты точно нет топлива вашей машины.
     * Если виды топлива неизвестны — не бледним (лучше показать, чем спрятать).
     */
    fun dim(p: MapPlace, v: Vehicle?): Boolean {
        if (p.kind != "fuel" || p.fuels.isEmpty()) return false
        val my = myFuel(v) ?: return false
        return my !in p.fuels
    }

    /** Подпись под значком: моя цена (если заправлялся) или название; безымянные — без подписи. */
    fun mapLabel(p: MapPlace, price: Double?): String = when {
        price != null -> priceLabel(price)
        unnamed(p) -> ""
        else -> title(p)
    }

    // ---------- правки водителей ----------

    /** Что можно отметить у места: работы СТО (как на сервере) и топливо АЗС. */
    val editServices = listOf(
        "ходовая", "двигатель", "дизель", "автоэлектрик", "диагностика", "коробки передач", "тормоза",
        "развал-схождение", "кузовной ремонт", "покраска", "кондиционеры", "замена масла", "аккумуляторы", "стёкла", "шины",
    )
    val editFuels = listOf("ДТ", "А-92", "А-95", "А-98", "Газ", "Метан", "AdBlue")
    val reports = listOf("closed" to "Закрыто навсегда", "moved" to "Не на том месте", "wrong_kind" to "Это другое место")

    /**
     * Правка из формы: только то, что водитель реально поменял. Пустые поля и без изменений — не отправляем.
     */
    fun buildEdit(p: MapPlace, name: String, phone: String, hours: String, services: Set<String>, fuels: Set<String>, report: String?, now: Long): PlaceEdit {
        fun changed(new: String, old: String) = new.trim().takeIf { it.isNotEmpty() && it != old.trim() }
        val showServices = p.kind != "fuel" && p.kind != "charging" && p.kind != "border"
        return PlaceEdit(
            placeId = p.id,
            name = changed(name, p.name.ifBlank { p.brand }),
            phone = changed(phone, p.phone),
            openingHours = changed(hours, p.openingHours),
            services = services.toList().sorted().takeIf { showServices && it.isNotEmpty() && it.toSet() != p.services.toSet() },
            fuels = fuels.toList().sorted().takeIf { p.kind == "fuel" && it.isNotEmpty() && it.toSet() != p.fuels.toSet() },
            report = report,
            at = now,
        )
    }

    /** Мои правки на проверке — сразу видны мне самому (остальные увидят после проверки). */
    fun applyPending(items: List<MapPlace>, pending: List<PlaceEdit>): List<MapPlace> {
        if (pending.isEmpty()) return items
        val byPlace = pending.filter { !it.newPlace }.sortedBy { it.at }.groupBy { it.placeId }
        // мои новые места на проверке — показываем мне самому
        val known = items.mapTo(HashSet()) { it.id }
        val added = pending.filter { it.newPlace && it.lat != null && it.lon != null && it.kind != null && it.placeId !in known }.map {
            MapPlace(
                id = it.placeId, kind = it.kind!!, name = it.name.orEmpty(), phone = it.phone.orEmpty(),
                openingHours = it.openingHours.orEmpty(), services = it.services.orEmpty(), fuels = it.fuels.orEmpty(),
                lat = it.lat!!, lon = it.lon!!,
            )
        }
        return added + items.map { p ->
            byPlace[p.id]?.fold(p) { acc, e ->
                acc.copy(
                    name = e.name ?: acc.name,
                    phone = e.phone ?: acc.phone,
                    openingHours = e.openingHours ?: acc.openingHours,
                    services = e.services ?: acc.services,
                    fuels = e.fuels ?: acc.fuels,
                )
            } ?: p
        }
    }

    /** «уточнил водитель · 3 дня назад» */
    fun fixedText(fixedAt: Long?, now: Long, added: Boolean = false): String? {
        fixedAt ?: return null
        val days = ((now - fixedAt) / 86_400_000L).coerceAtLeast(0)
        val ago = when {
            days == 0L -> "сегодня"
            days == 1L -> "вчера"
            days < 30 -> "$days ${plural(days, "день", "дня", "дней")} назад"
            else -> "${days / 30} мес. назад"
        }
        return (if (added) "Добавил водитель · " else "Уточнил водитель · ") + ago
    }

    private fun plural(n: Long, one: String, few: String, many: String): String {
        val a = n % 100
        val b = n % 10
        return when {
            a in 11..14 -> many
            b == 1L -> one
            b in 2..4 -> few
            else -> many
        }
    }

    /** Место от водителя (не из OpenStreetMap). */
    fun byDriver(p: MapPlace) = p.id.startsWith("drv:")

    /** Такое же место рядом (до [radiusM] м) — чтобы не плодить дубли. */
    fun duplicateNear(items: List<MapPlace>, kind: String, lat: Double, lon: Double, radiusM: Double = 50.0): Pair<MapPlace, Int>? =
        items.filter { it.kind == kind }
            .map { it to distanceM(lat, lon, it.lat, it.lon) }
            .filter { it.second <= radiusM }
            .minByOrNull { it.second }
            ?.let { it.first to it.second.toInt() }

    /** Адрес без букв («22» — только номер дома) ничего не говорит. */
    fun addressText(p: MapPlace) = p.address.takeIf { a -> a.count { it.isLetter() } >= 3 }.orEmpty()

    fun isDiesel(v: Vehicle?) = v?.fuelType?.lowercase()?.contains("дизел") == true
    fun isGas(v: Vehicle?) = v?.isBiFuel == true || v?.fuelType?.lowercase()?.let { it.contains("газ") } == true

    /** Топливо машины на языке карты: ДТ / Газ / А-95. */
    fun myFuel(v: Vehicle?): String? = when {
        isDiesel(v) -> "ДТ"
        v?.fuelType?.lowercase()?.contains("бензин") == true -> "А-95"
        else -> null
    }

    /**
     * Порядок в списке: сначала то, что подходит машине (для дизеля — АЗС с ДТ, СТО «по дизелям»),
     * затем ближе — выше.
     */
    fun sortForVehicle(items: List<MapPlace>, v: Vehicle?, lat: Double, lon: Double): List<MapPlace> {
        val fuel = myFuel(v)
        val diesel = isDiesel(v)
        fun fits(p: MapPlace) = when (p.kind) {
            "fuel" -> fuel != null && fuel in p.fuels
            "car_repair" -> diesel && "дизель" in p.services
            else -> false
        }
        return items.sortedWith(
            compareByDescending<MapPlace> { fits(it) }.thenBy { distanceM(lat, lon, it.lat, it.lon) }
        )
    }

    /** Фильтры под списком: топливо (для АЗС) или специализация (для СТО). */
    fun matches(p: MapPlace, fuelFilter: String?, serviceFilter: String?): Boolean {
        if (fuelFilter != null) {
            val ok = if (fuelFilter == "24/7") p.openingHours.trim() == "24/7" || "круглосуточно" in p.services
            else fuelFilter in p.fuels
            if (!ok) return false
        }
        if (serviceFilter != null && serviceFilter !in p.services) return false
        return true
    }

    /** Моё место, связанное с точкой карты (по id), или то же название поблизости. */
    fun linkedPlace(p: MapPlace, mine: List<Place>): Place? =
        mine.firstOrNull { it.mapId == p.id }

    /** Куда смотрит карта, когда её открыли. */
    enum class Start { ME, MY_POINTS, STAY }

    /**
     * Карта нужна прежде всего ради «Моих точек». Рядом с человеком есть его точка — показываем, где он; все точки далеко
     * (уехал в другой город) — показываем точки, иначе на экране пусто (робот, 27.12: #304, #310, #321).
     */
    fun start(me: Pair<Double, Double>?, spots: List<Pair<Double, Double>>, mine: Boolean, nearKm: Double = 5.0): Start = when {
        mine && spots.isNotEmpty() && (me == null || spots.none { distanceM(me.first, me.second, it.first, it.second) <= nearKm * 1000 }) -> Start.MY_POINTS
        me != null -> Start.ME
        else -> Start.STAY
    }

    /** Мои места с общей карты (фильтр «Мои»): видны и без интернета, и вне загруженной области. */
    fun myLinked(mine: List<Place>, loaded: List<MapPlace>): List<MapPlace> {
        val byId = loaded.associateBy { it.id }
        return mine.filter { it.mapId.isNotBlank() && it.lat != null && it.lon != null }.distinctBy { it.mapId }.map { p ->
            byId[p.mapId] ?: MapPlace(
                id = p.mapId, kind = when (p.kind) { PlaceKind.FUEL -> "fuel"; PlaceKind.SHOP -> "car_parts"; else -> "car_repair" },
                name = p.name, phone = p.phone, address = p.address, lat = p.lat!!, lon = p.lon!!,
            )
        }
    }

    /** Моя последняя цена топлива на этой АЗС: (цена за литр, дата). */
    fun myFuelPrice(local: Place?, records: List<CarRecord>): Pair<Double, Long>? {
        if (local == null) return null
        val r = records.filter {
            it.type == RecordType.FUEL && MyMasters.belongs(it, local) && (it.liters ?: 0.0) > 0 && it.cost > 0
        }.maxByOrNull { it.date } ?: return null
        return (r.cost / r.liters!!) to r.date
    }

    /** Сколько раз я был в этом месте и сколько потратил. */
    fun myVisits(local: Place?, records: List<CarRecord>): Pair<Int, Double> {
        if (local == null) return 0 to 0.0
        val rs = records.filter { MyMasters.belongs(it, local) }
        return rs.size to rs.sumOf { it.cost }
    }

    /** Подпись на значке своей АЗС: «55,60». */
    fun priceLabel(price: Double) = String.format("%.2f", price).replace('.', ',')
}

/** Клиент сервера карты. Без интернета — ошибка с понятным текстом. */
class MapApi(private val base: String = "https://api.avtojournal.shop") {
    private val json = Json { ignoreUnknownKeys = true }

    private fun get(path: String, params: Map<String, Any?>): List<MapPlace> {
        val q = params.filterValues { it != null }.entries.joinToString("&") { (k, v) ->
            "$k=" + URLEncoder.encode(v.toString(), "UTF-8")
        }
        val c = URL("$base$path?$q").openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "AvtoJournal-Android")
        try {
            val code = c.responseCode
            if (code == 400) throw MapException("Приблизьте карту")
            if (code !in 200..299) throw MapException("Сервер карты не отвечает ($code)")
            val text = c.inputStream.bufferedReader().use { it.readText() }
            return json.decodeFromString(MapPlacesResponse.serializer(), text).items
        } catch (e: MapException) {
            throw e
        } catch (e: Exception) {
            throw MapException("Нет связи с сервером карты")
        } finally {
            c.disconnect()
        }
    }

    private fun call(method: String, path: String, deviceId: String, secret: String, body: String?): String {
        val c = URL("$base$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 8000
        c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "AvtoJournal-Android")
        c.setRequestProperty("X-Device-Id", deviceId)
        c.setRequestProperty("X-Device-Secret", secret)
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code !in 200..299) {
                val err = runCatching { c.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                val detail = Regex("\"detail\"\\s*:\\s*\"([^\"]*)\"").find(err)?.groupValues?.get(1)
                throw MapException(detail ?: "Сервер не принял правку ($code)")
            }
            return c.inputStream.bufferedReader().use { it.readText() }
        } catch (e: MapException) {
            throw e
        } catch (e: Exception) {
            throw MapException("Нет связи с сервером. Проверьте интернет")
        } finally {
            c.disconnect()
        }
    }

    /** Отправить правку на проверку. Возвращает её номер. */
    fun submitEdit(e: PlaceEdit, deviceId: String, secret: String): Long {
        val out = Json { explicitNulls = false; encodeDefaults = false }
        val body = out.encodeToString(PlaceEdit.serializer(), e.copy(id = 0, at = 0))
        return json.decodeFromString(EditCreated.serializer(), call("POST", "/v1/edits", deviceId, secret, body)).id
    }

    /** Новое место на проверку. Возвращает (номер правки, id места). */
    fun submitNew(e: PlaceEdit, myLat: Double, myLon: Double, deviceId: String, secret: String): Pair<Long, String> {
        val out = Json { explicitNulls = false; encodeDefaults = false }
        val body = out.encodeToString(
            NewPlaceBody.serializer(),
            NewPlaceBody(e.kind!!, e.lat!!, e.lon!!, myLat, myLon, e.name, e.phone, e.openingHours, e.services, e.fuels),
        )
        val r = json.decodeFromString(EditCreated.serializer(), call("POST", "/v1/places/new", deviceId, secret, body))
        return r.id to r.placeId
    }

    /** Состояние моих правок на сервере. */
    fun myEdits(deviceId: String, secret: String): List<EditState> =
        json.decodeFromString(EditStates.serializer(), call("GET", "/v1/edits/mine", deviceId, secret, null)).items

    fun bbox(s: Double, w: Double, n: Double, e: Double, kinds: List<String>?): List<MapPlace> =
        get("/v1/places/bbox", mapOf("s" to s, "w" to w, "n" to n, "e" to e, "kinds" to kinds?.joinToString(","), "limit" to 1000))

    fun nearby(lat: Double, lon: Double, radiusKm: Double, kinds: List<String>?): List<MapPlace> =
        get("/v1/places/nearby", mapOf("lat" to lat, "lon" to lon, "radius_km" to radiusKm, "kinds" to kinds?.joinToString(","), "limit" to 300))

    companion object {
        /** Сервер принимает область не больше ~4 «квадратных градусов». */
        fun bboxTooBig(s: Double, w: Double, n: Double, e: Double) = (n - s) * (e - w) > 3.5
    }
}

class MapException(message: String) : Exception(message)
