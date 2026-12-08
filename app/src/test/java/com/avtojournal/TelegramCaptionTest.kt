package com.avtojournal

import com.avtojournal.backup.BackupSummary
import com.avtojournal.backup.TelegramBackup
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramCaptionTest {
    private val t = 1796688000000L // 08.12.2026

    @Test
    fun captionWithWeek() {
        val c = TelegramBackup.caption(BackupSummary(2, 214, 86, 3, 1140.0), "₴", true, t)
        assertTrue(c, c.contains("копия от 08.12.2026"))
        assertTrue(c, c.contains("2 машины · 214 записей · фото: 86"))
        assertTrue(c, c.contains("За неделю: 3 записи, 1 140 ₴"))
        assertTrue(c.length < 1000)
    }

    @Test
    fun captionPluralsAndNoPhotos() {
        val c = TelegramBackup.caption(BackupSummary(1, 21, 0, 0, 0.0), "₴", false, t)
        assertTrue(c, c.contains("1 машина · 21 запись · без фото"))
        assertTrue(c, !c.contains("За неделю"))
        val c5 = TelegramBackup.caption(BackupSummary(5, 11, 0, 1, 50.0), "₴", false, t)
        assertTrue(c5, c5.contains("5 машин · 11 записей"))
        assertTrue(c5, c5.contains("За неделю: 1 запись"))
    }
}
