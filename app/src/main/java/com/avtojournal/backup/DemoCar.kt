package com.avtojournal.backup

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * «Посмотреть на демо-машине»: заполненный журнал «Демо · Октавия» из assets.
 * Все даты сдвигаются к сегодняшнему дню, чтобы журнал выглядел свежим (а не «просрочено» через полгода).
 * Демо — обычная машина: её можно удалить как любую другую (Паспорт → Данные → «Удалить автомобиль»).
 */
object DemoCar {
    const val ASSET = "AvtoJournal_demo.zip"
    /** id машины-примера в демо-копии: по нему пример «тихий» (без напоминаний) и с плашкой. */
    const val ID = "ed33ce6a-de24-4c28-b41a-7994ccfdb4f5"
    const val NAME = "Пример · Октавия"
    private const val OLD_NAME = "Демо · Октавия"

    fun isDemo(vehicleId: String?): Boolean = vehicleId == ID

    suspend fun load(context: Context, backup: BackupManager): ImportResult {
        val src = context.assets.open(ASSET).use { it.readBytes() }
        return backup.import(ByteArrayInputStream(shifted(src, System.currentTimeMillis())), ImportMode.MERGE, pass = null)
    }

    /** Копия zip, где в data.json все отметки времени сдвинуты так, что «выгружено» = [now]. */
    fun shifted(zip: ByteArray, now: Long): ByteArray {
        val out = ByteArrayOutputStream()
        ZipInputStream(ByteArrayInputStream(zip)).use { zin ->
            ZipOutputStream(out).use { zout ->
                var e = zin.nextEntry
                while (e != null) {
                    var bytes = zin.readBytes()
                    if (e.name == "data.json") bytes = shiftJson(bytes.toString(Charsets.UTF_8), now).replace(OLD_NAME, NAME).toByteArray(Charsets.UTF_8)
                    zout.putNextEntry(ZipEntry(e.name))
                    zout.write(bytes)
                    zout.closeEntry()
                    e = zin.nextEntry
                }
            }
        }
        return out.toByteArray()
    }

    /** Любое число, похожее на дату в мс (после 2017 г.), сдвигаем на (now − exportedAt). */
    fun shiftJson(text: String, now: Long): String {
        val root = Json.parseToJsonElement(text) as JsonObject
        val exported = (root["exportedAt"] as? JsonPrimitive)?.longOrNull ?: return text
        val delta = now - exported
        fun walk(el: JsonElement): JsonElement = when (el) {
            is JsonObject -> JsonObject(el.mapValues { walk(it.value) })
            is JsonArray -> JsonArray(el.map { walk(it) })
            is JsonPrimitive -> {
                val v = if (el.isString) null else el.longOrNull
                if (v != null && v > 1_500_000_000_000L) JsonPrimitive(v + delta) else el
            }
        }
        return walk(root).toString()
    }
}
