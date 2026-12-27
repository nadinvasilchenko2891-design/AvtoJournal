package com.avtojournal

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.avtojournal.data.MapStore
import com.avtojournal.data.MapTiles
import com.avtojournal.data.SavedCity
import com.avtojournal.data.Tile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** V36: удалили один город — кусочки, нужные соседнему, на месте. */
@RunWith(AndroidJUnit4::class)
class OfflineStoreTest {
    @Test
    fun deleteCity_keepsNeighbourTiles() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val f = File(ctx.cacheDir, "store_test/tiles.db").apply { parentFile!!.deleteRecursively() }
        val s = MapStore(ctx, f)
        val a = SavedCity("a", "Измаил", 45.352, 28.837, 2.0, 1, 10, true)
        val b = SavedCity("b", "Одесса", 46.482, 30.723, 2.0, 2, 20, true)
        listOf(a, b).forEach { c -> s.putCity(c); MapTiles.plan(c.lat, c.lon, c.radiusKm).forEach { s.putTile(it, "v1", byteArrayOf(1, 2, 3)) } }
        assertEquals(listOf(a, b), s.cities())
        assertEquals(3, s.sizeIfSame(Tile(0, 0, 0), "v1")); assertNull(s.sizeIfSame(Tile(0, 0, 0), "v2"))
        s.deleteCity("a")
        assertEquals(listOf(b), s.cities())
        assertArrayEquals(byteArrayOf(1, 2, 3), s.tile(Tile(0, 0, 0)))
        MapTiles.plan(b.lat, b.lon, b.radiusKm).forEach { assertNotNull(s.tile(it)) }
        assertNull(s.tile(Tile(14, 9504, 5871)))
        s.putAsset("/fonts/x", byteArrayOf(9)); assertArrayEquals(byteArrayOf(9), s.asset("/fonts/x"))
        s.close(); f.parentFile!!.deleteRecursively()
    }
}
