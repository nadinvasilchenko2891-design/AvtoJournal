package com.avtojournal

import com.avtojournal.data.CarRecord
import com.avtojournal.data.PhotoDate
import com.avtojournal.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Дата фото из галереи (V37). */
class PhotoDateTest {
    private val zone = ZoneId.of("Europe/Kiev")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2026, 12, 28, 1, 26)

    @Test
    fun parse_takesWallClock() {
        assertEquals(at(2026, 12, 21, 18, 40), PhotoDate.parse("2026:12:21 18:40:00", now, zone))
        assertEquals(at(2026, 12, 21, 18, 40), PhotoDate.parse("2026:12:21 18:40:00\u0000", now, zone))
    }

    @Test
    fun parse_rejectsEmptyBrokenAndFuture() {
        listOf(null, "", "    :  :     :  :  ", "0000:00:00 00:00:00", "1980:01:01 00:00:00", "2027:01:01 00:00:00", "21.12.2026")
            .forEach { assertNull("$it", PhotoDate.parse(it, now, zone)) }
    }

    @Test
    fun freshPhotoKeepsMileage() {
        assertFalse(PhotoDate.isOld(now - 5 * 3_600_000L, now))
        assertTrue(PhotoDate.isOld(at(2026, 12, 21, 18, 40), now))
        assertFalse(PhotoDate.isElsewhere(now - 10 * 60_000L, now))
        assertTrue(PhotoDate.isElsewhere(now - 5 * 3_600_000L, now))
    }

    @Test
    fun odometerBefore_ignoresLaterRecords() {
        fun r(d: Int, odo: Int?) = CarRecord(id = "r$d", vehicleId = "v", type = RecordType.FUEL, title = "", date = at(2026, 12, d, 12, 0), odometer = odo)
        val list = listOf(r(27, 203_000), r(20, 202_100), r(21, null), r(10, 201_500))
        assertEquals(202_100, PhotoDate.odometerBefore(list, at(2026, 12, 21, 18, 40)))
        assertEquals(0, PhotoDate.odometerBefore(list, at(2026, 12, 1, 0, 0)))
    }
}
