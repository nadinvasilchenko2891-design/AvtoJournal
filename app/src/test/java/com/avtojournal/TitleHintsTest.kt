package com.avtojournal

import com.avtojournal.data.TitleHints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Подсказки названий: пусто — ничего; свои выше готовых; ищем по началу любого слова. */
class TitleHintsTest {
    private fun find(q: String, own: List<String> = emptyList(), type: String = "PARTS") = TitleHints.find(q, own, type)

    @Test
    fun nothingUntilTwoLetters() {
        assertEquals(emptyList<String>(), find("", listOf("Мойка")))
        assertEquals(emptyList<String>(), find("к"))
        assertEquals("нет похожего — нет списка", emptyList<String>(), find("щщщ"))
    }

    @Test
    fun byStartOfAnyWord() {
        assertEquals(listOf("Колодки передние", "Колодки задние", "Колодки ручника"), find("колод"))
        assertTrue(find("масл").containsAll(listOf("Масло моторное", "Фильтр масляный")))
        assertEquals(listOf("Фильтр салона"), find("фильтр сал"))
        assertEquals("ё и е — одно и то же", listOf("Щётки стеклоочистителя"), find("щетк"))
        assertEquals("середина слова не считается", emptyList<String>(), find("одки"))
        assertTrue(find("за", type = "SERVICE").size == TitleHints.MAX)
    }

    @Test
    fun ownFirst() {
        val own = listOf("Масло Motul 5W-40", "Фильтр масляный", "Фильтр масляный", "Коврики EVA")
        assertEquals("своё с начала, потом своё внутри, потом готовые", listOf("Масло Motul 5W-40", "Фильтр масляный", "Масло моторное"), find("масл", own).take(3))
        assertEquals("вписано целиком — себя не предлагаем", emptyList<String>(), find("Термостат"))
    }

    @Test
    fun readyListsAreClean() {
        for (t in listOf("PARTS", "SERVICE", "REPAIR", "DIAG", "TIRES", "WASH", "INSURANCE", "FINE", "OTHER")) {
            val l = TitleHints.of(t)
            assertTrue(t, l.isNotEmpty())
            assertEquals("повторы: $t", l.size, l.distinctBy { it.lowercase() }.size)
        }
    }
}
