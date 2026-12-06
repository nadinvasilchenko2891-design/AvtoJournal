package com.avtojournal

import com.avtojournal.data.CarModels
import com.avtojournal.data.CarRecord
import com.avtojournal.data.CheckField
import com.avtojournal.data.Checks
import com.avtojournal.data.CsvImport
import com.avtojournal.data.FillReports
import com.avtojournal.data.Fuel
import com.avtojournal.data.OdometerInfo
import com.avtojournal.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Этап 1 версии 4: проверки цифр, итог заправки, пропущенная заправка, импорт CSV, марки. */
class V4LogicTest {
    private val day = 24L * 3600 * 1000
    private val t0 = 1_700_000_000_000L

    private fun fuel(id: String, d: Int, odo: Int, l: Double, cost: Double, full: Boolean = true, missed: Boolean = false) =
        CarRecord(id = id, vehicleId = "v", type = RecordType.FUEL, title = "", date = t0 + d * day,
            odometer = odo, liters = l, cost = cost, fullTank = full, missedPrevious = missed)

    @Test
    fun checks_odometerExtraDigitAndLower() {
        val info = OdometerInfo(lastOdometer = 210_637, lastDate = t0, kmPerDay = 50.0, lastEntryDate = t0)
        val extra = Checks.record(RecordType.FUEL, t0 + 3 * day, 2_106_370, 40.0, 2000.0, 0, true, info, emptyList(), null)
        assertEquals(CheckField.ODOMETER, extra.single().field)
        assertTrue(extra.single().text.contains("лишняя цифра"))
        val lower = Checks.record(RecordType.SERVICE, t0 + day, 200_000, null, 500.0, 0, true, info, emptyList(), null)
        assertEquals(CheckField.ODOMETER, lower.single().field)
        val normal = Checks.record(RecordType.FUEL, t0 + 7 * day, 211_100, 40.0, 2000.0, 0, true, info, emptyList(), null)
        assertTrue(normal.isEmpty())
        // правка старой записи не проверяется на «меньше последнего»
        assertTrue(Checks.record(RecordType.SERVICE, t0 + day, 200_000, null, 0.0, 0, false, info, emptyList(), null).isEmpty())
    }

    @Test
    fun checks_tankAndPrice() {
        val info = OdometerInfo(0, t0, null, t0)
        val hist = listOf(fuel("a", 0, 1000, 40.0, 2000.0)) // 50 за литр
        val tooMuch = Checks.record(RecordType.FUEL, t0 + day, null, 80.0, 4000.0, 0, true, info, hist, 55.0)
        assertTrue(tooMuch.any { it.field == CheckField.LITERS })
        val price = Checks.record(RecordType.FUEL, t0 + day, null, 40.0, 20000.0, 0, true, info, hist, 55.0)
        assertTrue(price.any { it.field == CheckField.PRICE })
        assertTrue(Checks.record(RecordType.FUEL, t0 + day, null, 40.0, 2100.0, 0, true, info, hist, 55.0).isEmpty())
    }

    @Test
    fun fuel_missedPreviousSkipsSegment() {
        val recs = listOf(
            fuel("1", 0, 1000, 40.0, 2000.0),
            fuel("2", 7, 1500, 40.0, 2000.0),              // 8 л/100
            fuel("3", 14, 2600, 40.0, 2000.0, missed = true), // забыли одну заправку — не считаем
            fuel("4", 21, 3100, 45.0, 2250.0),             // 9 л/100
        )
        val s = Fuel.stats(recs, 0)
        assertEquals(listOf(8.0, 9.0), s.points.map { it.second })
        assertEquals(85.0 / 1000 * 100, s.avgConsumption!!, 0.01)
    }

    @Test
    fun fillReport_basics() {
        val recs = listOf(
            fuel("1", 0, 1000, 40.0, 2000.0),
            fuel("2", 6, 1500, 40.0, 2000.0),
            fuel("3", 12, 2000, 40.0, 2000.0),
            fuel("4", 18, 2500, 46.0, 2300.0),
        )
        val first = FillReports.build(recs.take(1), recs[0])
        assertTrue(first.first)
        assertNull(first.consumption)

        val r = FillReports.build(recs, recs[3])
        assertEquals(9.2, r.consumption!!, 0.01)
        assertEquals(500, r.km)
        assertEquals(6, r.days)
        assertEquals(2300.0 / 500, r.costPerKm!!, 0.001)
        assertEquals(8.0, r.avg5!!, 0.01)
        assertEquals(1, r.vsAvg)
        assertEquals(6, r.nextInDays)
        val same = FillReports.build(recs, recs[2])
        assertEquals(0, same.vsAvg)
    }

