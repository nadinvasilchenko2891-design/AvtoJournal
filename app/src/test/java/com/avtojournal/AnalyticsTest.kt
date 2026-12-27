package com.avtojournal

import com.avtojournal.data.CarRecord
import com.avtojournal.data.Costs
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.DueStatus
import com.avtojournal.data.Fuel
import com.avtojournal.data.Maintenance
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.OdometerReading
import com.avtojournal.data.RecordType
import com.avtojournal.data.Vehicle
import com.avtojournal.ui.Fmt
import com.avtojournal.ui.parseDouble
import com.avtojournal.ui.parseInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Быстрые тесты расчётов — без телефона, выполняются за секунды. */
class AnalyticsTest {

    private val t0 = 1_700_000_000_000L // фиксированная «точка отсчёта»
    private fun day(n: Int) = t0 + n * DAY_MS
    private val car = Vehicle(id = "v", name = "Тест", initialOdometer = 100_000, createdAt = t0, updatedAt = t0)

    private fun fuel(odo: Int, liters: Double, cost: Double, full: Boolean = true, kind: Int = 0, d: Int = 0) =
        CarRecord(
            vehicleId = "v", type = RecordType.FUEL, title = "Заправка", date = day(d),
            odometer = odo, liters = liters, cost = cost, fullTank = full, fuelKind = kind,
        )

    // ---------------- Пробег ----------------

    @Test
    fun odometer_noData() {
        val info = OdometerInfo.compute(Vehicle(name = "x", createdAt = t0), emptyList(), emptyList())
        assertEquals(0, info.lastOdometer)
        assertNull(info.kmPerDay)
    }

    @Test
    fun odometer_estimatesByAverage() {
        // 0-й день: 100 000, 30-й день: 101 500 → 50 км/день
        val records = listOf(CarRecord(vehicleId = "v", type = RecordType.SERVICE, title = "ТО", date = day(30), odometer = 101_500))
        val info = OdometerInfo.compute(car, records, emptyList())
        assertEquals(101_500, info.lastOdometer)
        assertEquals(50.0, info.kmPerDay!!, 0.01)
        assertEquals(102_000, info.estimate(day(40)))
    }

    @Test
    fun odometer_estimateStopsAfter60Days() {
        // 50 км/день, последний пробег на 30-й день; через 170 дней прибавляем только 60 дней → +3 000, а не +8 500
        val records = listOf(CarRecord(vehicleId = "v", type = RecordType.SERVICE, title = "ТО", date = day(30), odometer = 101_500))
        val info = OdometerInfo.compute(car, records, emptyList())
        assertEquals(104_500, info.estimate(day(200)))
        assertEquals(170, info.daysSinceEntry(day(200)))
    }

    @Test
    fun odometer_usesReadings() {
        val readings = listOf(OdometerReading(vehicleId = "v", date = day(20), odometer = 102_000))
        val info = OdometerInfo.compute(car, emptyList(), readings)
        assertEquals(102_000, info.lastOdometer)
        assertEquals(100.0, info.kmPerDay!!, 0.01)
        assertEquals(day(20), info.lastEntryDate)
    }

    @Test
    fun odometer_tooShortSpan_noRate() {
        val readings = listOf(OdometerReading(vehicleId = "v", date = day(3), odometer = 100_300))
        val info = OdometerInfo.compute(car, emptyList(), readings)
        assertNull(info.kmPerDay)
        assertEquals(100_300, info.estimate(day(100)))
    }

    // ---------------- Регламент ----------------

    private val oil = MaintenanceItem(
        vehicleId = "v", title = "Масло", intervalKm = 10_000, intervalMonths = 12,
        lastDoneDate = t0, lastDoneOdometer = 100_000, notifyKm = 500, notifyDays = 7,
    )

    @Test
    fun maintenance_ok() {
        val d = Maintenance.due(oil, 101_000, day(10))
        assertEquals(DueStatus.OK, d.status)
        assertEquals(110_000, d.dueOdometer)
        assertEquals(9_000, d.kmLeft)
    }

    @Test
    fun maintenance_soonByKm() {
        assertEquals(DueStatus.SOON, Maintenance.due(oil, 109_600, day(10)).status)
    }

    @Test
    fun maintenance_overdueByKm() {
        val d = Maintenance.due(oil, 110_100, day(10))
        assertEquals(DueStatus.OVERDUE, d.status)
        assertEquals(-100, d.kmLeft)
    }

    @Test
    fun maintenance_overdueByDate_whicheverFirst() {
        // пробег почти не вырос, но прошло больше 12 месяцев
        assertEquals(DueStatus.OVERDUE, Maintenance.due(oil, 101_000, day(400)).status)
    }

    @Test
    fun maintenance_soonByDate() {
        assertEquals(DueStatus.SOON, Maintenance.due(oil, 101_000, day(362)).status)
    }

    @Test
    fun maintenance_disabledAndUnknown() {
        assertEquals(DueStatus.DISABLED, Maintenance.due(oil.copy(enabled = false), 120_000).status)
        assertEquals(DueStatus.UNKNOWN, Maintenance.due(oil.copy(lastDoneDate = null, lastDoneOdometer = null), 120_000).status)
    }

