package com.avtojournal

import com.avtojournal.data.PartSearch
import com.avtojournal.data.PartStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Поиск запчасти по артикулу. */
class Stage3LogicTest {
    @Test
    fun partSearch() {
        assertEquals("MANN W 712/95", PartSearch.query("Фильтр", "MANN", "W 712/95"))
        assertEquals("MAHLE Термостат", PartSearch.query("Термостат", "MAHLE", ""))
        val url = PartSearch.defaults[1].url("W 712/95")
        assertTrue(url.startsWith("https://www.google.com/search?q=W+712%2F95"))
        assertTrue(url.contains("exist.ua"))
        val list = listOf(PartStore("Мой", "https://x.ua/s?q={q}"))
        assertEquals(list, PartSearch.parse(PartSearch.format(list)))
    }
}
