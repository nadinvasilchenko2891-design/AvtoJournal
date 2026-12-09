package com.avtojournal.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

// ======================= Запрос запчасти по магазинам =======================

@Serializable data class PartsFeature(val enabled: Boolean = false, val pilot: Boolean = false, val city: String = "", val shops: Int = 0)
@Serializable data class Features(val parts: PartsFeature = PartsFeature())

@Serializable data class CarInfo(
    val brand: String? = null, val model: String? = null, val year: String? = null,
    val engine: String? = null, val fuel: String? = null, val gearbox: String? = null,
)

@Serializable data class PartRequestBody(
    val what: String,
    val urgency: String = "week",
    val quality: String = "any",
    val car: CarInfo? = null,
    val vin: String? = null,
    val photo_b64: String? = null,
    val vehicle: String? = null,
)

@Serializable data class PartRequestCreated(val id: Long, val shops: Int = 0)

@Serializable data class ShopInfo(
    val name: String = "", val address: String = "", val phone: String = "",
    val lat: Double? = null, val lon: Double? = null,
    val rated: Int = 0, val price_ok: Int = 0, val reply_min: Int? = null,
)

@Serializable data class PartAnswer(
    val id: Long, val status: String, val price: Double? = null, val note: String = "",
    val variant: Int = 1, val shop_id: Long = 0,
    val auto: Boolean = false, val chosen: Boolean = false, val price_ok: Boolean? = null,
    val shop: ShopInfo = ShopInfo(),
)

@Serializable data class PartRequestView(
    val id: Long, val what: String, val urgency: String = "week", val quality: String = "any", val state: String = "open",
    val created_at: Long = 0, val shops_total: Int = 0, val answered: Int = 0, val answers: List<PartAnswer> = emptyList(),
)

@Serializable data class MyPartRequest(val id: Long, val what: String, val state: String = "open", val created_at: Long = 0, val offers: Int = 0, val vehicle: String = "")
@Serializable private data class MyPartRequests(val items: List<MyPartRequest> = emptyList())
@Serializable data class ChooseBody(val name: String? = null, val phone: String? = null)
@Serializable data class ChooseResult(val ok: Boolean = true, val shop: ShopInfo = ShopInfo())
@Serializable private data class RateBody(val price_ok: Boolean)

object PartsLogic {
    /** Что магазины увидят о машине: марка, модель, год, двигатель, топливо. Телефон и имя — нет. */
    fun carInfo(v: Vehicle): CarInfo {
        val pass = Passport.decode(v.passportJson)
        fun field(vararg names: String) = pass.firstOrNull { f -> names.any { f.label.equals(it, ignoreCase = true) } }?.value?.takeIf { it.isNotBlank() }
        return CarInfo(
            brand = v.brand.ifBlank { null }, model = v.model.ifBlank { null }, year = v.year?.toString(),
            engine = field("Двигатель"), fuel = v.fuelType.ifBlank { null }?.lowercase(),
            gearbox = field("Коробка", "КПП", "Коробка передач"),
        )
    }

    fun carLine(c: CarInfo): String =
        listOfNotNull(listOfNotNull(c.brand, c.model).joinToString(" ").ifBlank { null }, c.year, c.engine, c.fuel, c.gearbox).joinToString(" · ")

    enum class Grade(val title: String) { ECO("эконом"), MID("средний"), PREMIUM("дороже"), ORIG("оригинал") }

    // марки машин в названии («колодки VW / Skoda») не значат оригинал — смотрим только явные слова и номер VAG
    private val origWords = listOf("ориг", " vag ", "oem", " oe ", "genuine")

    fun isOriginal(note: String): Boolean {
        val t = " " + note.lowercase() + " "
        return origWords.any { t.contains(it) } || Regex("\\b[0-9]{1,2}[a-z][0-9a-z]?\\s?[0-9]{3}\\s?[0-9]{3}").containsMatchIn(t)
    }

    /** Пометка варианта внутри магазина: оригинал — по бренду; остальные — по цене (дешевле / средний / дороже). */
    fun grades(variants: List<PartAnswer>): Map<Long, Grade> {
        val offers = variants.filter { it.status != "none" }.sortedBy { it.price ?: Double.MAX_VALUE }
        if (offers.size < 2) return offers.filter { isOriginal(it.note) }.associate { it.id to Grade.ORIG }
        val rest = offers.filterNot { isOriginal(it.note) }
        return offers.associate { a ->
            a.id to when {
                isOriginal(a.note) -> Grade.ORIG
                rest.size >= 2 && a == rest.first() -> Grade.ECO
                rest.size >= 3 && a == rest.last() -> Grade.PREMIUM
                else -> Grade.MID
            }
        }
    }

    /** Предложения по магазинам: магазин с самой низкой ценой — первым, внутри — от дешёвого к дорогому. */
    fun byShop(answers: List<PartAnswer>): List<List<PartAnswer>> =
        answers.filter { it.status != "none" }.groupBy { it.shop_id to it.shop.name }.values
            .map { g -> g.sortedBy { it.price ?: Double.MAX_VALUE } }
            .sortedBy { g -> g.first().price ?: Double.MAX_VALUE }

