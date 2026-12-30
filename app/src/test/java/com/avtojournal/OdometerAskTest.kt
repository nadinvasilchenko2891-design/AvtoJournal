package com.avtojournal

import com.avtojournal.data.CarRecord
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.Fuel
import com.avtojournal.data.Maintenance
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.OdometerAsk
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** V42: пробег только вписанный; прикидка — лишь повод спросить. */
class OdometerAskTest {
    private val t = Calendar.getInstance().apply { clear(); set(2026, Calendar.NOVEMBER, 10, 12, 0) }.timeInMillis
    private fun info(rate: Double? = 100.0) = OdometerInfo(203_154, t, rate, t)
    private fun item(title: String, dueKm: Int) =
        MaintenanceItem(id = title, vehicleId = "v", title = title, intervalKm = 10_000, lastDoneOdometer = dueKm - 10_000, notifyKm = 500)

    @Test fun maybe_onlyWhenGuessIsWorse() {
        val oil = item(Maintenance.OIL_TITLE, 204_454)            // ещё 1300 км
        val at = t + 9 * DAY_MS                                    // по расчёту +900
        assertTrue(OdometerAsk.maybe(listOf(oil), info(), t + 5 * DAY_MS).isEmpty())
        val m = OdometerAsk.maybe(listOf(oil), info(), at)
        assertEquals("Возможно, скоро менять масло", OdometerAsk.title(m))
        assertEquals(1300, m.single().kmLeft)
        assertEquals("Возможно, пора менять масло", OdometerAsk.title(OdometerAsk.maybe(listOf(oil), info(), t + 14 * DAY_MS)))
        // уже просрочено по-настоящему — об этом говорит План, гадать нечего
        assertTrue(OdometerAsk.maybe(listOf(item("Масло", 203_000)), info(), at).isEmpty())
        // нет среднего пробега или только что вписали — не спрашиваем
        assertTrue(OdometerAsk.maybe(listOf(oil), info(null), at).isEmpty())
        assertTrue(OdometerAsk.maybe(listOf(item("Масло", 203_700)), info(), t + DAY_MS).isEmpty())
    }

    @Test fun title_severalAndCase() {
        val m = OdometerAsk.maybe(listOf(item("Воздушный фильтр", 204_000), item("ГРМ", 203_800)), info(), t + 7 * DAY_MS)
        assertEquals("Возможно, пора: ГРМ и ещё 1", OdometerAsk.title(m))
        assertEquals("Возможно, скоро: воздушный фильтр", OdometerAsk.title(m.drop(1)))
    }

    @Test fun shouldAsk_periodAndEarly() {
        fun ask(every: Int, day: Int, maybe: Boolean = false, asked: Int = -100) =
            OdometerAsk.shouldAsk(every, info(), maybe, t + asked * DAY_MS, t + day * DAY_MS)
        assertFalse(ask(14, 13)); assertTrue(ask(14, 14))
        assertFalse(ask(14, 20, asked = 14)); assertTrue(ask(14, 28, asked = 14))
        assertTrue(ask(30, 5, maybe = true)); assertFalse(ask(30, 8, maybe = true, asked = 5)); assertTrue(ask(30, 12, maybe = true, asked = 5))
        assertFalse(ask(0, 300, maybe = true))
        assertTrue(ask(21, 21)); assertFalse(ask(21, 20))
    }

    @Test fun ago_byCalendar() {
        fun at(d: Int, h: Int) = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, d, h, 30) }.timeInMillis
        fun i(from: Long) = OdometerInfo(1000, from, null, from)
        assertEquals(0, i(at(30, 1)).daysAgo(at(30, 23))); assertEquals(1, i(at(29, 23)).daysAgo(at(30, 0)))
        assertEquals("33 дня назад", OdometerAsk.ago(33)); assertEquals("вчера", OdometerAsk.ago(1)); assertEquals("сегодня", OdometerAsk.ago(0))
        assertEquals(1000, i(at(30, 1)).enteredToday(at(30, 20))); assertNull(i(at(29, 1)).enteredToday(at(30, 20)))
        assertEquals("раз в 21 день", OdometerAsk.everyText(21)); assertEquals("не спрашивать", OdometerAsk.everyText(0))
        assertFalse(OdometerAsk.isStale(14, info(), t + 13 * DAY_MS)); assertTrue(OdometerAsk.isStale(14, info(), t + 14 * DAY_MS))
        assertTrue(info().tooFar(2_031_540, t + DAY_MS)); assertFalse(info().tooFar(204_100, t + DAY_MS))
    }

    @Test fun source_whereWrongNumberCameFrom() {
        val v = com.avtojournal.data.Vehicle(id = "v", name = "А", createdAt = t, initialOdometer = 200_000)
        val r = CarRecord(id = "r", vehicleId = "v", type = RecordType.FUEL, title = "", date = t + DAY_MS, odometer = 201_000)
        val bad = com.avtojournal.data.OdometerReading(id = "x", vehicleId = "v", date = t + 2 * DAY_MS, odometer = 2_010_000)
        fun src(recs: List<CarRecord>, rd: List<com.avtojournal.data.OdometerReading>) =
            OdometerInfo.source(OdometerInfo.compute(v, recs, rd), v, recs, rd)
        val s = src(listOf(r), listOf(bad)) as com.avtojournal.data.OdometerSource.Reading
        assertEquals("x", s.id); assertEquals(201_000, s.left.lastOdometer)
        assertEquals(com.avtojournal.data.OdometerSource.Record("r", "Заправка"), src(listOf(r), emptyList()))
        assertEquals(com.avtojournal.data.OdometerSource.Initial, src(emptyList(), emptyList()))
    }

    /** Поле «Пробег» теперь пустое: заправка без пробега не должна занижать расход. */
    @Test fun fuelWithoutOdometer_keepsLiters() {
        fun f(d: Int, odo: Int?, l: Double, missed: Boolean = false) =
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = t + d * DAY_MS, odometer = odo, liters = l, cost = l * 50, fullTank = true, missedPrevious = missed)
        val s = Fuel.stats(listOf(f(0, 1000, 40.0), f(7, null, 40.0), f(14, 2000, 40.0)), 0)
        assertEquals(8.0, s.avgConsumption!!, 0.001)
        // до первого полного бака и после последнего — не мешает
        assertEquals(8.0, Fuel.stats(listOf(f(-3, null, 30.0), f(0, 1000, 40.0), f(7, 1500, 40.0), f(9, null, 20.0)), 0).avgConsumption!!, 0.001)
        assertNull(Fuel.stats(listOf(f(0, 1000, 40.0), f(7, null, 40.0, missed = true), f(14, 2000, 40.0)), 0).avgConsumption)
    }
}
