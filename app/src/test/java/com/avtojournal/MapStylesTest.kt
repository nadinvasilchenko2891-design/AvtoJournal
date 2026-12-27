package com.avtojournal

import com.avtojournal.data.DAY_MS
import com.avtojournal.data.MapStyles
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Карта без интернета: сохранённое описание, пустой фон, чужая страница вместо карты. */
class MapStylesTest {
    private val dir: File = Files.createTempDirectory("styles").toFile()

    @After fun clean() { dir.deleteRecursively() }

    @Test fun valid_onlyRealStyle() {
        assertTrue(MapStyles.valid(MapStyles.blank(false)))
        assertTrue(MapStyles.valid(MapStyles.blank(true)))
        assertFalse(MapStyles.valid("<html>Войдите в Wi-Fi</html>"))
        assertFalse(MapStyles.valid("""{"version":8,"sources":{},"layers":[]}"""))
        assertFalse(MapStyles.valid(""))
    }

    @Test fun saved_perTheme_andBrokenIgnored() {
        val s = MapStyles(dir)
        assertNull(s.saved(false)); assertTrue(s.isOld(false))
        File(dir, "style_light.json").writeText(MapStyles.blank(false))
        assertEquals(MapStyles.blank(false), s.saved(false)); assertNull(s.saved(true))
        assertFalse(s.isOld(false)); assertTrue(s.isOld(false, System.currentTimeMillis() + 2 * DAY_MS))
        File(dir, "style_dark.json").writeText("{\"version\":8,")
        assertNull(s.saved(true))
        s.clear(); assertNull(s.saved(false))
    }
}
