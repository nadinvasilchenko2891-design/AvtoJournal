package com.avtojournal

import com.avtojournal.data.NavSlots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavSlotsTest {
    @Test fun currentSlotsUnchanged() {
        assertEquals(listOf("HOME", "PASSPORT", "STATS", "MENU"), NavSlots.migrate(listOf("HOME", "PASSPORT", "STATS", "MENU")))
    }

    @Test fun oldSectionsMoveToNewKeepingPlace() {
        assertEquals(listOf("HOME", "PASSPORT", "MAINTENANCE", "MENU"), NavSlots.migrate(listOf("HOME", "TIRES", "MAINTENANCE", "MENU")))
        assertEquals(listOf("SITUATIONS", "JOURNAL", "STATS", "MENU"), NavSlots.migrate(listOf("BORDER", "JOURNAL", "MONTH", "MENU")))
    }

    @Test fun twoOldIntoOneNewFillsFreeSection() {
        // Шины и Запчасти обе стали Паспортом — вторая ячейка получает свободный раздел по умолчанию
        assertEquals(listOf("PASSPORT", "HOME", "JOURNAL", "MENU"), NavSlots.migrate(listOf("TIRES", "PARTS", "JOURNAL", "MENU")))
    }

    @Test fun brokenSettingsGiveDefault() {
        assertEquals(NavSlots.DEFAULT, NavSlots.migrate(listOf("HOME", "XYZ", "JOURNAL", "MENU")))
        assertEquals(NavSlots.DEFAULT, NavSlots.migrate(listOf("HOME")))
        assertEquals(NavSlots.DEFAULT, NavSlots.migrate(emptyList()))
    }

    @Test fun startPageFromOldSlot() {
        val old = listOf("HOME", "TIRES", "MONTH", "MENU")
        assertEquals("TIRES", NavSlots.startPage(old, "PASSPORT"))
        assertEquals("MONTH", NavSlots.startPage(old, "STATS"))
        assertNull(NavSlots.startPage(old, "SITUATIONS"))
    }
}
