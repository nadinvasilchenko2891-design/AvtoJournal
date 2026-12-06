package com.avtojournal

import com.avtojournal.data.Budgets
import com.avtojournal.data.CarRecord
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.MonthSummaries
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.Part
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.Range
import com.avtojournal.data.RecordType
import com.avtojournal.data.Recommendations
import com.avtojournal.data.SignalKind
import com.avtojournal.data.Signals
import com.avtojournal.data.Vehicle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Этап 2 версии 4: запас хода, сигналы, бюджет, итоги месяца, рекомендации. */
class Stage2LogicTest {
    private val day = 24L * 3600 * 1000
    private val now = 1_765_000_000_000L // декабрь 2025
    private val car = Vehicle(id = "v", name = "Тест", tankVolume = 50.0)

    private fun fuel(d: Int, odo: Int, l: Double, cost: Double = l * 50) =
        CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = now - d * day, odometer = odo, liters = l, cost = cost)

    @Test
    fun range_fromTankAndConsumption() {
        val recs = listOf(fuel(20, 1000, 40.0), fuel(10, 1500, 40.0)) // 8 л/100
        val info = OdometerInfo(1500, now - 10 * day, 50.0, now - 10 * day)
        val r = Range.estimate(car, recs, info, now) // проехали ещё ~500 км → израсходовано 40 л из 50
        assertEquals(125, r.rangeKm)
        assertNotNull(r.nextFillDate)
        val noTank = Range.estimate(car.copy(tankVolume = null), recs, info, now)
        assertNull(noTank.rangeKm)
    }

    @Test
    fun signals_fuelRiseOilFrequent() {
        var odo = 1000
        val recs = ArrayList<CarRecord>()
        recs += fuel(100, odo, 40.0)
        listOf(40.0, 40.0, 40.0, 40.0, 40.0, 46.0, 46.0, 46.0).forEachIndexed { i, l ->
            odo += 500; recs += fuel(90 - i * 10, odo, l)
        }
        recs += CarRecord(vehicleId = "v", type = RecordType.OIL, title = "", date = now - 60 * day, odometer = odo - 2000, liters = 1.0)
        val info = OdometerInfo(odo, now - 10 * day, 50.0, now - 10 * day)
        val parts = listOf(
            PartWithRecord(Part(recordId = "a", name = "Колодки"), now - 120 * day, odo - 3000, ""),
            PartWithRecord(Part(recordId = "b", name = "Колодки"), now - 30 * day, odo - 1000, ""),
        )
        val sig = Signals.build(car, recs, parts, info, null, nowMs = now)
        assertTrue(sig.any { it.kind == SignalKind.FUEL })
        assertTrue(sig.any { it.kind == SignalKind.OIL })
        assertTrue(sig.any { it.kind == SignalKind.FREQUENT })
    }

    @Test
    fun budget_fromMaintenanceHistory() {
        val item = MaintenanceItem(id = "m", vehicleId = "v", title = "Масло", intervalMonths = 6, lastDoneDate = now - 30 * day, lastDoneOdometer = 1000)
        val rec = CarRecord(vehicleId = "v", type = RecordType.SERVICE, title = "Масло", date = now - 30 * day, cost = 1800.0, doneItemIds = "m")
        val info = OdometerInfo(1000, now - 30 * day, null, now - 30 * day)
        val b = Budgets.build(listOf(item), emptyList(), listOf(rec), info, now)
        assertEquals(2, b.items.size) // через 5 и 11 месяцев
        assertEquals(3600.0, b.total, 0.01)
        assertEquals(12, b.perMonth.size)
        assertEquals(1800.0, Budgets.itemCost(item, listOf(rec))!!, 0.01)
    }

    @Test
    fun monthSummary_basics() {
        val start = MonthSummaries.monthStart(0, now)
        val recs = listOf(
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = start + day, odometer = 1000, liters = 40.0, cost = 2000.0, place = "WOG"),
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = start + 5 * day, odometer = 1500, liters = 40.0, cost = 2200.0, place = "OKKO"),
            CarRecord(vehicleId = "v", type = RecordType.REPAIR, title = "Колодки", date = start + 6 * day, odometer = 1550, cost = 3000.0),
        )
        val m = MonthSummaries.build(recs, emptyList(), 0, now)
        assertEquals(7200.0, m.total, 0.01)
        assertEquals("Колодки", m.biggest!!.title)
        assertEquals(550, m.km)
        assertEquals("WOG", m.cheapest!!.name)
        assertEquals(200.0, m.saving!!, 0.01)
    }

    @Test
    fun recommendations_skipExisting() {
        val have = listOf(MaintenanceItem(vehicleId = "v", title = "Замена масла"))
        val r = Recommendations.forVehicle(have)
        assertTrue(r.none { it.title.startsWith("Замена масла") })
        assertEquals(Recommendations.list.size - 1, r.size)
    }
}