    @Test
    fun csv_ownExportRoundTrip() {
        val csv = "﻿Автомобиль;Дата;Время;Тип;Название;Пробег;Стоимость;Литры;Топливо;Полный бак;Место;Запчасти;Работа;Валюта;Сумма в валюте;Курс;Коды ошибок;Пропущена прошлая заправка;Заметки\n" +
            "Семейный;01.03.2024;10:30;Заправка;Заправка;150000;2000,50;40,5;Дизель;да;OKKO;;;;;;;;\n" +
            "Семейный;05.03.2024;12:00;ТО;Замена масла;150400;1800;;;;СТО;Масло;600;;;;;;заметка\n" +
            "Семейный;09.03.2024;09:00;Заправка;Заправка;150900;1000;20;Дизель;нет;WOG;;;;;;;да;\n"
        val p = CsvImport.parse(csv)
        assertEquals(3, p.rows.size)
        val f = p.rows[0]
        assertEquals(RecordType.FUEL, f.type)
        assertEquals(150000, f.odometer)
        assertEquals(2000.5, f.cost, 0.001)
        assertEquals(40.5, f.liters!!, 0.001)
        assertEquals("OKKO", f.place)
        assertTrue(f.fullTank)
        assertEquals(RecordType.SERVICE, p.rows[1].type)
        assertEquals("Замена масла", p.rows[1].title)
        assertFalse(p.rows[2].fullTank)
        assertTrue(p.rows[2].missedPrevious)
        assertEquals(listOf("Семейный"), p.vehicleNames)
        // повторный импорт не задваивает
        val (recs, dup) = CsvImport.toRecords(p.rows, "v", emptyList())
        assertEquals(3, recs.size)
        val (again, dup2) = CsvImport.toRecords(p.rows, "v", recs)
        assertEquals(0, again.size)
        assertEquals(3, dup2)
        assertEquals(0, dup)
    }

    @Test
    fun csv_fuellyCommaAndSections() {
        val fuelly = "odometer,litres,price,city_percentage,fuelup_date,tags,notes,missed_fuelup,partial_fuelup\n" +
            "208065,58.880,1.38,25,2014-07-11,,\"Auto, trip\",0,0\n" +
            "208900,50.000,1.40,25,2014-07-20,,,1,1\n"
        val a = CsvImport.parse(fuelly)
        assertEquals(2, a.rows.size)
        assertEquals(RecordType.FUEL, a.rows[0].type)
        assertEquals(58.88 * 1.38, a.rows[0].cost, 0.01)
        assertEquals("Auto, trip", a.rows[0].notes)
        assertFalse(a.rows[1].fullTank)
        assertTrue(a.rows[1].missedPrevious)

        val sections = "#Refuelling\nDate;Odometer;Liters;Total cost;Gas station\n15/03/2024;1000;40;2000;WOG\n" +
            "\n#Service\nDate;Odometer;Total cost;Type of service\n20/03/2024;1200;1500;Oil change\n"
        val b = CsvImport.parse(sections)
        assertEquals(2, b.rows.size)
        assertEquals(RecordType.FUEL, b.rows[0].type)
        assertEquals(RecordType.SERVICE, b.rows[1].type)
        assertEquals("WOG", b.rows[0].place)
    }

    @Test
    fun csv_numbersAndDates() {
        assertEquals(1234.56, CsvImport.parseNumber("1 234,56")!!, 0.001)
        assertEquals(1234.56, CsvImport.parseNumber("1,234.56")!!, 0.001)
        assertEquals(1234.56, CsvImport.parseNumber("R$ 1.234,56")!!, 0.001)
        assertEquals(12.5, CsvImport.parseNumber("12,5")!!, 0.001)
        assertNull(CsvImport.parseNumber("—"))
        assertNotNull(CsvImport.parseDate("2024-03-15"))
        assertNotNull(CsvImport.parseDate("15.03.2024 10:30"))
        assertEquals(CsvImport.parseDate("03/15/2024"), CsvImport.parseDate("15/03/2024"))
        assertNull(CsvImport.parseDate("Дата"))
    }

    @Test
    fun carModels() {
        assertTrue("Skoda" in CarModels.brands)
        assertTrue("Octavia" in CarModels.models("skoda"))
        assertTrue("Vesta" in CarModels.models("Lada"))
        assertTrue(CarModels.models("Неизвестная").isEmpty())
    }
}
