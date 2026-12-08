package com.avtojournal

import com.avtojournal.data.CarDocument
import com.avtojournal.data.DAY_MS
import com.avtojournal.data.Health
import com.avtojournal.data.HomeLogic
import com.avtojournal.data.MaintenanceItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLogicTest {
    private val t = 1_796_688_000_000L

    @Test
    fun healthLevels() {
        val oil = MaintenanceItem(vehicleId = "v", title = "Замена масла", intervalKm = 10_000, lastDoneOdometer = 200_000, lastDoneDate = t - 30 * DAY_MS)
        val ok = HomeLogic.health(listOf(oil), emptyList(), 203_000, true, "км", t)
        assertEquals(Health.OK, ok.level)
        assertEquals(1, ok.ok)
        assertEquals("Замена масла — через 7 000 км", ok.nextUp)

        val overdue = HomeLogic.health(listOf(oil), emptyList(), 211_000, true, "км", t)
        assertEquals(Health.OVERDUE, overdue.level)
        assertEquals(1, overdue.overdue)

        val soon = HomeLogic.health(listOf(oil), emptyList(), 209_700, true, "км", t)
        assertEquals(Health.SOON, soon.level)

        assertEquals(Health.EMPTY, HomeLogic.health(emptyList(), emptyList(), 0, false, "км", t).level)
    }

    @Test
    fun documentsTile() {
        assertEquals(Health.EMPTY, HomeLogic.documents(emptyList(), t).level)
        val ins = CarDocument(vehicleId = "v", type = "Страховка", expiryDate = t + 200 * DAY_MS)
        val ok = HomeLogic.documents(listOf(ins), t)
        assertEquals(Health.OK, ok.level)
        assertTrue(ok.sub, ok.sub.startsWith("Страховка до "))
        val ext = CarDocument(vehicleId = "v", type = "Огнетушитель", expiryDate = t - DAY_MS)
        assertEquals(Health.OVERDUE, HomeLogic.documents(listOf(ins, ext), t).level)
        val soon = CarDocument(vehicleId = "v", type = "Техосмотр", expiryDate = t + 5 * DAY_MS, notifyDays = 14)
        val s = HomeLogic.documents(listOf(ins, soon), t)
        assertEquals(Health.SOON, s.level)
        assertEquals("Техосмотр — через 5 дней", s.sub)
        // документ «истёк» — тоже просрочка в общем статусе
        assertEquals(Health.OVERDUE, HomeLogic.health(emptyList(), listOf(ext), 0, true, "км", t).level)
    }

    @Test
    fun changeAndDays() {
        assertEquals(-12, HomeLogic.changePct(880.0, 1000.0))
        assertEquals(null, HomeLogic.changePct(100.0, null))
        assertEquals(null, HomeLogic.changePct(0.0, 500.0)) // трат нет — не пишем «↓100%»
        // км в месяц — только если данных хватает на полтора месяца
        assertEquals(null, HomeLogic.kmPerMonth(280.0, t - 10 * DAY_MS, t))
        assertEquals(1200, HomeLogic.kmPerMonth(40.0, t - 90 * DAY_MS, t))
        assertTrue(HomeLogic.health(emptyList(), emptyList(), 0, true, "км", t).planEmpty)
        assertEquals("1 день", HomeLogic.daysText(1))
        assertEquals("3 дня", HomeLogic.daysText(3))
        assertEquals("11 дней", HomeLogic.daysText(11))
    }
}
