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

    /** Моя последняя цена топлива на этой АЗС: (цена за литр, дата). */
    fun myFuelPrice(local: Place?, records: List<CarRecord>): Pair<Double, Long>? {
        if (local == null) return null
        val r = records.filter {
            it.type == RecordType.FUEL && it.place.equals(local.name, ignoreCase = true) && (it.liters ?: 0.0) > 0 && it.cost > 0
        }.maxByOrNull { it.date } ?: return null
        return (r.cost / r.liters!!) to r.date
    }

    /** Сколько раз я был в этом месте и сколько потратил. */
    fun myVisits(local: Place?, records: List<CarRecord>): Pair<Int, Double> {
        if (local == null) return 0 to 0.0
        val rs = records.filter { it.place.equals(local.name, ignoreCase = true) }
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
