package com.avtojournal

import com.avtojournal.data.Booking
import com.avtojournal.data.BookingMaster
import com.avtojournal.data.Complaint
import com.avtojournal.data.DoneInfo
import com.avtojournal.data.DoneLine
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.MastersLogic
import com.avtojournal.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MastersDoneTest {
    private val master = BookingMaster(id = 1, name = "Сергей · СТО Мотор")

    private fun done(id: Long = 7) = Booking(
        id = id, master = master, items = listOf("Стук справа", "Замена масла"), state = "done",
        done = DoneInfo(ticked = listOf("Стук справа", "Замена масла"),
            lines = listOf(DoneLine("стойка стабилизатора", 650.0), DoneLine("масло 5W30", 1200.0), DoneLine("работа", 1600.0)),
            total = 3450.0, odometer = 196742),
    )

    @Test fun recordFromDone() {
        val complaints = listOf(Complaint(id = "c1", vehicleId = "v", text = "Стук справа"), Complaint(id = "c2", vehicleId = "v", text = "Скрип"))
        val maint = listOf(MaintenanceItem(id = "m1", vehicleId = "v", title = "Замена масла"))
        val (rec, closed, key) = MastersLogic.toRecord(done(), "v", complaints, maint, 1000L)
        assertEquals("стойка стабилизатора, масло 5W30", rec.title)
        assertEquals(3450.0, rec.cost, 0.01)
        assertEquals(1600.0, rec.laborCost!!, 0.01)
        assertEquals(196742, rec.odometer)
        assertEquals(setOf("c1"), closed)
        assertEquals("m1", rec.doneItemIds)
        assertEquals(RecordType.REPAIR, rec.type)
        assertTrue(rec.notes.startsWith("✓ Подтверждено мастером"))
        assertEquals("booking:7", key)
    }

    @Test fun onlyNotImported() {
        val list = listOf(done(1), done(2), done(3).copy(state = "confirmed", done = null))
        assertEquals(listOf(2L), MastersLogic.toImport(list, setOf("booking:1")).map { it.id })
    }
}
