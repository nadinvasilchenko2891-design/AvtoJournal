package com.avtojournal

import com.avtojournal.data.DAY_MS
import com.avtojournal.data.MapCities
import com.avtojournal.data.MapTiles
import com.avtojournal.data.OfflineMaps
import com.avtojournal.data.SavedCity
import com.avtojournal.data.Tile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/** V36: скачать город. */
class OfflineMapsTest {
    @Test fun plan_izmail_fitsSiteLimit() {
        val p = MapTiles.plan(45.352, 28.837, 30.0)
        // замер 27.12.2026 на настоящем сайте: 1808 кусочков, 10,3 МБ
        assertTrue("${p.size}", p.size in 1750..1870)
        assertEquals(p.size, p.toSet().size)
        assertEquals(Tile(0, 0, 0), p.first())
        // подробный масштаб — от центра: первый из них содержит центр Измаила
        assertEquals(Tile(14, 9504, 5871), p.first { it.z == 14 })
        assertTrue(p.zipWithNext().all { (a, b) -> a.z <= b.z })
    }

    @Test fun parseTile_anyVersion() {
        assertEquals(Tile(14, 9504, 5881), OfflineMaps.parseTile("/planet/20261220_080001_pt/14/9504/5881.pbf"))
        assertEquals(Tile(3, 4, 2), OfflineMaps.parseTile("/planet/другая/3/4/2.pbf"))
        assertNull(OfflineMaps.parseTile("/planet")); assertNull(OfflineMaps.parseTile("/natural_earth/ne2sr/3/4/2.png"))
    }

    @Test fun template_andUnzip() {
        val json = """{"tiles":["https://x/planet/v1/{z}/{x}/{y}.pbf"],"maxzoom":14}"""
        assertEquals("https://x/planet/v1/{z}/{x}/{y}.pbf", OfflineMaps.tileTemplate(json))
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(json.toByteArray()) } }.toByteArray()
        assertEquals(json, String(OfflineMaps.unzip(gz))); assertEquals("abc", String(OfflineMaps.unzip("abc".toByteArray())))
    }

    @Test fun cities_nearAndSearch() {
        assertTrue(MapCities.all.size > 90); assertEquals(MapCities.all.size, MapCities.all.map { it.name }.toSet().size)
        assertTrue(MapCities.all.all { it.lat in 42.0..53.0 && it.lon in 14.0..38.0 })
        assertEquals("Измаил", MapCities.near(45.36, 28.80).name)
        assertEquals("Место на карте", MapCities.near(44.0, 33.0).name)
        assertEquals(listOf("Белгород-Днестровский"), MapCities.search("днестр", 45.35, 28.84).map { it.name })
        assertEquals("Измаил", MapCities.search("Ізма", 0.0, 0.0).single().name)
        assertEquals("Измаил", MapCities.search("", 45.35, 28.84).first().name)
    }

    @Test fun covers_andOld() {
        val c = SavedCity("i", "Измаил", 45.352, 28.837, 30.0, 1000L, 11_000_000, true)
        assertTrue(c.covers(45.45, 28.9)); assertFalse(c.covers(46.48, 30.72)); assertFalse(c.copy(done = false).covers(45.352, 28.837))
        assertFalse(c.isOld(1000L + 89 * DAY_MS)); assertTrue(c.isOld(1000L + 91 * DAY_MS))
    }
}
