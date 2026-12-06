package com.avtojournal

import com.avtojournal.data.CarRecord
import com.avtojournal.data.DueStatus
import com.avtojournal.data.ErrorCodes
import com.avtojournal.data.Installed
import com.avtojournal.data.KitPart
import com.avtojournal.data.Kits
import com.avtojournal.data.Maintenance
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.Part
import com.avtojournal.data.PartWithRecord
import com.avtojournal.data.Passport
import com.avtojournal.data.PassportField
import com.avtojournal.data.Period
import com.avtojournal.data.Place
import com.avtojournal.data.PlaceKind
import com.avtojournal.data.PlaceStats
import com.avtojournal.data.Places
import com.avtojournal.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Проверки логики версии 3: коды ошибок, места, «стоит сейчас», наборы, разовые пункты. */
class V3LogicTest {
    private val day = 24L * 3600 * 1000

    @Test
    fun errorCodes_genericVsManufacturer() {
        assertTrue(ErrorCodes.isGeneric("P0128"))
        assertTrue(ErrorCodes.isGeneric("p 0128"))
        assertTrue(ErrorCodes.isGeneric("P2263"))
        assertTrue(ErrorCodes.isGeneric("P3400"))
        assertTrue(ErrorCodes.isGeneric("U0100"))
        assertFalse(ErrorCodes.isGeneric("P1128"))
        assertFalse(ErrorCodes.isGeneric("P3001"))
        assertFalse(ErrorCodes.isGeneric("B1000"))
        assertFalse(ErrorCodes.isGeneric("16502"))
        assertEquals("VAG", ErrorCodes.kindTitle("16 502"))
        assertEquals("общий", ErrorCodes.kindTitle("P0420"))
        assertEquals("марки", ErrorCodes.kindTitle("P1570"))
        assertEquals("", ErrorCodes.descriptionOwner("P0128", "car1"))
        assertEquals("car1", ErrorCodes.descriptionOwner("P1128", "car1"))
    }

    @Test
    fun places_similarAndDuplicates() {
        assertTrue(Places.similar("Болградская СТО", "болградская сто"))
        assertTrue(Places.similar("Болградская СТО баптисты", "Болградская СТО"))
        assertTrue(Places.similar("Автомагазин Болград", "Автомагазин Болгард"))
        assertFalse(Places.similar("WOG", "OKKO"))
        val list = listOf(
            Place(id = "1", name = "Болградская СТО", kind = PlaceKind.SERVICE),
            Place(id = "2", name = "болградская сто", kind = PlaceKind.SERVICE),
            Place(id = "3", name = "WOG Измаил", kind = PlaceKind.FUEL),
        )
        val d = Places.duplicates(list)
        assertEquals(1, d.size)
        assertEquals(setOf("1", "2"), d[0].map { it.id }.toSet())
        assertEquals(PlaceKind.FUEL, Places.kindFor(RecordType.FUEL))
        assertEquals(PlaceKind.SHOP, Places.kindFor(RecordType.PARTS))
        assertEquals(PlaceKind.SERVICE, Places.kindFor(RecordType.DIAG))
    }

    private fun pw(id: String, name: String, brand: String, date: Long, warranty: Long? = null, shop: String = "") =
        PartWithRecord(Part(id = id, recordId = "r$id", name = name, brand = brand, warrantyUntil = warranty, shop = shop), date, null, "")

    @Test
    fun installed_currentAndPrevious() {
        val parts = listOf(
            pw("1", "Моторное масло", "Castrol 5W-30", 1000),
            pw("2", "моторное  масло", "Motul 5W-40", 5000),
            pw("3", "Масляный фильтр", "MANN", 5000),
        )
        val inst = Installed.compute(parts)
        assertEquals(2, inst.size)
        val oil = inst.first { it.current.part.id == "2" }
        assertEquals("Castrol 5W-30", oil.previous!!.part.brand)
        assertNull(inst.first { it.current.part.id == "3" }.previous)
    }

    @Test
    fun installed_warranty() {
        val parts = listOf(pw("1", "Термостат", "MAHLE", 10 * day, warranty = 400 * day, shop = "Автомагазин"))
        assertNotNull(Installed.underWarranty(parts, "термостат", 100 * day))
        assertNull(Installed.underWarranty(parts, "термостат", 500 * day))
        assertNull(Installed.underWarranty(parts, "Помпа", 100 * day))
    }

    @Test
    fun passportAndKits_roundTrip() {
        val f = listOf(PassportField("Масло", "4,3 л"), PassportField("Пусто", ""))
        val decoded = Passport.decode(Passport.encode(f))
        assertEquals(listOf(PassportField("Масло", "4,3 л")), decoded)
        assertEquals("", Passport.encode(emptyList()))
        assertTrue(Passport.decode("мусор").isEmpty())

        val kit = listOf(KitPart("Фильтр", "MANN", "W712", 1.0, 350.0, "Autodoc"))
        assertEquals(kit, Kits.decode(Kits.encode(kit)))
        val p = Kits.toPart(kit[0], "rec")
        assertEquals("rec", p.recordId)
        assertEquals("W712", p.partNumber)
    }

    @Test
    fun oneTimeItem_dueAndDone() {
        val now = 1_000 * day
        val item = MaintenanceItem(vehicleId = "v", title = "Щётки", oneTime = true, dueDate = now + 2 * day, notifyDays = 3)
        assertEquals(DueStatus.SOON, Maintenance.due(item, 0, now).status)
        assertEquals(DueStatus.OK, Maintenance.due(item.copy(dueDate = now + 30 * day), 0, now).status)
        assertEquals(DueStatus.OVERDUE, Maintenance.due(item.copy(dueDate = null, dueOdometer = 1000), 1200, now).status)
        assertEquals(DueStatus.DONE, Maintenance.due(item.copy(done = true), 0, now).status)
    }

    @Test
    fun period_andPlaceStats() {
        val now = System.currentTimeMillis()
        assertTrue(Period.ALL.contains(0))
        assertTrue(Period.YEAR.contains(now))
        assertFalse(Period.MONTH.contains(now - 400 * day))

        val recs = listOf(
            CarRecord(vehicleId = "v", type = RecordType.REPAIR, title = "", date = now, cost = 1000.0, place = "СТО-1"),
            CarRecord(vehicleId = "v", type = RecordType.REPAIR, title = "", date = now, cost = 500.0, place = "СТО-1"),
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = now, cost = 1000.0, liters = 40.0, place = "WOG"),
            CarRecord(vehicleId = "v", type = RecordType.FUEL, title = "", date = now, cost = 1100.0, liters = 40.0, place = "OKKO"),
        )
        val spend = PlaceStats.spend(recs)
        assertEquals(1, spend.size)
        assertEquals(1500.0, spend[0].total, 0.01)
        val fuel = PlaceStats.fuel(recs)
        assertEquals("WOG", fuel.first().name)
        assertEquals(25.0, fuel.first().avgPrice, 0.01)
    }
}
