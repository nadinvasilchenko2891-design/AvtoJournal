package com.avtojournal

import com.avtojournal.data.DAY_MS
import com.avtojournal.data.EntryKind
import com.avtojournal.data.GarageEntry
import com.avtojournal.data.GarageSnapshot
import com.avtojournal.data.OutKind
import com.avtojournal.data.StockItem
import com.avtojournal.data.StockLogic
import com.avtojournal.data.StockOut
import com.avtojournal.data.StockUse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** V34: «Мой гараж» — остатки и деньги без двойного счёта. */
class GarageTest {
    private val oil = StockItem(id = "oil", name = "Моторное масло 5W-30", price = 1500.0, quantity = 5.0, unit = "л", boughtAt = 100)
    private val pads = StockItem(id = "pads", name = "Колодки передние", price = 1450.0, boughtAt = 200, vehicleIds = "bmw,skoda")
    private fun use(item: StockItem, qty: Double?, date: Long, price: Double? = item.unitCost * (qty ?: 1.0)) =
        StockUse("p${item.id}$date", item.id, "r$date", "bmw", date, "ТО", qty, price)

    @Test
    fun partOfLiquid_restStays() {
        val g = GarageSnapshot(listOf(oil), uses = listOf(use(oil, 4.3, 300)))
        assertEquals(0.7, g.left(oil), 0.0)
        assertEquals(210.0, g.leftCost(oil), 0.001)
        assertEquals(listOf(oil), g.lying)
        assertTrue(GarageSnapshot(listOf(oil), uses = listOf(use(oil, 4.3, 300), use(oil, 0.7, 400))).lying.isEmpty())
    }

    @Test
    fun totalNotDoubled_whenInstalled() {
        val g0 = GarageSnapshot(listOf(pads))
        assertEquals(1450.0, g0.spent(0), 0.0)
        // поставили: у машины +1450 (внутри записи), гараж не меняется, а counted убирает второй счёт
        val g1 = g0.copy(uses = listOf(use(pads, 1.0, 300)))
        assertEquals(g0.spent(0), 1450.0 + g1.spent(0) - g1.counted(0), 0.001)
        // купили в одном месяце, поставили в другом: в месяце установки общая сумма не растёт
        assertEquals(0.0, 1450.0 + g1.spent(250) - g1.counted(250), 0.001)
        // цену в записи подняли вручную — лишнее посчитается честно, занизили — вычтем только записанное
        assertEquals(1450.0, g0.copy(uses = listOf(use(pads, 1.0, 300, 2000.0))).counted(0), 0.0)
        assertEquals(1000.0, g0.copy(uses = listOf(use(pads, 1.0, 300, 1000.0))).counted(0), 0.0)
    }

    @Test
    fun returnedSoldLost_andCosts() {
        val g = GarageSnapshot(
            listOf(oil, pads), listOf(StockOut(itemId = "pads", kind = OutKind.RETURNED, quantity = 1.0, amount = 1450.0, date = 300)),
            entries = listOf(GarageEntry(kind = EntryKind.COST, title = "Аренда", amount = 800.0, date = 300), GarageEntry(kind = EntryKind.BUY, title = "Щётки", amount = 5.0)),
        )
        assertEquals(1500.0 + 800.0, g.spent(0), 0.0)
        assertEquals(listOf(pads), g.gone)
        assertEquals(1, g.toBuy.size)
        val lost = GarageSnapshot(listOf(pads), listOf(StockOut(itemId = "pads", kind = OutKind.LOST, quantity = 1.0)))
        assertEquals(1450.0, lost.spent(0), 0.0)
        assertTrue(lost.lying.isEmpty())
    }

    @Test
    fun returnSoon_onlyWhatStillLies() {
        val t = 100 * DAY_MS
        val a = pads.copy(returnUntil = t + 5 * DAY_MS)
        assertEquals(a, GarageSnapshot(listOf(oil, a)).returnSoon(t))
        assertNull(GarageSnapshot(listOf(a), uses = listOf(use(a, null, 300))).returnSoon(t))
        assertNull(GarageSnapshot(listOf(pads.copy(returnUntil = t - DAY_MS))).returnSoon(t))
        assertNull(GarageSnapshot(listOf(pads.copy(returnUntil = t + 40 * DAY_MS))).returnSoon(t))
    }

    @Test
    fun matching_byWorkAndPlan() {
        val filter = StockItem(name = "Фильтр масляный")
        val list = listOf(oil, pads, filter)
        assertEquals(listOf(pads), StockLogic.matching(list, "Замена передних колодок", emptyList()))
        assertEquals(setOf(oil, filter), StockLogic.matching(list, "ТО", listOf("Моторное масло и фильтр")).toSet())
        assertEquals(setOf(oil, filter), StockLogic.matching(list, "Замена масла", emptyList()).toSet())
        assertEquals(1, StockLogic.matching(listOf(StockItem(name = "Свечи зажигания"), StockItem(name = "Антифриз G12")), "Замена свечей", emptyList()).size)
        assertTrue(StockLogic.matching(list, "Развал-схождение", emptyList()).isEmpty())
        assertTrue(StockLogic.matching(list, "", emptyList()).isEmpty())
    }

    @Test
    fun fits_andToPart() {
        assertTrue(oil.fits("любая")); assertTrue(pads.fits("bmw")); assertFalse(pads.fits("audi"))
        val p = StockLogic.toPart(oil, 4.3, "rec")
        assertEquals(1290.0, p.price!!, 0.0); assertEquals(4.3, p.quantity!!, 0.0); assertEquals("oil", p.stockId)
        assertEquals(1.0, StockLogic.suggestQty(pads.copy(quantity = 4.0), 4.0), 0.0)
        assertEquals(0.7, StockLogic.suggestQty(oil, 0.7), 0.0)
    }
}
