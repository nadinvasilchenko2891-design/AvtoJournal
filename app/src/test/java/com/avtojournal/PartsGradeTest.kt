package com.avtojournal

import com.avtojournal.data.PartAnswer
import com.avtojournal.data.PartsLogic
import com.avtojournal.data.ShopInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartsGradeTest {
    private fun a(id: Long, shop: Long, price: Double, note: String) = PartAnswer(id = id, status = "have", price = price, note = note, shop_id = shop, shop = ShopInfo(name = "S$shop"))

    @Test fun original() {
        assertTrue(PartsLogic.isOriginal("VAG 5Q0698151"))
        assertTrue(PartsLogic.isOriginal("5Q0 698 151"))
        assertTrue(PartsLogic.isOriginal("оригинал"))
        assertFalse(PartsLogic.isOriginal("Bosch 0 986 494 550 Колодки VW / Skoda"))
        assertFalse(PartsLogic.isOriginal("TRW GDB1550"))
    }

    @Test fun gradesAndGroups() {
        val list = listOf(a(1, 1, 1100.0, "TRW GDB1550"), a(2, 1, 780.0, "Fremax FBP-1527"), a(3, 1, 2350.0, "VAG 5Q0698151"), a(4, 2, 1250.0, "Bosch 0986494550"))
        val g = PartsLogic.grades(list.filter { it.shop_id == 1L })
        assertEquals(PartsLogic.Grade.ECO, g[2])
        assertEquals(PartsLogic.Grade.MID, g[1])
        assertEquals(PartsLogic.Grade.ORIG, g[3])
        val groups = PartsLogic.byShop(list)
        assertEquals(listOf(2L, 1L, 3L), groups[0].map { it.id })   // магазин с самой низкой ценой первым
        assertEquals(listOf(4L), groups[1].map { it.id })
        assertTrue(PartsLogic.grades(listOf(list[3])).isEmpty())
    }
}