    fun statusText(a: PartAnswer): String = when (a.status) {
        "have" -> "в наличии"
        "order" -> "под заказ"
        else -> "нет в наличии"
    }

    /** «цена совпала у 9 из 9 покупателей · отвечает за ~10 мин» */
    fun ratingText(s: ShopInfo): String = listOfNotNull(
        if (s.rated > 0) "цена совпала у ${s.price_ok} из ${s.rated}" else null,
        s.reply_min?.let { "отвечает за ~${it.coerceAtLeast(1)} мин" },
    ).joinToString(" · ")

    /** Расстояние до магазина, км (если магазин указал место, а мы знаем, где водитель). */
    fun distanceKm(lat: Double?, lon: Double?, s: ShopInfo): Double? {
        if (lat == null || lon == null || s.lat == null || s.lon == null) return null
        val r = 6371.0
        val dLat = Math.toRadians(s.lat - lat)
        val dLon = Math.toRadians(s.lon - lon)
        val a = Math.sin(dLat / 2).let { it * it } + Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(s.lat)) * Math.sin(dLon / 2).let { it * it }
        return 2 * r * Math.asin(Math.sqrt(a))
    }

    /** Бренд и артикул из ответа магазина «Bosch 0986494» → ("Bosch", "0986494"). */
    fun splitNote(note: String): Pair<String, String> {
        val words = note.trim().split(Regex("\\s+")).map { w -> w.trim { !it.isLetterOrDigit() } }.filter { it.isNotBlank() }
        if (words.isEmpty()) return "" to ""
        val art = words.filter { w -> w.any(Char::isDigit) && w.count { it.isLetterOrDigit() } >= 4 }.joinToString(" ")
        val brand = words.firstOrNull { w -> w.none(Char::isDigit) && w.first().isLetter() }.orEmpty()
        return brand to art
    }

    /** Запись в журнал после покупки: деталь, бренд, артикул, цена и магазин подставляются сами. */
    fun toRecord(vehicleId: String, what: String, a: PartAnswer, odometer: Int?, nowMs: Long = now()): Pair<CarRecord, Part> {
        val rec = CarRecord(
            vehicleId = vehicleId, type = RecordType.PARTS, title = what, date = nowMs,
            odometer = odometer, cost = a.price ?: 0.0, place = a.shop.name,
        )
        val (brand, art) = splitNote(a.note)
        val part = Part(recordId = rec.id, name = what, brand = brand, partNumber = art, shop = a.shop.name, price = a.price, quantity = 1.0)
        return rec to part
    }
}

class PartsException(message: String) : Exception(message)

/** Клиент сервера: запросы в магазины. Ключ телефона тот же, что для правок карты. */
class PartsApi(private val base: String = "https://api.avtojournal.shop") {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    private fun call(method: String, path: String, deviceId: String?, secret: String?, body: String?): String {
        val c = URL("$base$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 8000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "AvtoJournal-Android")
        if (deviceId != null && secret != null) {
            c.setRequestProperty("X-Device-Id", deviceId)
            c.setRequestProperty("X-Device-Secret", secret)
        }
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
                throw PartsException(detail ?: "Сервер не ответил ($code)")
            }
            return c.inputStream.bufferedReader().use { it.readText() }
        } catch (e: PartsException) {
            throw e
        } catch (e: Exception) {
            throw PartsException("Нет связи с сервером. Проверьте интернет")
        } finally {
            c.disconnect()
        }
    }

    fun features(): Features = json.decodeFromString(Features.serializer(), call("GET", "/v1/features", null, null, null))

    fun create(b: PartRequestBody, deviceId: String, secret: String): PartRequestCreated =
        json.decodeFromString(PartRequestCreated.serializer(), call("POST", "/v1/parts/requests", deviceId, secret, json.encodeToString(PartRequestBody.serializer(), b)))

    fun mine(vehicleId: String, deviceId: String, secret: String): List<MyPartRequest> =
        json.decodeFromString(
            MyPartRequests.serializer(),
            call("GET", "/v1/parts/requests?vehicle=" + java.net.URLEncoder.encode(vehicleId, "UTF-8"), deviceId, secret, null),
        ).items

    fun view(id: Long, deviceId: String, secret: String): PartRequestView =
        json.decodeFromString(PartRequestView.serializer(), call("GET", "/v1/parts/requests/$id", deviceId, secret, null))

    fun choose(answerId: Long, name: String, phone: String, deviceId: String, secret: String): ChooseResult =
        json.decodeFromString(
            ChooseResult.serializer(),
            call("POST", "/v1/parts/answers/$answerId/choose", deviceId, secret, json.encodeToString(ChooseBody.serializer(), ChooseBody(name.ifBlank { null }, phone.ifBlank { null }))),
        )

    fun rate(answerId: Long, ok: Boolean, deviceId: String, secret: String) {
        call("POST", "/v1/parts/answers/$answerId/rate", deviceId, secret, json.encodeToString(RateBody.serializer(), RateBody(ok)))
    }

    fun close(id: Long, deviceId: String, secret: String) {
        call("POST", "/v1/parts/requests/$id/close", deviceId, secret, "{}")
    }
}
