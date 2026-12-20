package com.avtojournal

import com.avtojournal.data.CarDocument
import com.avtojournal.data.CarRecord
import com.avtojournal.data.FirstStep
import com.avtojournal.data.FirstStepsLogic
import com.avtojournal.data.FuelOutliers
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.MonthDigest
import com.avtojournal.data.MonthSummaries
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.RecordType
import com.avtojournal.data.SignalKind
import com.avtojournal.data.Signals
import com.avtojournal.data.Vehicle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Сигнал «странный расход», месячная сводка, первые шаги. */
class InsightsLogicTest {
    private val day = 24L * 3600 * 1000
    private val now = 1_765_000_000_000L // начало декабря 2025
    private val car = Vehicle(id = "v", name = "Octavia", tankVolume = 50.0)

    private fun fuel(d: Int, odo: Int, l: Double, cost: Double = l * 50, missed: Boolean = false) =
        CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = now - d * day, odometer = odo, liters = l, cost = cost, missedPrevious = missed)

    /** Ровно 8 л/100 на каждом участке по 500 км, кроме [odd]-го (там литров [oddL]). */
    private fun series(odd: Int = -1, oddL: Double = 40.0): List<CarRecord> =
        (0..6).map { i -> fuel(70 - i * 10, 10_000 + i * 500, if (i == odd) oddL else 40.0) }

    @Test
    fun outlier_lowMeansMissedFill() {
        val recs = series(odd = 4, oddL = 20.0) // 4 л/100 при обычных 8
        val o = FuelOutliers.find(recs, 0)
        assertEquals(1, o.size)
        assertTrue(o[0].low)
        assertEquals(recs[4].id, o[0].recordId)
        assertEquals(recs[4].id, o[0].fixRecordId)
        assertEquals(8.0, o[0].usual, 0.01)
        assertTrue(FuelOutliers.hint(o[0]).contains("Пропустил прошлую заправку"))
    }

    @Test
    fun outlier_highPointsToStartOfSegment() {
        val recs = series(odd = 5, oddL = 80.0) // 16 л/100
        val o = FuelOutliers.find(recs, 0).single()
        assertFalse(o.low)
        assertEquals(recs[5].id, o.recordId)
        assertEquals(recs[4].id, o.fixRecordId)
    }

    @Test
    fun outlier_noneWhenEven_orTooFewPoints() {
        assertTrue(FuelOutliers.find(series(), 0).isEmpty())
        val few = series(odd = 2, oddL = 20.0).take(4) // 3 участка — сравнивать не с чем
        assertTrue(FuelOutliers.find(few, 0).isEmpty())
    }

    @Test
    fun outlier_goneAfterMarkingMissed() {
        val recs = series(odd = 4, oddL = 20.0).toMutableList()
        recs[4] = recs[4].copy(missedPrevious = true)
        assertTrue(FuelOutliers.find(recs, 0).isEmpty())
        assertNull(FuelOutliers.check(recs, recs[4]))
    }

    @Test
    fun outlier_becomesSignalWithRecord() {
        val recs = series(odd = 4, oddL = 20.0)
        val info = OdometerInfo(13_000, now - 10 * day, 50.0, now - 10 * day)
        val s = Signals.build(car, recs, emptyList(), info, null, nowMs = now).single { it.kind == SignalKind.ODD_FILL }
        assertFalse(s.warn) // ошибка в данных — на Главной, без уведомления
        assertEquals(recs[4].id, s.recordId)
    }

    @Test
    fun digest_textHasTotalsCategoriesAndUpcoming() {
        val nov = MonthSummaries.monthStart(-1, now)
        val recs = listOf(
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = nov + 2 * day, odometer = 10_000, liters = 40.0, cost = 2000.0),
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = nov + 12 * day, odometer = 10_600, liters = 40.0, cost = 2100.0),
            CarRecord(vehicleId = "v", type = RecordType.SERVICE, title = "Замена масла", date = nov + 15 * day, odometer = 10_700, cost = 1200.0),
            CarRecord(vehicleId = "v", type = RecordType.WASH, title = "", date = nov - 5 * day, cost = 300.0),
        )
        val m = MonthSummaries.build(recs, emptyList(), -1, now)
        val info = OdometerInfo(10_700, nov + 15 * day, 30.0, nov + 15 * day)
        val docs = listOf(CarDocument(vehicleId = "v", type = "Страховка (ОСАГО)", expiryDate = now + 20 * day))
        val plan = listOf(MaintenanceItem(vehicleId = "v", title = "Масло", intervalKm = 10_000, lastDoneOdometer = 500))
        val up = MonthDigest.upcoming(plan, docs, info, "км", now)
        assertEquals(2, up.size)
        assertTrue(up[0].startsWith("Масло — просрочено"))
        assertTrue(up[1].startsWith("Страховка (ОСАГО) — через 20"))

        val t = MonthDigest.text(
            "Octavia", m, up, "км",
            money = { "${it.toInt()} ₴" }, money2 = { String.format("%.2f ₴", it) }, number = { it.toString() }, date = { "dd.mm" },
        )
        val lines = t.lines()
        assertEquals("📊 Octavia — итоги: ноябрь", lines[0])
        assertTrue(lines[1].startsWith("Потрачено 5300 ₴ (↑"))
        assertTrue(t.contains("• Заправка — 4100 ₴"))
        assertTrue(t.contains("• ТО — 1200 ₴"))
        assertTrue(t.contains("Крупнее всего: Заправка") || t.contains("Крупнее всего: Замена масла"))
        assertTrue(t.contains("Впереди (30 дней):"))
    }

    @Test
    fun digest_emptyMonth_noText() {
        val m = MonthSummaries.build(emptyList(), emptyList(), -1, now)
        assertEquals("", MonthDigest.text("X", m, emptyList(), "км", { "" }, { "" }, { "" }, { "" }))
    }

    @Test
    fun firstSteps_countAndNext() {
        val s = FirstStepsLogic.build(hasPlan = true, hasDocument = false, backupOn = false, telegramOn = true)
        assertEquals(2, s.count)
        assertEquals(4, s.total)
        assertEquals(FirstStep.DOCUMENT, s.next)
        assertFalse(s.allDone)
        assertTrue(FirstStepsLogic.build(true, true, true, true).allDone)
    }
}
