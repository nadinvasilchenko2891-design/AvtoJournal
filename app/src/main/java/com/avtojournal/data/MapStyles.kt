package com.avtojournal.data

import android.util.Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Описание карты («стиль») с OpenFreeMap. Раньше его каждый раз скачивала сама карта, и пока оно не пришло,
 * не рисовалось ничего — ни улицы, ни «Мои точки» (27.12, #304 и #310). Теперь храним его в телефоне,
 * а если его ещё нет — показываем точки на пустом фоне [blank] и догружаем карту.
 */
class MapStyles(private val dir: File) {
    private fun file(dark: Boolean) = File(dir, if (dark) "style_dark.json" else "style_light.json")

    fun saved(dark: Boolean): String? = runCatching { file(dark).takeIf { it.exists() }?.readText()?.takeIf(::valid) }.getOrNull()

    /** Пора ли обновить сохранённое: адреса на сайте иногда меняются. */
    fun isOld(dark: Boolean, nowMs: Long = now()): Boolean = nowMs - file(dark).lastModified() !in 0..DAY_MS

    /** Скачать и сохранить. null — не вышло. Вызывать не в главном потоке. */
    fun download(dark: Boolean): String? = try {
        val c = URL(base + if (dark) "dark" else "liberty").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 12_000
            if (c.responseCode != 200) error("ответ ${c.responseCode}")
            val text = c.inputStream.bufferedReader().use { it.readText() }
            // вместо карты может прийти страница входа в чужой Wi-Fi — такое не сохраняем
            if (!valid(text)) error("это не описание карты")
            dir.mkdirs()
            val tmp = File(dir, file(dark).name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file(dark))) tmp.delete()
            text
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        Log.w("MapStyles", "карта не загрузилась: $e")
        null
    }

    fun clear() { file(true).delete(); file(false).delete() }

    companion object {
        /** Меняет только робот, чтобы проверить карту без интернета. */
        @Volatile var base = "https://tiles.openfreemap.org/styles/"

        fun valid(text: String): Boolean = runCatching {
            val o = Json.parseToJsonElement(text) as JsonObject
            (o["layers"] as JsonArray).isNotEmpty() && o["sources"] is JsonObject
        }.getOrDefault(false)

        /** Пустой фон без интернета: на нём видны наши точки. */
        fun blank(dark: Boolean): String =
            """{"version":8,"name":"blank","glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf","sources":{},""" +
                """"layers":[{"id":"background","type":"background","paint":{"background-color":"${if (dark) "#1B212B" else "#E9EEF5"}"}}]}"""
    }
}
