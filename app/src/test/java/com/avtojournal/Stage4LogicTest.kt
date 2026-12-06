package com.avtojournal

import com.avtojournal.data.Accident
import com.avtojournal.data.AccidentForm
import com.avtojournal.data.Border
import com.avtojournal.data.CarDocument
import com.avtojournal.data.CarRecord
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.DocState
import com.avtojournal.data.HistoryCheck
import com.avtojournal.data.Inspection
import com.avtojournal.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Этап 4: осмотр, ДТП, граница, проверяемая история. */
class Stage4LogicTest {
    private val t0 = 1_700_000_000_000L

    private fun rec(id: String, day: Int, odo: Int?, createdDay: Int = day, updatedDay: Int = createdDay, cost: Double = 100.0) = CarRecord(
        id = id, vehicleId = "v", type = RecordType.SERVICE, title = "ТО $id", date = t0 + day * DAY_MS, odometer = odo, cost = cost,
        createdAt = t0 + createdDay * DAY_MS, updatedAt = t0 + updatedDay * DAY_MS,
    )

    @Test
    fun code_stableAndSensitive() {
        val list = listOf(rec("a", 0, 1000), rec("b", 30, 2000))
        val code = HistoryCheck.code(list)
        assertEquals(code, HistoryCheck.code(list.reversed()))
        assertTrue(Regex("[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}").matches(code))
        // поменяли сумму — код другой
        assertNotEquals(code, HistoryCheck.code(listOf(rec("a", 0, 1000), rec("b", 30, 2000, cost = 50.0))))
        // удалили запись — код другой
        assertNotEquals(code, HistoryCheck.code(listOf(rec("a", 0, 1000))))
        // updatedAt в код не входит: перенос файлом его не ломает
        assertEquals(code, HistoryCheck.code(listOf(rec("a", 0, 1000, updatedDay = 99), rec("b", 30, 2000))))
        assertEquals("—", HistoryCheck.code(emptyList()))
    }

    @Test
    fun trust_countsLateEditedAndOdometerDrops() {
        val list = listOf(
            rec("a", 0, 1000),
            rec("b", 30, 5000, createdDay = 100), // внесена через 70 дней
            rec("c", 60, 4000, updatedDay = 90), // пробег меньше и исправлена позже
            rec("d", 70, 4950), // в пределах 100 км от максимума — не тревога
        )
        val t = HistoryCheck.build(list, mapOf("a" to 2))
        assertEquals(4, t.total)
        assertEquals(3, t.onTime)
        assertEquals(1, t.late)
        assertEquals(1, t.editedLater)
        assertEquals(1, t.withPhotos)
        assertEquals(1, t.odometerDrops.size)
        assertEquals(4000, t.odometerDrops[0].odometer)
        assertEquals(5000, t.odometerDrops[0].before)
        val lines = HistoryCheck.lines(t, "км", { "д" }, { it.toString() })
        assertTrue(lines.any { it.contains("3 из 4") })
        assertTrue(lines.any { it.startsWith("Внимание") })
    }

    @Test
    fun trust_noDrops() {
        val t = HistoryCheck.build(listOf(rec("a", 0, 1000), rec("b", 5, 1200)), emptyMap())
        assertTrue(HistoryCheck.lines(t, "км", { "" }, { "" }).any { it.contains("ни разу не уменьшался") })
    }

    @Test
    fun border_documentStatus() {
        val now = t0
        val back = t0 + 10 * DAY_MS
        val docs = listOf(
            CarDocument(vehicleId = "v", type = "Зелёная карта", expiryDate = t0 + 5 * DAY_MS),
            CarDocument(vehicleId = "v", type = "Водительские права", expiryDate = t0 + 400 * DAY_MS),
            CarDocument(vehicleId = "v", type = "Техпаспорт"),
            CarDocument(vehicleId = "v", type = "Доверенность", expiryDate = t0 - DAY_MS),
        )
        val st = Border.status(docs, back, now).associateBy { it.item.key }
        assertEquals(DocState.EXPIRES, st["green"]!!.state)
        assertEquals(DocState.OK, st["license"]!!.state)
        assertEquals(DocState.OK, st["techpass"]!!.state)
        assertEquals(DocState.EXPIRED, st["proxy"]!!.state)
        assertEquals(DocState.NONE, st["passport"]!!.state)
        assertEquals(DocState.MISSING, Border.status(emptyList(), back, now).first { it.item.key == "green" }.state)
    }

    @Test
    fun border_stateRoundTrip() {
        val s = Border.format(123L, setOf("green", "passport"))
        val (d, keys) = Border.parse(s)
        assertEquals(123L, d)
        assertEquals(setOf("green", "passport"), keys)
        assertEquals(null to emptySet<String>(), Border.parse(null))
        assertEquals(emptySet<String>(), Border.parse(Border.format(null, emptySet())).second)
    }

    @Test
    fun accident_notes() {
        val f = AccidentForm(where = "Измаил, пр. Суворова", otherName = "Иван", otherPlate = "BH1234AA", otherPolicy = "123", europrotocol = true)
        assertEquals("ДТП с BH1234AA, Измаил, пр. Суворова", Accident.title(f))
        val n = Accident.notes(f)
        assertTrue(n.contains("Второй участник: Иван, BH1234AA"))
        assertTrue(n.contains("полис 123"))
        assertTrue(n.contains("европротокол"))
        val docs = listOf(CarDocument(vehicleId = "v", type = "Страховка (ОСАГО)"), CarDocument(vehicleId = "v", type = "Техпаспорт"))
        assertEquals(1, Accident.ownPolicies(docs).size)
    }

    @Test
    fun inspection_texts() {
        assertTrue(Inspection.notes(12, emptyList(), "").contains("Замечаний нет"))
        val n = Inspection.notes(5, listOf("Дворники"), "  скрипят ")
        assertTrue(n.contains("5 из 12"))
        assertTrue(n.contains("Замечания: Дворники."))
        assertTrue(n.endsWith("скрипят"))
        assertEquals("Осмотр перед дорогой — замечаний: 2", Inspection.title(2))
    }
}
