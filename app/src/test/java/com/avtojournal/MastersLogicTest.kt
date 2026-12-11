package com.avtojournal

import com.avtojournal.data.CarInfo
import com.avtojournal.data.Health
import com.avtojournal.data.MasterDay
import com.avtojournal.data.MastersLogic
import org.junit.Assert.assertEquals
import org.junit.Test

class MastersLogicTest {
    @Test fun suggestions() {
        val s = MastersLogic.suggestions(listOf("Стук справа"), listOf("Антифриз"), listOf("Масло"))
        assertEquals(listOf("Стук справа", "Антифриз", "Масло"), s.map { it.first })
        assertEquals("по регламенту — просрочено", s[1].second)
    }

    @Test fun days() {
        val d = listOf(MasterDay("2026-12-12", "сб", state = "off"), MasterDay("2026-12-14", "пн", state = "open"), MasterDay("2026-12-18", "пт", state = "request"))
        assertEquals(listOf("2026-12-14", "2026-12-18"), MastersLogic.pickDays(d).map { it.date })
        assertEquals(Health.OK, MastersLogic.stateColor("confirmed"))
        assertEquals(Health.SOON, MastersLogic.stateColor("proposed"))
    }

    @Test fun car() {
        val m = MastersLogic.carMap(CarInfo(brand = "Skoda", model = "Octavia", year = "2016"), 196700)
        assertEquals("196700 км", m["odometer"])
        assertEquals("Skoda", m["brand"])
    }
}