    /** V35: одно масло — срок, набор и заметки целы; своих названий не трогаем. */
    @Test
    fun oneOilItem() {
        val new = MaintenanceItem(id = "n", vehicleId = "v", title = "Замена масла и фильтра", intervalKm = 8_000, notes = "Castrol")
        val old = MaintenanceItem(id = "o", vehicleId = "v", title = "Моторное масло и масляный фильтр", intervalKm = 15_000, lastDoneDate = 500, lastDoneOdometer = 100_000, kitJson = "[1]")
        val own = MaintenanceItem(id = "x", vehicleId = "v", title = "Масло в КПП", intervalKm = 60_000)
        // одно старое название — просто переименовать
        val one = Maintenance.mergeOil(listOf(old, own))!!
        assertEquals(old.copy(title = "Замена масла и фильтра"), one.keep)
        assertTrue(one.remove.isEmpty())
        // оба: сроки считались по старому — они и остаются
        val both = Maintenance.mergeOil(listOf(new.copy(enabled = false), old, own))!!
        assertEquals("o", both.keep.id); assertEquals(listOf("n"), both.remove.map { it.id })
        assertEquals(15_000, both.keep.intervalKm); assertEquals(100_000, both.keep.lastDoneOdometer)
        assertEquals("[1]", both.keep.kitJson); assertEquals("Castrol", both.keep.notes); assertTrue(both.keep.enabled)
        // оба отмечены — остаётся более поздняя замена
        assertEquals("n", Maintenance.mergeOil(listOf(new.copy(lastDoneDate = 900, lastDoneOdometer = 110_000), old))!!.keep.id)
        // ни один не отмечен — остаётся «Замена масла и фильтра»
        assertEquals("n", Maintenance.mergeOil(listOf(old.copy(lastDoneDate = null, lastDoneOdometer = null), new))!!.keep.id)
        assertEquals(null, Maintenance.mergeOil(listOf(new, own)))
        assertEquals(1, Maintenance.template(car).count { it.title.contains("масла") })
    }

    @Test
    fun maintenance_template_respectsFuel() {
        val diesel = Maintenance.template(car.copy(fuelType = "Дизель"))
        assertTrue(diesel.none { it.title.contains("Свечи") })
        val lpg = Maintenance.template(car.copy(secondFuel = "Газ"))
        assertTrue(lpg.any { it.title.contains("ГБО") })
    }

    // ---------------- Топливо ----------------

    @Test
    fun fuel_fullToFull() {
        val records = listOf(fuel(1_000, 40.0, 2000.0, d = 0), fuel(1_500, 40.0, 2000.0, d = 5))
        val s = Fuel.stats(records, 0)
        assertEquals(8.0, s.avgConsumption!!, 0.001)
        assertEquals(1, s.points.size)
        assertEquals(50.0, s.avgPrice!!, 0.001)
    }

    @Test
    fun fuel_partialFillsAreSummed() {
        val records = listOf(
            fuel(1_000, 40.0, 2000.0),
            fuel(1_500, 40.0, 2000.0),            // 8.0
            fuel(2_000, 20.0, 1000.0, full = false),
            fuel(2_500, 20.0, 1000.0),            // (20+20)/1000 = 4.0
        )
        val s = Fuel.stats(records, 0)
        assertEquals(2, s.points.size)
        assertEquals(4.0, s.points.last().second, 0.001)
        assertEquals(80.0 / 1500 * 100, s.avgConsumption!!, 0.001)
    }

    @Test
    fun fuel_noFullTank_noConsumption() {
        val s = Fuel.stats(listOf(fuel(1_000, 40.0, 2000.0, full = false), fuel(1_500, 30.0, 1500.0, full = false)), 0)
        assertNull(s.avgConsumption)
        assertEquals(70.0, s.totalLiters, 0.001)
    }

    @Test
    fun fuel_biFuel_separateAndSavings() {
        val lpgCar = car.copy(secondFuel = "Газ", baseConsumption = 10.0)
        val records = listOf(
            fuel(1_000, 40.0, 2400.0, kind = 0),           // бензин 60 за литр
            fuel(1_000, 50.0, 1500.0, kind = 1),           // газ 30 за литр
            fuel(2_000, 60.0, 1800.0, kind = 1),           // газ: 60 л на 1000 км = 6.0
        )
        val sum = Fuel.summary(lpgCar, records, emptyList())
        val petrol = sum.stats.first { it.kind == 0 }
        val gas = sum.stats.first { it.kind == 1 }
        assertEquals(60.0, petrol.avgPrice!!, 0.001)
        assertEquals(6.0, gas.avgConsumption!!, 0.001)
        // Без ГБО 1000 км × 10 л/100 × 60 = 6000; фактически после первой заправки потрачено 1500 + 1800
        assertEquals(6000.0 - 3300.0, sum.lpgSavings!!, 0.001)
    }

    // ---------------- Суммы ----------------

    @Test
    fun costs_monthly_lastBucketIsCurrentMonth() {
        val now = System.currentTimeMillis()
        val r = listOf(
            CarRecord(vehicleId = "v", type = RecordType.REPAIR, title = "a", date = now, cost = 100.0),
            CarRecord(vehicleId = "v", type = RecordType.REPAIR, title = "b", date = now, cost = 50.0),
        )
        val m = Costs.monthly(r, 12, now)
        assertEquals(12, m.size)
        assertEquals(150.0, m.last().second, 0.001)
        assertEquals(0.0, m.first().second, 0.001)
    }

    // ---------------- Форматирование ----------------

    @Test
    fun format_decimal() {
        assertEquals("9,4", Fmt.decimal(9.4))
        assertEquals("45", Fmt.decimal(45.0))
        assertEquals("0", Fmt.decimal(0.0))
        assertEquals("0,75", Fmt.decimal(0.75))
    }

    @Test
    fun parse_userInput() {
        assertEquals(1250.5, parseDouble("1 250,50")!!, 0.0001)
        assertEquals(12.0, parseDouble("12")!!, 0.0001)
        assertNull(parseDouble(""))
        assertEquals(187500, parseInt("187 500"))
        assertNull(parseInt("abc"))
    }
}
