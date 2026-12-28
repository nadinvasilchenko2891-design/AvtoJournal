package com.avtojournal

import com.avtojournal.data.Purchase
import com.avtojournal.data.Purchase.Simple
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** V39: какие старые покупки открываются простой формой, а какие — подробной, чтобы ничего не потерять. */
class PurchaseTest {
    @Test
    fun simple_whenNothingIsLost() {
        assertEquals("без запчасти", Simple("Щётки", "", "АТЛ"), Purchase.simple("Щётки", "АТЛ", 0.0, null))
        assertEquals("название не вписали", Simple("", "", ""), Purchase.simple("Запчасти", "", 0.0, null))
        assertEquals("название один раз", Simple("Термостат", "MAHLE", "Автомир"), Purchase.simple("Термостат", "", 0.0, "термостат ", "MAHLE", "Автомир"))
        assertEquals("фирма вместо названия", Simple("Термостат", "MAHLE", "Автомир"), Purchase.simple("Термостат", "Автомир", 0.0, "MAHLE", "", "автомир"))
        assertEquals("фирма дважды", Simple("Термостат", "MAHLE", ""), Purchase.simple("Термостат", "", 0.0, "Mahle", "MAHLE").let { it?.copy(brand = it.brand.uppercase()) })
        assertEquals("название есть только у запчасти", Simple("Фильтр", "MANN", ""), Purchase.simple("Запчасти", "", 0.0, "Фильтр", "MANN"))
    }

    /** V40: название покупки из деталей и общий магазин. */
    @Test
    fun list_titleAndShop() {
        val n = listOf("Фильтр масляный", " Масло 5W-30", "ABS датчик", "Свечи", "Лампа")
        assertEquals("Фильтр масляный", Purchase.title(n.take(1)))
        assertEquals("Фильтр масляный, масло 5W-30, ABS датчик и ещё 2", Purchase.title(n))
        assertTrue(Purchase.isAuto("Запчасти", n)); assertTrue(Purchase.isAuto(Purchase.title(n), n))
        assertFalse("своё название не трогаем", Purchase.isAuto("Всё для ТО", n))
        assertEquals("Автомир", Purchase.commonShop("", listOf("", "Автомир", "автомир ")))
        assertEquals("", Purchase.commonShop("", listOf("")))
        assertNull("магазины разные", Purchase.commonShop("АТЛ", listOf("Автомир")))
    }

    @Test
    fun full_whenSomethingWouldBeLost() {
        assertNull("есть работа", Purchase.simple("Термостат", "", 500.0, "Термостат"))
        assertNull("два разных названия", Purchase.simple("Всё для ТО", "", 0.0, "Фильтр масляный"))
        assertNull("два названия, фирма известна", Purchase.simple("Термостат", "", 0.0, "Wahler", "MAHLE"))
        assertNull("два разных магазина", Purchase.simple("Свечи", "АТЛ", 0.0, "Свечи", "NGK", "Автомир"))
    }
}
