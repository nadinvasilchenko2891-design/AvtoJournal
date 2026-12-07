package com.avtojournal

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.avtojournal.backup.BackupManager
import com.avtojournal.backup.ImportMode
import com.avtojournal.data.AppDatabase
import com.avtojournal.data.AttachmentStorage
import com.avtojournal.data.HistoryCheck
import com.avtojournal.data.Passport
import com.avtojournal.data.PhotoStorage
import com.avtojournal.data.RecordType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Демо-база (tools/demo/gen_demo.py) открывается приложением целиком: записи, фото, файлы, документы. */
@RunWith(AndroidJUnit4::class)
class DemoImportTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val testCtx = InstrumentationRegistry.getInstrumentation().context

    @Test
    fun demoBackup_importsEverything() = runBlocking {
        val photos = PhotoStorage(ctx, "photos_demo_test")
        val files = AttachmentStorage(ctx, "files_demo_test")
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()

        val res = testCtx.assets.open("AvtoJournal_demo.zip").use {
            BackupManager(ctx, db, photos, files).import(it, ImportMode.MERGE)
        }
        assertEquals(1, res.vehicles)

        val v = db.vehicleDao().getAll().single()
        assertEquals("Демо · Октавия", v.name)
        assertEquals(50.0, v.tankVolume!!, 0.01)
        assertTrue("характеристики", Passport.decode(v.passportJson).size >= 8)
        assertTrue("фото машины на месте", photos.file(v.photoFile!!).exists())

        val records = db.recordDao().getAll()
        assertEquals(66, records.size)
        // есть каждый вид записи, кроме «Прочего»-заглушек
        val types = records.map { it.type }.toSet()
        listOf(
            RecordType.FUEL, RecordType.SERVICE, RecordType.REPAIR, RecordType.DIAG, RecordType.PARTS, RecordType.TIRES,
            RecordType.WASH, RecordType.INSURANCE, RecordType.FINE, RecordType.OIL, RecordType.INSPECTION, RecordType.ACCIDENT,
            RecordType.OTHER,
        ).forEach { assertTrue("нет типа $it", it in types) }
        assertTrue("заправки в леях", records.any { it.currency == "RON" && it.amountOriginal != null })

        val ph = db.photoDao().getAll()
        assertEquals(24, ph.size)
        assertTrue("все фото записей скопированы", ph.all { photos.file(it.fileName).exists() })
        val att = db.attachmentDao().getAll()
        assertEquals(4, att.size)
        assertTrue("все файлы скопированы", att.all { files.file(it.fileName).exists() })

        assertEquals(16, db.partDao().getAll().size)
        assertEquals(11, db.maintenanceDao().getAll().size)
        assertEquals(5, db.documentDao().getAll().size)
        assertEquals(3, db.documentPhotoDao().getAll().size)
        assertEquals(2, db.tireDao().getAll().size)
        assertEquals(9, db.placeDao().getAll().size)
        assertEquals(2, db.codeDao().getAll().size)
        assertEquals(3, db.complaintDao().getAll().size)

        // пробег по записям не «скручивается»
        assertTrue(HistoryCheck.odometerDrops(records).isEmpty())

        db.close()
        photos.deleteAllFiles()
        files.deleteAllFiles()
    }
}
