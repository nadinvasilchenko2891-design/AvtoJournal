package com.avtojournal.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

// ======================= Запись к мастеру =======================

@Serializable data class MastersFeature(val enabled: Boolean = false, val pilot: Boolean = false, val city: String = "", val masters: Int = 0)
@Serializable data class AllFeatures(val parts: PartsFeature = PartsFeature(), val masters: MastersFeature = MastersFeature())

@Serializable data class DayPart(val key: String, val title: String, val free: Int = 0)
@Serializable data class MasterDay(val date: String, val title: String, val hours: String? = null, val state: String = "off", val parts: List<DayPart> = emptyList())

@Serializable data class Master(
    val id: Long, val name: String, val specs: List<String> = emptyList(), val address: String = "", val phone: String = "",
    val lat: Double? = null, val lon: Double? = null, val mode: String = "days", val week: String = "",
    val next_free: String = "", val days: List<MasterDay> = emptyList(),
)
@Serializable private data class Masters(val items: List<Master> = emptyList())

@Serializable data class BookingMaster(val id: Long, val name: String, val address: String = "", val phone: String = "", val lat: Double? = null, val lon: Double? = null)
@Serializable data class Booking(
    val id: Long, val master: BookingMaster, val items: List<String> = emptyList(), val car: String = "",
    val state: String = "new", val state_text: String = "", val want_date: String? = null, val want_part: String? = null,
    val date: String? = null, val part: String? = null, val `when`: String? = null, val driver_reply: String = "", val created_at: Long = 0,
)
@Serializable private data class Bookings(val items: List<Booking> = emptyList())

@Serializable data class BookingBody(
    val master_id: Long, val items: List<String>, val date: String? = null, val part: String? = null,
    val name: String? = null, val phone: String? = null, val vehicle: String? = null, val car: Map<String, String>? = null,
)

@Serializable data class NotifyPrefs(val linked: Boolean = false, val parts: Boolean = true, val masters: Boolean = true, val reminders: Boolean = true, val phone: String = "")
@Serializable private data class NotifyBody(val parts: Boolean? = null, val masters: Boolean? = null, val reminders: Boolean? = null)
@Serializable private data class ReminderBody(val text: String)

object MastersLogic {
    /** Что подставить в заявку: открытые жалобы и просроченное / скоро по регламенту. */
    fun suggestions(complaints: List<String>, overdue: List<String>, soon: List<String>): List<Pair<String, String>> =
        complaints.map { it to "открытая жалоба" } + overdue.map { it to "по регламенту — просрочено" } + soon.map { it to "по регламенту — скоро" }

    fun stateColor(state: String): Health = when (state) {
        "confirmed" -> Health.OK
        "proposed", "callback", "new" -> Health.SOON
        "declined", "cancelled" -> Health.OVERDUE
        else -> Health.EMPTY
    }

    fun carMap(c: CarInfo, odometer: Int?): Map<String, String> = buildMap {
        c.brand?.let { put("brand", it) }; c.model?.let { put("model", it) }; c.year?.let { put("year", it) }
        c.engine?.let { put("engine", it) }; c.fuel?.let { put("fuel", it) }; c.gearbox?.let { put("gearbox", it) }
        odometer?.takeIf { it > 0 }?.let { put("odometer", "$it км") }
    }

    /** Ближайшие дни для выбора: только рабочие и «по заявке», не больше n. */
    fun pickDays(days: List<MasterDay>, n: Int = 7): List<MasterDay> = days.filter { it.state != "off" }.take(n)

    fun isActive(b: Booking) = b.state in setOf("new", "callback", "proposed", "confirmed")
}

class MastersApi(private val base: String = "https://api.avtojournal.shop") {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    private fun call(method: String, path: String, id: String?, secret: String?, body: String?): String {
        val c = URL("$base$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 8000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "AvtoJournal-Android")
        if (id != null && secret != null) { c.setRequestProperty("X-Device-Id", id); c.setRequestProperty("X-Device-Secret", secret) }
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code !in 200..299) {
                val err = runCatching { c.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                throw PartsException(Regex("\"detail\"\\s*:\\s*\"([^\"]*)\"").find(err)?.groupValues?.get(1) ?: "Сервер не ответил ($code)")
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

    fun features(): AllFeatures = json.decodeFromString(AllFeatures.serializer(), call("GET", "/v1/features", null, null, null))
    fun masters(id: String, s: String): List<Master> = json.decodeFromString(Masters.serializer(), call("GET", "/v1/masters", id, s, null)).items
    fun master(mid: Long, id: String, s: String): Master = json.decodeFromString(Master.serializer(), call("GET", "/v1/masters/$mid", id, s, null))
    fun book(b: BookingBody, id: String, s: String): Booking =
        json.decodeFromString(Booking.serializer(), call("POST", "/v1/bookings", id, s, json.encodeToString(BookingBody.serializer(), b)))
    fun mine(vehicle: String, id: String, s: String): List<Booking> =
        json.decodeFromString(Bookings.serializer(), call("GET", "/v1/bookings?vehicle=" + java.net.URLEncoder.encode(vehicle, "UTF-8"), id, s, null)).items
    fun booking(bid: Long, id: String, s: String): Booking = json.decodeFromString(Booking.serializer(), call("GET", "/v1/bookings/$bid", id, s, null))
    fun accept(bid: Long, id: String, s: String): Booking = json.decodeFromString(Booking.serializer(), call("POST", "/v1/bookings/$bid/accept", id, s, "{}"))
    fun cancel(bid: Long, id: String, s: String): Booking = json.decodeFromString(Booking.serializer(), call("POST", "/v1/bookings/$bid/cancel", id, s, "{}"))
    fun prefs(id: String, s: String): NotifyPrefs = json.decodeFromString(NotifyPrefs.serializer(), call("GET", "/v1/me/notify", id, s, null))
    fun setPrefs(parts: Boolean? = null, masters: Boolean? = null, reminders: Boolean? = null, id: String, s: String): NotifyPrefs =
        json.decodeFromString(NotifyPrefs.serializer(), call("POST", "/v1/me/notify", id, s, json.encodeToString(NotifyBody.serializer(), NotifyBody(parts, masters, reminders))))
    fun askPhone(id: String, s: String) { call("POST", "/v1/me/phone", id, s, "{}") }
    fun forwardReminder(text: String, id: String, s: String) {
        call("POST", "/v1/notify/reminder", id, s, json.encodeToString(ReminderBody.serializer(), ReminderBody(text)))
    }
}
