package com.avtojournal

import com.avtojournal.data.CarInfo
import com.avtojournal.data.PartAnswer
import com.avtojournal.data.PartsLogic
import com.avtojournal.data.RecordType
import com.avtojournal.data.ShopInfo
import com.avtojournal.data.Vehicle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartsLogicTest {
    @Test fun carLineAndInfo() {
        val v = Vehicle(name = "Тачка", brand = "Volkswagen", model = "Touran", year = 2013, fuelType = "Дизель",
            passportJson = """[{"label":"Двигатель","value":"2.0 TDI"}]""")
        val c = PartsLogic.carInfo(v)
        assertEquals("Volkswagen Touran · 2013 · 2.0 TDI · дизель", PartsLogic.carLine(c))
        assertEquals("", PartsLogic.carLine(CarInfo()))
    }

    @Test fun splitNote() {
        assertEquals("Bosch" to "0986494", PartsLogic.splitNote("Bosch 0986494"))
        assertEquals("TRW" to "GDB1550", PartsLogic.splitNote("TRW GDB1550, завтра"))
        assertEquals("" to "", PartsLogic.splitNote(""))
    }

    @Test fun ratingAndDistance() {
        assertEquals("цена совпала у 9 из 9 · отвечает за ~10 мин", PartsLogic.ratingText(ShopInfo(rated = 9, price_ok = 9, reply_min = 10)))
        assertEquals("", PartsLogic.ratingText(ShopInfo()))
        val d = PartsLogic.distanceKm(45.35, 28.84, ShopInfo(lat = 45.36, lon = 28.84))!!
        assertTrue(d in 1.0..1.2)
        assertNull(PartsLogic.distanceKm(null, 28.0, ShopInfo(lat = 1.0, lon = 1.0)))
    }

    @Test fun toRecord() {
        val a = PartAnswer(id = 1, status = "have", price = 1250.0, note = "Bosch 0986494", shop = ShopInfo(name = "Деталь"))
        val (r, p) = PartsLogic.toRecord("v1", "Колодки передние", a, 196_000, 1000L)
        assertEquals(RecordType.PARTS, r.type)
        assertEquals(1250.0, r.cost, 0.0)
        assertEquals("Деталь", r.place)
        assertEquals(r.id, p.recordId)
        assertEquals("Bosch", p.brand)
        assertEquals("0986494", p.partNumber)
    }
}
