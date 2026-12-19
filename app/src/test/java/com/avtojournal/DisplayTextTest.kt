package com.avtojournal

import com.avtojournal.data.HomeLogic
import com.avtojournal.data.PartUnits
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class DisplayTextTest {
    @Test fun inDays() {
        assertEquals("сегодня", HomeLogic.inDays(0))
        assertEquals("завтра", HomeLogic.inDays(1))
        assertEquals("через 5 дней", HomeLogic.inDays(5))
        assertEquals("через 21 день", HomeLogic.inDays(21))
    }

    @Test fun shortDays() {
        assertEquals("сегодня", HomeLogic.shortDays(0))
        assertEquals("завтра", HomeLogic.shortDays(1))
        assertEquals("70 дн.", HomeLogic.shortDays(70))
        val y2051 = Calendar.getInstance().apply { set(2051, 4, 12) }.timeInMillis
        assertEquals("до 2051", HomeLogic.shortDays(8909, y2051))
        // без даты — числом, но с разрядами
        assertEquals("8 909 дн.", HomeLogic.shortDays(8909))
    }

    @Test fun partUnits() {
        assertEquals("л", PartUnits.of("Моторное масло"))
        assertEquals("л", PartUnits.of("Антифриз G12"))
        assertEquals("л", PartUnits.of("Тормозная жидкость DOT4"))
        assertEquals("шт.", PartUnits.of("Масляный фильтр"))
        assertEquals("шт.", PartUnits.of("Фильтр масляный"))
        assertEquals("шт.", PartUnits.of("Сальник КПП"))
        assertEquals("шт.", PartUnits.of("Термостат"))
        assertEquals("шт.", PartUnits.of("Ремень поликлиновой"))
    }
}
