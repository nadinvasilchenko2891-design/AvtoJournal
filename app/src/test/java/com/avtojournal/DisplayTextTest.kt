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

    @Test fun overdueText() {
        assertEquals("на 3\u00A0654\u00A0км", HomeLogic.overdueText(-3654, null, "км"))
        assertEquals("на 380\u00A0км", HomeLogic.overdueText(-380, 20, "км"))
        // пробег ещё есть, а срок вышел — показываем дни
        assertEquals("на 55\u00A0дн.", HomeLogic.overdueText(1200, -55, "км"))
        assertEquals("пора", HomeLogic.overdueText(0, null, "км"))
    }

    @Test fun intervalText() {
        assertEquals("раз в 15\u00A0000\u00A0км или год", HomeLogic.intervalText(15000, 12, "км"))
        assertEquals("раз в 2\u00A0года", HomeLogic.intervalText(null, 24, "км"))
        assertEquals("раз в 120\u00A0000\u00A0км или 5\u00A0лет", HomeLogic.intervalText(120000, 60, "км"))
        assertEquals("раз в 18\u00A0мес.", HomeLogic.intervalText(null, 18, "км"))
        assertEquals("", HomeLogic.intervalText(null, null, "км"))
    }

    @Test fun dueShort() {
        val f = { _: Long -> "21.03.2027" }
        assertEquals("через ~3\u00A0969\u00A0км" to "или до 21.03.2027", HomeLogic.dueShort(3969, 100, 1L, true, "км", f))
        assertEquals("до 21.03.2027" to "или ~3\u00A0969\u00A0км", HomeLogic.dueShort(3969, 84, 1L, true, "км", f))
        assertEquals("через 12 дней" to null, HomeLogic.dueShort(null, 12, 1L, false, "км", f))
        assertEquals("на 380\u00A0км" to null, HomeLogic.dueShort(-380, 100, 1L, true, "км", f))
        assertEquals("на 380\u00A0км" to "и на 5\u00A0дн.", HomeLogic.dueShort(-380, -5, 1L, true, "км", f))
        assertEquals("на 5\u00A0дн." to null, HomeLogic.dueShort(900, -5, 1L, true, "км", f))
        assertEquals("пора" to null, HomeLogic.dueShort(0, null, null, true, "км", f))
    }

    @Test fun docLeft() {
        assertEquals("ещё 5 дн.", HomeLogic.docLeft(5))
        assertEquals("завтра", HomeLogic.docLeft(1))
        assertEquals("сегодня", HomeLogic.docLeft(0))
    }

    @Test fun listMoneyAndNumbers() {
        assertEquals("", com.avtojournal.ui.Fmt.moneyShort(0.0, "₴"))
        assertEquals("340 lei", com.avtojournal.ui.Fmt.moneyShort(340.39, "lei"))
        assertEquals("4,50 ₴", com.avtojournal.ui.Fmt.moneyShort(4.5, "₴"))
        assertEquals("Rovinieta, 7\u00A0дней", com.avtojournal.ui.glueNumbers("Rovinieta, 7 дней"))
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

    @Test
    fun docHeadline_typeBigCompanySmall() {
        assertEquals("ОСАГО" to "Арсенал Страхование", HomeLogic.docHeadline("Страховка (ОСАГО)", "Арсенал Страхование"))
        assertEquals("Зелёная карта" to null, HomeLogic.docHeadline("Зелёная карта", ""))
        assertEquals("ОСАГО" to null, HomeLogic.docHeadline("Страховка (ОСАГО)", "Страховка (ОСАГО)"))
        assertEquals("Огнетушитель" to null, HomeLogic.docHeadline("Другое", "Огнетушитель"))
        assertEquals("Другое" to null, HomeLogic.docHeadline("Другое", ""))
    }
}
