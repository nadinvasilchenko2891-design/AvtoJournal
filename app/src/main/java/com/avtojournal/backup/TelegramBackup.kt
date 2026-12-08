package com.avtojournal.backup

import android.content.Context
import com.avtojournal.data.AppSettings
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.now
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Копия данных в Telegram через бота @AvtoJournal_bot.
 * Сервер принимает файл и сразу пересылает его в чат владельца — у себя не хранит.
 */
class TelegramBackup(
    private val context: Context,
    private val backup: BackupManager,
    private val settings: AppSettings,
    private val base: String = "https://api.avtojournal.shop",
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun open(path: String, method: String): HttpURLConnection =
        (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 120_000
            setRequestProperty("User-Agent", "AvtoJournal-Android")
            setRequestProperty("X-Device-Id", settings.tgDeviceId)
            setRequestProperty("X-Device-Secret", settings.tgSecret)
        }

    private fun HttpURLConnection.result(): String {
        val code = responseCode
        val body = (if (code in 200..299) inputStream else errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val detail = runCatching { json.parseToJsonElement(body).jsonObject["detail"]?.jsonPrimitive?.content }.getOrNull()
            throw BackupException(detail ?: "Сервер ответил ошибкой ($code)")
        }
        return body
    }

    private suspend fun <T> net(block: () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("Нет связи с сервером. Проверьте интернет.", e)
        }
    }

    /** Ссылка t.me/AvtoJournal_bot?start=… — открыть и нажать «Старт». */
    suspend fun linkUrl(): String = net {
        val c = open("/v1/tg/link", "POST")
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use {
            it.write("""{"device_id":"${settings.tgDeviceId}","secret":"${settings.tgSecret}"}""".toByteArray())
        }
        val body = c.result()
        json.parseToJsonElement(body).jsonObject["url"]!!.jsonPrimitive.content
    }

    /** Спросить сервер, подключён ли Telegram; запоминает имя (@ivan) или сбрасывает. */
    suspend fun refreshStatus(): String? = net {
        val o = json.parseToJsonElement(open("/v1/tg/status", "GET").result()).jsonObject
        val name = if (o["linked"]?.jsonPrimitive?.boolean == true) (o["name"]?.jsonPrimitive?.content ?: "").ifBlank { "Telegram" } else null
        settings.setTgName(name)
        name
    }

    suspend fun unlink() {
        net { open("/v1/tg/unlink", "POST").apply { doOutput = true; outputStream.use { } }.result() }
        settings.setTgName(null)
    }

    suspend fun runIfDue(): Boolean {
        val every = settings.tgEveryDays.value
        if (settings.tgName.value == null || every <= 0) return false
        if (now() - settings.tgLastSent.value < every * DAY_MS - DAY_MS / 4) return false
        sendNow()
        return true
    }

    /** Собрать копию и отправить. @return размер в байтах */
    suspend fun sendNow(): Long {
        val withPhotos = settings.tgWithPhotos.value
        val bytes = withContext(Dispatchers.IO) {
            val out = ByteArrayOutputStream()
            if (withPhotos) backup.export(out) else backup.exportLight(out)
            out.toByteArray()
        }
        val sum = backup.summary(now() - 7 * DAY_MS)
        val name = "AvtoJournal_" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".zip"
        val caption = caption(sum, settings.currency.value, withPhotos, now())
        net {
            val q = "filename=" + URLEncoder.encode(name, "UTF-8") + "&caption=" + URLEncoder.encode(caption, "UTF-8")
            val c = open("/v1/tg/backup?$q", "POST")
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/zip")
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            c.result()
        }
        settings.setTgLastSent(now())
        return bytes.size.toLong()
    }

    companion object {
        /** Подпись к файлу в Telegram. */
        fun caption(s: BackupSummary, currency: String, withPhotos: Boolean, at: Long): String {
            val date = SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date(at))
            fun cars(n: Int) = when {
                n % 10 == 1 && n % 100 != 11 -> "$n машина"
                n % 10 in 2..4 && n % 100 !in 12..14 -> "$n машины"
                else -> "$n машин"
            }
            fun recs(n: Int) = when {
                n % 10 == 1 && n % 100 != 11 -> "$n запись"
                n % 10 in 2..4 && n % 100 !in 12..14 -> "$n записи"
                else -> "$n записей"
            }
            val money = String.format(Locale("ru"), "%,.0f", s.recentCost).replace(' ', ' ')
            return buildString {
                append("<b>АвтоЖурнал · копия от $date</b>\n")
                append("${cars(s.vehicles)} · ${recs(s.records)}")
                append(if (withPhotos) " · фото: ${s.photos}" else " · без фото")
                append("\n")
                if (s.recentRecords > 0) append("За неделю: ${recs(s.recentRecords)}, $money $currency\n")
                append("\nВосстановить: откройте этот файл на телефоне или в приложении — Настройки → «Загрузить из файла».")
            }
        }
    }
}
