package com.avtojournal

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.avtojournal.backup.BackupManager
import com.avtojournal.backup.ImportMode
import com.avtojournal.data.AppDatabase
import com.avtojournal.data.CarDocument
import com.avtojournal.data.CarRecord
import com.avtojournal.data.CarRepository
import com.avtojournal.data.DocumentPhoto
import com.avtojournal.data.MaintenanceItem
import com.avtojournal.data.Part
import com.avtojournal.data.Photo
import com.avtojournal.data.PhotoStorage
import com.avtojournal.data.RecordType
import com.avtojournal.data.Reminder
import com.avtojournal.data.TireSet
import com.avtojournal.data.Vehicle
import com.avtojournal.report.CsvExport
import com.avtojournal.report.PdfReport
import com.avtojournal.report.ReportOptions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Проверки на настоящем Android (эмуляторе): обновление базы со старой версии,
 * резервная копия «туда-обратно», PDF и CSV.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    // ===================== Миграция 1 → 2 =====================

    /** Схема базы версии 1.0 — ровно так её создавал Room в первой версии приложения. */
    private val v1Schema = listOf(
        "CREATE TABLE IF NOT EXISTS `vehicles` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT NOT NULL, " +
            "`model` TEXT NOT NULL, `year` INTEGER, `plate` TEXT NOT NULL, `vin` TEXT NOT NULL, `fuelType` TEXT NOT NULL, " +
            "`initialOdometer` INTEGER, `photoFile` TEXT, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
            "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE IF NOT EXISTS `records` (`id` TEXT NOT NULL, `vehicleId` TEXT NOT NULL, `type` TEXT NOT NULL, " +
            "`title` TEXT NOT NULL, `date` INTEGER NOT NULL, `odometer` INTEGER, `cost` REAL NOT NULL, `liters` REAL, " +
            "`place` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
            "PRIMARY KEY(`id`), FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_records_vehicleId` ON `records` (`vehicleId`)",
        "CREATE INDEX IF NOT EXISTS `index_records_date` ON `records` (`date`)",
        "CREATE TABLE IF NOT EXISTS `photos` (`id` TEXT NOT NULL, `recordId` TEXT NOT NULL, `fileName` TEXT NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`recordId`) REFERENCES `records`(`id`) " +
            "ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_photos_recordId` ON `photos` (`recordId`)",
        "CREATE TABLE IF NOT EXISTS `reminders` (`id` TEXT NOT NULL, `vehicleId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
            "`dueDate` INTEGER, `dueOdometer` INTEGER, `done` INTEGER NOT NULL, `notes` TEXT NOT NULL, " +
            "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
            "FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_reminders_vehicleId` ON `reminders` (`vehicleId`)",
    )

    @Test
    fun migration_1_to_2_keepsAllData() {
        val name = "migration-test.db"
        ctx.deleteDatabase(name)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(ctx)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        v1Schema.forEach { db.execSQL(it) }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.apply {
            execSQL(
                "INSERT INTO vehicles VALUES ('v1','Октавия','Skoda','Octavia',2015,'AA1234BB','VIN123','Бензин'," +
                    "150000,NULL,'заметка',1000,1000)"
            )
            execSQL("INSERT INTO records VALUES ('r1','v1','SERVICE','ТО',2000,151000,1500.5,NULL,'СТО','',2000,2000)")
            execSQL("INSERT INTO records VALUES ('r2','v1','FUEL','А-95',3000,151500,2000,40,'АЗС','',3000,3000)")
            execSQL("INSERT INTO photos VALUES ('p1','r1','photo.jpg',2000)")
            execSQL("INSERT INTO reminders VALUES ('m1','v1','Щётки',NULL,155000,0,'',2000,2000)")
        }
        helper.close()

        // Room откроет базу версии 1, применит миграцию и проверит, что схема в точности совпадает.
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .build()
        runBlocking {
            val v = db.vehicleDao().get("v1")
            assertNotNull(v)
            assertEquals("Октавия", v!!.name)
            assertEquals(150000, v.initialOdometer)
            assertEquals("", v.secondFuel)
            assertEquals(14, v.odometerPromptDays)

            val r1 = db.recordDao().get("r1")!!
            assertEquals(RecordType.SERVICE, r1.type)
            assertEquals(1500.5, r1.cost, 0.001)
            assertTrue(r1.fullTank)
            assertEquals(0, r1.fuelKind)
            assertEquals("", r1.doneItemIds)

            assertEquals(2, db.recordDao().getAll().size)
            assertEquals(1, db.photoDao().getAll().size)
            assertEquals(1, db.reminderDao().getAll().size)

            // Новые таблицы работают
            db.partDao().upsertAll(listOf(Part(recordId = "r1", name = "Фильтр", shop = "Магазин")))
            db.maintenanceDao().upsert(MaintenanceItem(vehicleId = "v1", title = "Масло", intervalKm = 10000))
            assertEquals(1, db.partDao().getByVehicle("v1").size)
            assertEquals(1, db.maintenanceDao().getByVehicle("v1").size)

            // Каскадное удаление по-прежнему работает
            db.vehicleDao().delete(v)
            assertEquals(0, db.recordDao().getAll().size)
            assertEquals(0, db.partDao().getAll().size)
        }
        db.close()
        ctx.deleteDatabase(name)
    }

    // ===================== Резервная копия =====================

    private suspend fun fillSample(db: AppDatabase, photos: PhotoStorage): Vehicle {
        val repo = CarRepository(db, photos)
        val v = Vehicle(id = "veh", name = "Тестовая", brand = "Skoda", secondFuel = "Газ", baseConsumption = 9.0, initialOdometer = 100000)
        repo.saveVehicle(v)
        photos.file("backup_test_photo.jpg").writeBytes(ByteArray(2048) { it.toByte() })
        photos.file("backup_test_doc.jpg").writeBytes(ByteArray(1024) { 7 })
        val item = MaintenanceItem(id = "mi", vehicleId = v.id, title = "Масло", intervalKm = 10000, intervalMonths = 12)
        repo.saveMaintenance(item)
        val rec = CarRecord(
            id = "rec", vehicleId = v.id, type = RecordType.SERVICE, title = "Замена масла",
            date = 1_700_000_000_000L, odometer = 100500, cost = 1500.0, doneItemIds = "mi",
        )
        repo.saveRecord(
            rec,
            addedPhotos = listOf(Photo(id = "ph", recordId = rec.id, fileName = "backup_test_photo.jpg")),
            removedPhotos = emptyList(),
            parts = listOf(Part(id = "pt", recordId = rec.id, name = "Масляный фильтр", brand = "MANN", partNumber = "W712", shop = "Autodoc", price = 350.0)),
            removedParts = emptyList(),
        )
        repo.saveRecord(
            CarRecord(id = "fuel", vehicleId = v.id, type = RecordType.FUEL, title = "Газ", date = 1_700_100_000_000L, odometer = 100800, cost = 600.0, liters = 30.0, fuelKind = 1),
            emptyList(), emptyList(), emptyList(), emptyList(),
        )
        repo.saveDocument(
            CarDocument(id = "doc", vehicleId = v.id, type = "Страховка (ОСАГО)", number = "AB123", expiryDate = 1_800_000_000_000L),
            listOf(DocumentPhoto(id = "dp", documentId = "doc", fileName = "backup_test_doc.jpg")),
            emptyList(),
        )
        repo.saveTire(TireSet(id = "tire", vehicleId = v.id, season = "WINTER", brand = "Michelin", storage = "Гараж"))
        repo.addReading(v.id, 101000)
        repo.saveReminder(Reminder(id = "rem", vehicleId = v.id, title = "Щётки"))
        return v
    }

    @Test
    fun backup_roundTrip_restoresEverything() = runBlocking {
        val photos = PhotoStorage(ctx, "photos_backup_test")
        val src = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        fillSample(src, photos)
        // регламент отметился записью
        assertEquals(100500, src.maintenanceDao().get("mi")!!.lastDoneOdometer)

        val out = ByteArrayOutputStream()
        BackupManager(ctx, src, photos).export(out)
        assertTrue("архив не пустой", out.size() > 1000)

        val dst = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        BackupManager(ctx, dst, photos).import(ByteArrayInputStream(out.toByteArray()), ImportMode.REPLACE)

        assertEquals(1, dst.vehicleDao().getAll().size)
        val v = dst.vehicleDao().get("veh")!!
        assertEquals("Газ", v.secondFuel)
        assertEquals(9.0, v.baseConsumption!!, 0.001)
        assertEquals(2, dst.recordDao().getAll().size)
        assertEquals(1, dst.recordDao().get("fuel")!!.fuelKind)
        val part = dst.partDao().getAll().single()
        assertEquals("Масляный фильтр", part.name)
        assertEquals("W712", part.partNumber)
        assertEquals("Autodoc", part.shop)
        assertEquals(350.0, part.price!!, 0.001)
        assertEquals(100500, dst.maintenanceDao().get("mi")!!.lastDoneOdometer)
        assertEquals("AB123", dst.documentDao().get("doc")!!.number)
        assertEquals(1, dst.documentPhotoDao().getAll().size)
        assertEquals("Michelin", dst.tireDao().getAll().single().brand)
        assertEquals(101000, dst.odometerDao().getAll().single().odometer)
        assertEquals(1, dst.reminderDao().getAll().size)
        assertEquals(1, dst.photoDao().getAll().size)
        assertTrue("фото записи восстановлено", photos.file("backup_test_photo.jpg").exists())
        assertTrue("фото документа восстановлено", photos.file("backup_test_doc.jpg").exists())

        // Повторный импорт в режиме «Объединить» не создаёт дубликатов
        BackupManager(ctx, dst, photos).import(ByteArrayInputStream(out.toByteArray()), ImportMode.MERGE)
        assertEquals(2, dst.recordDao().getAll().size)
        assertEquals(1, dst.partDao().getAll().size)
        assertEquals(1, dst.odometerDao().getAll().size)
        assertEquals(1, dst.documentPhotoDao().getAll().size)

        src.close()
        dst.close()
    }

    // ===================== PDF и CSV =====================

    @Test
    fun pdfAndCsv_areGenerated() = runBlocking {
        val app = ctx.applicationContext as AvtoApp
        val c = app.container
        c.db.clearAllTables()
        val v = fillSample(c.db, c.photos)

        val pdf = ByteArrayOutputStream()
        PdfReport(c).write(v, ReportOptions(withFuel = true), pdf)
        val bytes = pdf.toByteArray()
        assertTrue("PDF не пустой", bytes.size > 1000)
        assertEquals("%PDF", String(bytes, 0, 4, Charsets.US_ASCII))

        val csv = ByteArrayOutputStream()
        val n = CsvExport(c).write(csv)
        assertEquals(2, n)
        val text = csv.toString(Charsets.UTF_8.name())
        assertTrue(text.contains("Замена масла"))
        assertTrue(text.contains("Масляный фильтр"))
        assertTrue(text.contains("Autodoc"))

        c.db.clearAllTables()
    }
}
