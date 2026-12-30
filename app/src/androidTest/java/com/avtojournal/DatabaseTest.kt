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
import com.avtojournal.data.Attachment
import com.avtojournal.data.AttachmentStorage
import com.avtojournal.data.CodeDraft
import com.avtojournal.data.TireSet
import com.avtojournal.data.Vehicle
import com.avtojournal.report.CsvExport
import com.avtojournal.report.PdfReport
import com.avtojournal.report.ReportOptions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    // ===================== Обновление базы со старых версий =====================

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
    fun migration_fromV1_keepsAllData() {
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
            .addMigrations(*AppDatabase.MIGRATIONS)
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
            // v3: напоминание стало разовым пунктом регламента
            assertEquals(0, db.reminderDao().getAll().size)
            val once = db.maintenanceDao().get("m1")!!
            assertTrue(once.oneTime)
            assertEquals("Щётки", once.title)
            assertEquals(155000, once.dueOdometer)
            assertEquals(false, once.done)
            // v3: новые поля записей
            assertEquals(null, r1.laborCost)
            assertEquals(false, r1.missedPrevious)
            assertEquals("", r1.paymentMethod)
            assertEquals(null, db.vehicleDao().get("v1")!!.tankVolume)
            db.complaintDao().upsert(com.avtojournal.data.Complaint(vehicleId = "v1", text = "Стук"))
            assertEquals(1, db.complaintDao().getOpen("v1").size)
            assertEquals("", r1.currency)

            // Новые таблицы работают
            db.partDao().upsertAll(listOf(Part(recordId = "r1", name = "Фильтр", shop = "Магазин")))
            db.maintenanceDao().upsert(MaintenanceItem(vehicleId = "v1", title = "Масло", intervalKm = 10000))
            assertEquals(1, db.partDao().getByVehicle("v1").size)
            assertEquals(2, db.maintenanceDao().getByVehicle("v1").size)
            db.placeDao().upsert(com.avtojournal.data.Place(name = "СТО"))
            assertEquals(1, db.placeDao().getAll().size)

            // Каскадное удаление по-прежнему работает
            db.vehicleDao().delete(v)
            assertEquals(0, db.recordDao().getAll().size)
            assertEquals(0, db.partDao().getAll().size)
        }
        db.close()
        ctx.deleteDatabase(name)
    }

    /** Что могло лежать в базе версии [v]: строки таблиц и полей, появившихся именно в этой версии. */
    private fun seedVersion(db: SupportSQLiteDatabase, v: Int) = when (v) {
        1 -> {
            db.execSQL("INSERT INTO vehicles VALUES ('v1','Октавия','Skoda','Octavia',2015,'AA1234BB','VIN123','Бензин',150000,'car.jpg','заметка',1000,1001)")
            db.execSQL("INSERT INTO records VALUES ('r1','v1','SERVICE','ТО',2000,151000,1500.5,NULL,'СТО','прим.',2000,2001)")
            db.execSQL("INSERT INTO records VALUES ('r2','v1','FUEL','А-95',3000,151500,2000,40.5,'АЗС','',3000,3001)")
            db.execSQL("INSERT INTO photos VALUES ('p1','r1','photo.jpg',2000)")
            db.execSQL("INSERT INTO reminders VALUES ('m1','v1','Щётки',9000,155000,0,'взять Bosch',2000,2001)")
        }
        2 -> {
            db.execSQL("UPDATE vehicles SET secondFuel='Газ', odometerPromptDays=7, baseConsumption=9.5")
            db.execSQL("UPDATE records SET fullTank=0, fuelKind=1 WHERE id='r2'")
            db.execSQL("UPDATE records SET doneItemIds='mi1' WHERE id='r1'")
            db.execSQL("INSERT INTO parts VALUES ('pt1','r1','Фильтр','MANN','W712','Деталь',350.5,1,8000,'гарантия',2000,2001)")
            db.execSQL("INSERT INTO maintenance_items (id,vehicleId,title,intervalKm,intervalMonths,enabled,lastDoneDate,lastDoneOdometer,notifyKm,notifyDays,notes,createdAt,updatedAt) VALUES ('mi1','v1','Масло',10000,12,1,2000,151000,500,7,'5W-30',2000,2001)")
            db.execSQL("INSERT INTO documents VALUES ('d1','v1','ОСАГО','Полис','AB123',1000,9000,14,'e-полис',2000,2001)")
            db.execSQL("INSERT INTO document_photos VALUES ('dp1','d1','doc.jpg',2000)")
            db.execSQL("INSERT INTO tires VALUES ('t1','v1','WINTER','Nokian','WR','205/55 R16',2023,'Гараж',6.8,1,3000,151500,5200,'',2000,2001)")
            db.execSQL("INSERT INTO odometer_readings VALUES ('o1','v1',4000,152000,4000)")
        }
        3 -> {
            db.execSQL("UPDATE vehicles SET passportJson='[{\"label\":\"Масло\"}]'")
            db.execSQL("UPDATE records SET laborCost=500, currency='RON', amountOriginal=30.5, rate=9.4, diagSystem='ABS', diagTool='VCDS' WHERE id='r1'")
            db.execSQL("UPDATE maintenance_items SET kitJson='[1]' WHERE id='mi1'")
            db.execSQL("INSERT INTO places (id,name,kind,phone,address,notes,createdAt,updatedAt) VALUES ('pl1','СТО Мотор','SERVICE','+380','Измаил','',2000,2001)")
            db.execSQL("INSERT INTO attachments VALUES ('a1','r1','log.txt','VCDS.txt','text/plain',15,'лог','',2000,2001)")
            db.execSQL("INSERT INTO record_codes VALUES ('c1','r1','P0128','PENDING',2000,2001)")
            db.execSQL("INSERT INTO code_notes VALUES ('cn1','P0128','v1','Термостат','менял',2000,2001)")
        }
        4 -> {
            db.execSQL("UPDATE vehicles SET tankVolume=50.5")
            db.execSQL("UPDATE records SET missedPrevious=1 WHERE id='r2'")
        }
        5 -> db.execSQL("INSERT INTO complaints VALUES ('cp1','v1','Стук справа',4000,152000,1,'r1',5000,'стойка',4000,5000)")
        6 -> db.execSQL("UPDATE records SET paymentMethod='Карта' WHERE id='r1'")
        7 -> db.execSQL("UPDATE places SET mapId='osm:1', lat=45.35, lon=28.84")
        8 -> db.execSQL("INSERT INTO tombstones VALUES ('tomb1','record',5000)")
        9 -> {
            db.execSQL("INSERT INTO my_points (id,name,lat,lon,notes,vehicleIds,createdAt,updatedAt) VALUES ('mp1','Гаражи',45.35,28.84,'двор','v1',5000,5001)")
            db.execSQL("UPDATE places SET pointId='mp1', movesJson='[]'")
            db.execSQL("UPDATE records SET placeId='pl1', pointId='mp1', placeWhere='Гаражи', workWarrantyUntil=9000 WHERE id='r1'")
        }
        10 -> {
            db.execSQL("UPDATE parts SET stockId='st1'")
            db.execSQL("INSERT INTO stock_items (id,name,brand,partNumber,price,quantity,unit,shop,boughtAt,vehicleIds,location,returnUntil,photoFile,notes,createdAt,updatedAt) VALUES ('st1','Фильтр','MANN','W712',700,2,'шт.','Деталь',5000,'v1','Полка',9000,'st.jpg','зам.',5000,5001)")
            db.execSQL("INSERT INTO stock_outs (id,itemId,kind,quantity,amount,date,note,createdAt,updatedAt) VALUES ('so1','st1','SOLD',1,300,6000,'сосед',6000,6001)")
            db.execSQL("INSERT INTO garage_entries (id,kind,title,text,vehicleId,amount,date,createdAt,updatedAt) VALUES ('ge1','COST','Аренда','','',800,6000,6000,6001)")
        }
        11 -> db.execSQL("UPDATE stock_items SET morePhotos='st2.jpg,st3.jpg', warrantyUntil=9500")
        else -> error("База версии $v: добавьте сюда данные её новых таблиц и полей")
    }

    /** Все таблицы целиком: таблица → id строки → поле → значение. */
    private fun dump(db: SupportSQLiteDatabase): Map<String, Map<String, Map<String, String?>>> {
        val tables = mutableListOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata','room_master_table')")
            .use { while (it.moveToNext()) tables += it.getString(0) }
        return tables.associateWith { t ->
            db.query("SELECT * FROM `$t`").use { c ->
                val rows = LinkedHashMap<String, Map<String, String?>>()
                while (c.moveToNext()) {
                    val row = (0 until c.columnCount).associate { c.getColumnName(it) to if (c.isNull(it)) null else c.getString(it) }
                    rows[row["id"]!!] = row
                }
                rows
            }
        }
    }

    /** Обновление с КАЖДОЙ старой версии: каждая строка и каждое поле остаются как были. */
    @Test
    fun migration_fromEveryVersion_keepsEveryRow() {
        val latest = AppDatabase.MIGRATIONS.last().endVersion
        assertEquals("переходы идут подряд", (1 until latest).toList(), AppDatabase.MIGRATIONS.map { it.startVersion })
        for (from in 1 until latest) {
            val name = "migration-from-$from.db"
            ctx.deleteDatabase(name)
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(ctx).name(name)
                    .callback(object : SupportSQLiteOpenHelper.Callback(from) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            v1Schema.forEach { db.execSQL(it) }
                            seedVersion(db, 1)
                            for (v in 2..from) {
                                AppDatabase.MIGRATIONS[v - 2].migrate(db)
                                seedVersion(db, v)
                            }
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    }).build()
            )
            val before = dump(helper.writableDatabase)
            helper.close()

            // Room открывает старую базу, применяет переходы и сверяет схему
            val room = Room.databaseBuilder(ctx, AppDatabase::class.java, name).addMigrations(*AppDatabase.MIGRATIONS).build()
            val after = dump(room.openHelper.writableDatabase)
            assertEquals("версия после обновления с $from", latest, room.openHelper.writableDatabase.version)
            for ((table, rows) in before) {
                // до версии 3 напоминания жили отдельно — теперь это разовые пункты плана
                val target = if (table == "reminders") "maintenance_items" else table
                for ((id, row) in rows) {
                    val now = after.getValue(target)[id]
                    assertNotNull("с версии $from пропала строка $table/$id", now)
                    for ((col, value) in row) assertEquals("с версии $from изменилось $table/$id.$col", value, now!![col])
                }
            }
            room.close()
            ctx.deleteDatabase(name)
        }
    }

    // ===================== Резервная копия =====================

    private suspend fun fillSample(db: AppDatabase, photos: PhotoStorage, files: AttachmentStorage): Vehicle {
        val repo = CarRepository(db, photos, files)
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
        repo.saveMaintenance(MaintenanceItem(id = "rem", vehicleId = v.id, title = "Щётки", oneTime = true, dueOdometer = 105000))
        // диагностика с кодами и файлом
        files.file("backup_test_log.txt").writeText("VCDS log: 16502")
        repo.saveRecord(
            CarRecord(id = "diag", vehicleId = v.id, type = RecordType.DIAG, title = "Диагностика", date = 1_700_200_000_000L,
                odometer = 100900, cost = 20.0, currency = "MDL", amountOriginal = 200.0, rate = 0.1, place = "СТО Кишинёв", diagSystem = "Двигатель"),
            emptyList(), emptyList(), emptyList(), emptyList(),
            codes = listOf(
                CodeDraft(code = "p0128", description = "Недогрев двигателя", note = "Термостат"),
                CodeDraft(code = "16502", description = "Датчик температуры ОЖ"),
            ),
            attachments = listOf(Attachment(id = "att", ownerId = "diag", fileName = "backup_test_log.txt", originalName = "VCDS.txt", size = 15, description = "Двигатель")),
        )
        return v
    }

    @Test
    fun backup_roundTrip_restoresEverything() = runBlocking {
        val photos = PhotoStorage(ctx, "photos_backup_test")
        val files = AttachmentStorage(ctx, "files_backup_test")
        val src = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        fillSample(src, photos, files)
        // коды попали в справочник: общий код — описание общее, код VAG — для машины
        val srcRepo = CarRepository(src, photos, files)
        assertEquals("Недогрев двигателя" to "Термостат", srcRepo.codeTexts("P0128", "veh"))
        assertEquals("Недогрев двигателя", srcRepo.codeTexts("P0128", "other-car").first)
        assertEquals("", srcRepo.codeTexts("16502", "other-car").first)
        // места попали в справочник сами
        assertTrue(src.placeDao().getAll().any { it.name == "Autodoc" })
        // регламент отметился записью
        assertEquals(100500, src.maintenanceDao().get("mi")!!.lastDoneOdometer)

        val out = ByteArrayOutputStream()
        BackupManager(ctx, src, photos, files).export(out)
        assertTrue("архив не пустой", out.size() > 1000)

        val dst = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        BackupManager(ctx, dst, photos, files).import(ByteArrayInputStream(out.toByteArray()), ImportMode.REPLACE)

        assertEquals(1, dst.vehicleDao().getAll().size)
        val v = dst.vehicleDao().get("veh")!!
        assertEquals("Газ", v.secondFuel)
        assertEquals(9.0, v.baseConsumption!!, 0.001)
        assertEquals(3, dst.recordDao().getAll().size)
        assertEquals(1, dst.recordDao().get("fuel")!!.fuelKind)
        val diag = dst.recordDao().get("diag")!!
        assertEquals("MDL", diag.currency)
        assertEquals(200.0, diag.amountOriginal!!, 0.001)
        assertEquals("Двигатель", diag.diagSystem)
        assertEquals(setOf("P0128", "16502"), dst.codeDao().getByRecord("diag").map { it.code }.toSet())
        assertEquals(3, dst.codeDao().getAllNotes().size)
        val att = dst.attachmentDao().getAll().single()
        assertEquals("Двигатель", att.description)
        assertTrue("файл восстановлен", files.file(att.fileName).exists())
        assertTrue(dst.placeDao().getAll().size >= 2)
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
        assertTrue(dst.maintenanceDao().get("rem")!!.oneTime)
        assertEquals(1, dst.photoDao().getAll().size)
        assertTrue("фото записи восстановлено", photos.file("backup_test_photo.jpg").exists())
        assertTrue("фото документа восстановлено", photos.file("backup_test_doc.jpg").exists())

        // Повторный импорт в режиме «Объединить» не создаёт дубликатов
        BackupManager(ctx, dst, photos, files).import(ByteArrayInputStream(out.toByteArray()), ImportMode.MERGE)
        assertEquals(3, dst.recordDao().getAll().size)
        assertEquals(1, dst.partDao().getAll().size)
        assertEquals(1, dst.attachmentDao().getAll().size)
        assertEquals(3, dst.codeDao().getAllNotes().size)
        assertEquals(2, dst.codeDao().getAll().size)
        assertEquals(1, dst.odometerDao().getAll().size)
        assertEquals(1, dst.documentPhotoDao().getAll().size)

        src.close()
        dst.close()
    }

    @Test
    fun backup_merge_respectsDeletions_andPassword() = runBlocking {
        val photos = PhotoStorage(ctx, "photos_tomb_test")
        val files = AttachmentStorage(ctx, "files_tomb_test")
        val a = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        fillSample(a, photos, files)
        val repoA = CarRepository(a, photos, files)
        val old = ByteArrayOutputStream().also { BackupManager(ctx, a, photos, files).export(it) }.toByteArray()

        // удалили заправку и шины, потом «Объединить» из старой копии — не возвращаются
        repoA.deleteRecord("fuel")
        repoA.deleteTire("tire")
        repoA.deleteReading(a.odometerDao().getAll().single().id)
        BackupManager(ctx, a, photos, files).import(ByteArrayInputStream(old), ImportMode.MERGE)
        assertNull(a.recordDao().get("fuel"))
        assertTrue(a.tireDao().getAll().isEmpty())
        assertTrue("убранный пробег не вернулся", a.odometerDao().getAll().isEmpty())
        assertEquals(2, a.recordDao().getAll().size)

        // второй телефон восстановлен из старой копии; копия с первого (с удалением) убирает заправку и там
        val b = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        BackupManager(ctx, b, photos, files).import(ByteArrayInputStream(old), ImportMode.REPLACE)
        assertNotNull(b.recordDao().get("fuel"))
        val fresh = ByteArrayOutputStream().also { BackupManager(ctx, a, photos, files).export(it) }.toByteArray()
        val res = BackupManager(ctx, b, photos, files).import(ByteArrayInputStream(fresh), ImportMode.MERGE)
        assertNull(b.recordDao().get("fuel"))
        assertTrue(b.tireDao().getAll().isEmpty())
        assertTrue(b.odometerDao().getAll().isEmpty())
        assertTrue("удалено: ${res.deleted}", res.deleted >= 2)

        // пароль на копию
        val locked = ByteArrayOutputStream().also { BackupManager(ctx, a, photos, files) { "секрет-1" }.export(it) }.toByteArray()
        assertTrue(com.avtojournal.backup.BackupCrypto.isEncrypted(locked))
        val c = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val noPass = runCatching { BackupManager(ctx, c, photos, files).import(ByteArrayInputStream(locked), ImportMode.REPLACE) }
        assertEquals(false, (noPass.exceptionOrNull() as com.avtojournal.backup.BackupPasswordException).wrong)
        val bad = runCatching { BackupManager(ctx, c, photos, files).import(ByteArrayInputStream(locked), ImportMode.REPLACE, "не тот") }
        assertEquals(true, (bad.exceptionOrNull() as com.avtojournal.backup.BackupPasswordException).wrong)
        BackupManager(ctx, c, photos, files).import(ByteArrayInputStream(locked), ImportMode.REPLACE, "секрет-1")
        assertEquals(2, c.recordDao().getAll().size)
        assertEquals(1, c.photoDao().getAll().size)

        a.close(); b.close(); c.close()
    }

    /** V33: мастера и точки в копии; старая копия без связей; тёзки не склеиваются; покупателю точки не уходят. */
    @Test
    fun masters_backupMoveSplit() = runBlocking {
        val photos = PhotoStorage(ctx, "photos_masters_test")
        val files = AttachmentStorage(ctx, "files_masters_test")
        fun db() = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        fun bytes(d: AppDatabase) = runBlocking { ByteArrayOutputStream().also { BackupManager(ctx, d, photos, files).export(it) }.toByteArray() }
        val a = db()
        val repo = CarRepository(a, photos, files)
        repo.saveVehicle(Vehicle(id = "veh", name = "Тестовая"))
        val gar = com.avtojournal.data.MyPoint(id = "gar", name = "Гаражи", lat = 45.1, lon = 28.8, vehicleIds = "veh")
        val box = com.avtojournal.data.MyPoint(id = "box", name = "Бокс 7", lat = 45.2, lon = 28.9)
        repo.savePoint(gar)
        repo.savePlace(com.avtojournal.data.Place(id = "s1", name = "Саша", pointId = "gar"))
        repo.savePlace(com.avtojournal.data.Place(id = "s2", name = "Саша"))
        suspend fun rec(id: String, who: String, date: Long) = repo.saveRecord(
            CarRecord(id = id, vehicleId = "veh", type = RecordType.REPAIR, title = id, date = date, place = "Саша", placeId = who),
            emptyList(), emptyList(), emptyList(), emptyList(),
        )
        rec("old", "s1", 1000)
        rec("other", "s2", 2000)
        repo.movePlace("s1", box)
        assertEquals("Гаражи", a.recordDao().get("old")!!.placeWhere)
        rec("late", "s1", 1500) // записали задним числом — место на тот день
        assertEquals("gar", a.recordDao().get("late")!!.pointId)
        rec("new", "s1", System.currentTimeMillis() + 1000)
        assertEquals("box", a.recordDao().get("new")!!.pointId)

        // копия туда-обратно: точки, мастера, переезды
        val b = db()
        BackupManager(ctx, b, photos, files).import(ByteArrayInputStream(bytes(a)), ImportMode.REPLACE)
        assertEquals(a.pointDao().getAll().toSet(), b.pointDao().getAll().toSet())
        assertEquals(a.placeDao().getAll().toSet(), b.placeDao().getAll().toSet())
        assertEquals(a.recordDao().getAll().toSet(), b.recordDao().getAll().toSet())
        // «Объединить» той же копии — два Саши остаются двумя, третьего не появляется
        BackupManager(ctx, b, photos, files).import(ByteArrayInputStream(bytes(a)), ImportMode.MERGE)
        assertEquals(2, b.placeDao().getAll().size)

        // удалённая точка не воскресает, мастер и история целы
        repo.deletePoint("box")
        BackupManager(ctx, b, photos, files).import(ByteArrayInputStream(bytes(a)), ImportMode.MERGE)
        assertNull(b.pointDao().get("box"))
        assertEquals("Бокс 7", b.recordDao().get("new")!!.placeWhere)
        assertEquals("s1", b.recordDao().get("new")!!.placeId)

        // разделить: часть записей — другому человеку
        val other = repo.splitPlace(a.placeDao().get("s1")!!, listOf("late"), "Коля")
        assertEquals(other.id, a.recordDao().get("late")!!.placeId)
        assertEquals("Коля", a.recordDao().get("late")!!.place)
        assertEquals("s1", a.recordDao().get("old")!!.placeId)

        // передача истории: личных точек и названий мест в файле нет
        val out = ByteArrayOutputStream()
        BackupManager(ctx, a, photos, files).exportVehicle("veh", withDocuments = false, out = out)
        val c = db()
        BackupManager(ctx, c, photos, files).import(ByteArrayInputStream(out.toByteArray()), ImportMode.REPLACE)
        assertTrue(c.pointDao().getAll().isEmpty())
        assertTrue(c.recordDao().getAll().all { it.pointId.isEmpty() && it.placeWhere.isEmpty() })
        assertTrue(c.placeDao().getAll().all { it.pointId.isEmpty() && it.movesJson.isEmpty() })
        assertEquals(3, c.placeDao().getAll().size)

        // запись из старой копии (без id) связывается с мастером по названию
        c.recordDao().upsert(CarRecord(id = "v8", vehicleId = "veh", type = RecordType.REPAIR, title = "v8", date = 1, place = "Коля"))
        CarRepository(c, photos, files).collectPlacesFromHistory()
        assertEquals(other.id, c.recordDao().get("v8")!!.placeId)

        // удалили машину — её точка становится общей, а не пропадает
        repo.deleteVehicle("veh")
        assertEquals("", a.pointDao().get("gar")!!.vehicleIds)
        a.close(); b.close(); c.close()
    }

    /** V35: после обновления и из старой копии — одно масло; отметка в записи переходит на него, сама запись цела. */
    @Test
    fun plan_oneOilItem_afterUpdateAndImport() = runBlocking {
        val photos = PhotoStorage(ctx, "photos_oil_test")
        val files = AttachmentStorage(ctx, "files_oil_test")
        fun db() = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val a = db()
        val repo = CarRepository(a, photos, files)
        repo.saveVehicle(Vehicle(id = "veh", name = "Семейный"))
        a.maintenanceDao().upsertAll(listOf(
            com.avtojournal.data.MaintenanceItem(id = "n", vehicleId = "veh", title = "Замена масла и фильтра", intervalKm = 10_000, lastDoneDate = 100, lastDoneOdometer = 90_000),
            com.avtojournal.data.MaintenanceItem(id = "o", vehicleId = "veh", title = "Моторное масло и масляный фильтр", intervalKm = 15_000, lastDoneDate = 500, lastDoneOdometer = 100_000),
        ))
        repo.saveRecord(CarRecord(id = "r", vehicleId = "veh", type = RecordType.SERVICE, title = "ТО", date = 100, cost = 700.0, doneItemIds = "n"), emptyList(), emptyList(), emptyList(), emptyList())
        val before = a.recordDao().get("r")!!
        val zip = ByteArrayOutputStream().also { BackupManager(ctx, a, photos, files).export(it) }.toByteArray()
        suspend fun check(d: AppDatabase) {
            val m = d.maintenanceDao().getByVehicle("veh").single()
            assertEquals("o", m.id); assertEquals("Замена масла и фильтра", m.title)
            assertEquals(100_000, m.lastDoneOdometer); assertEquals(500L, m.lastDoneDate)
            assertEquals(before.copy(doneItemIds = "o"), d.recordDao().get("r"))
        }
        repo.mergeOilItems(); check(a)
        repo.mergeOilItems(); check(a)
        val b = db()
        BackupManager(ctx, b, photos, files).import(ByteArrayInputStream(zip), ImportMode.REPLACE); check(b)
        // старая копия второе масло не возвращает
        BackupManager(ctx, a, photos, files).import(ByteArrayInputStream(zip), ImportMode.MERGE); check(a)
        a.close(); b.close()
    }

    /** V34: склад, общие расходы, «Купить»: остатки, копия, удаления, передача истории. */
    @Test
    fun garage_stockBackupDelete() = runBlocking {
        val photos = PhotoStorage(ctx, "photos_garage_test")
        val files = AttachmentStorage(ctx, "files_garage_test")
        fun db() = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        fun bytes(d: AppDatabase) = runBlocking { ByteArrayOutputStream().also { BackupManager(ctx, d, photos, files).export(it) }.toByteArray() }
        val a = db()
        val repo = CarRepository(a, photos, files)
        suspend fun left(d: AppDatabase, id: String) = CarRepository(d, photos, files).observeGarage().first().let { g -> g.left(g.items.first { it.id == id }) }
        repo.saveVehicle(Vehicle(id = "veh", name = "BMW"))
        photos.file("oil.jpg").writeBytes(byteArrayOf(1, 2, 3))
        repo.saveEntry(com.avtojournal.data.GarageEntry(id = "buy", kind = "BUY", title = "Масло", vehicleId = "veh"))
        val oil = com.avtojournal.data.StockItem(id = "oil", name = "Масло 5W-30", price = 1500.0, quantity = 5.0, unit = "л", shop = "АвтоДок", vehicleIds = "veh", photoFile = "oil.jpg")
        repo.saveStock(oil, boughtFrom = "buy")
        repo.saveStock(com.avtojournal.data.StockItem(id = "pads", name = "Колодки", price = 900.0))
        repo.saveEntry(com.avtojournal.data.GarageEntry(id = "rent", kind = "COST", title = "Аренда", amount = 800.0))
        repo.saveStockOut(com.avtojournal.data.StockOut(id = "out", itemId = "pads", kind = "SOLD", quantity = 1.0, amount = 500.0))
        assertTrue("купленное ушло из списка", a.garageDao().getEntries().none { it.id == "buy" })
        assertTrue("магазин попал в справочник", repo.getPlaces().any { it.name == "АвтоДок" })
        val rec = CarRecord(id = "to", vehicleId = "veh", type = RecordType.SERVICE, title = "ТО", date = System.currentTimeMillis(), cost = 1290.0)
        repo.saveRecord(rec, emptyList(), emptyList(), listOf(com.avtojournal.data.StockLogic.toPart(oil, 4.3, "to")), emptyList())
        assertEquals(0.7, left(a, "oil"), 0.0)

        // копия туда-обратно — всё вместе с фото и остатками
        val zip = bytes(a)
        val b = db()
        photos.file("oil.jpg").delete()
        BackupManager(ctx, b, photos, files).import(ByteArrayInputStream(zip), ImportMode.REPLACE)
        assertEquals(a.garageDao().getItems().toSet(), b.garageDao().getItems().toSet())
        assertEquals(a.garageDao().getOuts().toSet(), b.garageDao().getOuts().toSet())
        assertEquals(a.garageDao().getEntries().toSet(), b.garageDao().getEntries().toSet())
        assertEquals(0.7, left(b, "oil"), 0.0)
        assertTrue(photos.file("oil.jpg").exists())
        repo.cleanupOrphanPhotos()
        assertTrue("фото детали — не мусор", photos.file("oil.jpg").exists())

        // удалённое не воскресает
        repo.deleteStock("pads"); repo.deleteEntry("rent")
        BackupManager(ctx, b, photos, files).import(ByteArrayInputStream(bytes(a)), ImportMode.MERGE)
        assertTrue(b.garageDao().getItems().none { it.id == "pads" })
        assertTrue(b.garageDao().getOuts().isEmpty() && b.garageDao().getEntries().isEmpty())
        BackupManager(ctx, a, photos, files).import(ByteArrayInputStream(zip), ImportMode.MERGE)
        assertTrue(a.garageDao().getItems().none { it.id == "pads" } && a.garageDao().getEntries().isEmpty() && a.garageDao().getOuts().isEmpty())

        // новому владельцу гараж не отдаём
        val out = ByteArrayOutputStream()
        BackupManager(ctx, a, photos, files).exportVehicle("veh", withDocuments = false, out = out)
        val c = db()
        BackupManager(ctx, c, photos, files).import(ByteArrayInputStream(out.toByteArray()), ImportMode.REPLACE)
        assertTrue(c.garageDao().getItems().isEmpty())
        assertTrue(c.partDao().getAll().single().stockId.isEmpty())

        // удалили запись — деталь снова лежит; удалили машину — деталь осталась на ней
        repo.deleteRecord("to")
        assertEquals(5.0, left(a, "oil"), 0.0)
        CarRepository(b, photos, files).deleteVehicle("veh")
        assertEquals(0.7, left(b, "oil"), 0.0)
        assertEquals("BMW", b.garageDao().getOuts().single().note)
        assertEquals("", b.garageDao().getItems().single().vehicleIds)
        a.close(); b.close(); c.close()
    }

    /** V40: чьё фото — помнят и база, и копия; отнесли к другой детали — «Объединить» это переносит. */
    @Test
    fun partPhotos_ownerSurvivesBackupAndMerge() = runBlocking {
        val files = AttachmentStorage(ctx, "files_part_test")
        val pa = PhotoStorage(ctx, "photos_part_a"); val pb = PhotoStorage(ctx, "photos_part_b")
        pa.deleteAllFiles(); pb.deleteAllFiles()
        val a = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val b = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val repo = CarRepository(a, pa, files)
        suspend fun copyTo(mode: ImportMode) {
            val zip = ByteArrayOutputStream().also { BackupManager(ctx, a, pa, files).export(it) }.toByteArray()
            BackupManager(ctx, b, pb, files).import(ByteArrayInputStream(zip), mode)
        }
        repo.saveVehicle(Vehicle(id = "veh", name = "BMW"))
        val rec = CarRecord(id = "r", vehicleId = "veh", type = RecordType.PARTS, title = "Фильтр, свечи", date = 5000, cost = 1250.0, laborCost = 0.0)
        val parts = listOf(com.avtojournal.data.Part(id = "f", recordId = "r", name = "Фильтр", price = 350.0), com.avtojournal.data.Part(id = "s", recordId = "r", name = "Свечи", price = 900.0))
        val ph = listOf("f", "s", "").mapIndexed { i, o -> pa.file("q$i.jpg").writeBytes(byteArrayOf(i.toByte())); Photo(id = "q$i", recordId = "r", fileName = "q$i.jpg", createdAt = i.toLong(), partId = o) }
        repo.saveRecord(rec, ph, emptyList(), parts, emptyList())
        copyTo(ImportMode.REPLACE)
        assertEquals(ph.toSet(), b.photoDao().getAll().toSet())
        Thread.sleep(5)
        repo.saveRecord(rec, listOf(ph[2].copy(partId = "s")), emptyList(), parts, emptyList())
        copyTo(ImportMode.MERGE)
        assertEquals(listOf("f", "s", "s"), b.photoDao().getAll().sortedBy { it.id }.map { it.partId })
        a.close(); b.close()
    }

    /** V42: масло отметили, а пробег не вписали — срок идёт от последнего вписанного на тот день, пункт не остаётся просроченным. */
    @Test
    fun doneWithoutOdometer_usesLastEntered() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val repo = CarRepository(db, PhotoStorage(ctx, "photos_done"), AttachmentStorage(ctx, "files_done"))
        repo.saveVehicle(Vehicle(id = "veh", name = "BMW", createdAt = 500))
        repo.saveMaintenance(MaintenanceItem(id = "oil", vehicleId = "veh", title = "Масло", intervalKm = 10_000, lastDoneOdometer = 190_000, lastDoneDate = 1000))
        suspend fun rec(id: String, at: Long, odo: Int?, done: String = "") = repo.saveRecord(
            CarRecord(id = id, vehicleId = "veh", type = RecordType.SERVICE, title = id, date = at, odometer = odo, cost = 0.0, doneItemIds = done),
            emptyList(), emptyList(), emptyList(), emptyList(),
        )
        suspend fun last() = db.maintenanceDao().get("oil")!!.lastDoneOdometer
        rec("a", 2000, 203_000); rec("later", 9000, 207_000)
        rec("oil1", 5000, null, "oil"); assertEquals("пробег из будущего не берём", 203_000, last())
        repo.saveMaintenance(db.maintenanceDao().get("oil")!!.copy(lastDoneOdometer = 203_400))
        rec("oil1", 5000, null, "oil"); assertEquals("исправленное руками цело", 203_400, last())
        rec("oil2", 9500, 208_000, "oil"); assertEquals("вписан — берём его", 208_000, last())
        db.close()
    }

    /** V39: покупка → склад: все фото, гарантия, пробег; на втором телефоне после «Объединить» фото тоже целы. */
    @Test
    fun recordToStock_keepsEverything() = runBlocking {
        val files = AttachmentStorage(ctx, "files_stock_test")
        val pa = PhotoStorage(ctx, "photos_stock_a"); val pb = PhotoStorage(ctx, "photos_stock_b")
        pa.deleteAllFiles(); pb.deleteAllFiles()
        val a = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val b = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val repo = CarRepository(a, pa, files)
        suspend fun copyTo(mode: ImportMode) {
            val zip = ByteArrayOutputStream().also { BackupManager(ctx, a, pa, files).export(it) }.toByteArray()
            BackupManager(ctx, b, pb, files).import(ByteArrayInputStream(zip), mode)
        }
        repo.saveVehicle(Vehicle(id = "veh", name = "BMW"))
        (0..2).forEach { pa.file("t$it.jpg").writeBytes(byteArrayOf(1, 2, it.toByte())) }
        fun part(id: String, rec: String) = com.avtojournal.data.Part(id = id, recordId = rec, name = "Термостат", brand = "MAHLE", partNumber = "TI", shop = "Автомир", price = 1300.0, quantity = 2.0, warrantyUntil = 9000L)
        val rec = CarRecord(id = "buy", vehicleId = "veh", type = RecordType.PARTS, title = "Термостат", date = 5000, odometer = 210637, cost = 1300.0, laborCost = 0.0, notes = "для зимы", paymentMethod = "Карта")
        repo.saveRecord(rec, (0..2).map { com.avtojournal.data.Photo(id = "ph$it", recordId = "buy", fileName = "t$it.jpg", createdAt = it.toLong()) }, emptyList(), listOf(part("p", "buy")), emptyList())
        copyTo(ImportMode.REPLACE) // на втором телефоне покупка ещё в Журнале

        val item = repo.recordToStock("buy")!!
        assertEquals(item.copy(updatedAt = 0), a.garageDao().getItem(item.id)!!.copy(updatedAt = 0))
        assertEquals(listOf<Any?>("Термостат", "MAHLE", "TI", 1300.0, 2.0, "Автомир", 5000L, "veh", 9000L), listOf(item.name, item.brand, item.partNumber, item.price, item.quantity, item.shop, item.boughtAt, item.vehicleIds, item.warrantyUntil))
        assertEquals("для зимы\nОплата: Карта", item.notes)
        assertEquals("порядок и содержимое фото", listOf(0, 1, 2), item.photoFiles().map { pa.file(it).readBytes()[2].toInt() })
        assertTrue(repo.getRecords("veh").isEmpty())
        assertEquals(210637, repo.getReadings("veh").single().odometer)
        assertEquals(9000L, com.avtojournal.data.StockLogic.toPart(item, 1.0, "x").warrantyUntil)
        repo.cleanupOrphanPhotos()
        assertEquals(3, pa.allFileNames().size)

        copyTo(ImportMode.MERGE)
        assertTrue(CarRepository(b, pb, files).getRecords("veh").isEmpty())
        assertEquals(3, b.garageDao().getItems().single().photoFiles().count { pb.file(it).exists() })

        // убрали одно фото — файл стёрт, остальные целы; удалили деталь — файлов нет
        repo.saveStock(item.withPhotos(item.photoFiles().drop(1)))
        assertEquals(2, pa.allFileNames().size)
        repo.deleteStock(item.id)
        assertTrue(pa.allFileNames().isEmpty())

        // с работой или файлом — не переносим
        repo.saveRecord(rec.copy(id = "work", cost = 1800.0, laborCost = 500.0), emptyList(), emptyList(), listOf(part("p2", "work")), emptyList())
        assertNull(repo.recordToStock("work"))
        assertNotNull(repo.getRecord("work"))
        a.close(); b.close()
    }

    /** V40: часть деталей в гараж — свои фото и копия чека едут с деталью, сумма и название записи пересчитаны. */
    @Test
    fun partsToStock_partly() = runBlocking {
        val files = AttachmentStorage(ctx, "files_parts_test")
        val ph = PhotoStorage(ctx, "photos_parts_test"); ph.deleteAllFiles()
        val a = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        val repo = CarRepository(a, ph, files)
        fun part(id: String, name: String, price: Double) = com.avtojournal.data.Part(id = id, recordId = "r", name = name, price = price, quantity = 1.0, shop = "АТЛ")
        suspend fun total() = repo.getRecords("veh").sumOf { it.cost } + repo.observeGarage().first().spent(0)
        repo.saveVehicle(Vehicle(id = "veh", name = "BMW"))
        val names = listOf("Фильтр", "Масло", "Свечи")
        val rec = CarRecord(id = "r", vehicleId = "veh", type = RecordType.PARTS, title = com.avtojournal.data.Purchase.title(names), date = 5000, odometer = 1000, cost = 2750.0, laborCost = 0.0, place = "АТЛ")
        val pics = listOf("f", "s", "").mapIndexed { i, o -> ph.file("w$i.jpg").writeBytes(byteArrayOf(i.toByte())); Photo(id = "w$i", recordId = "r", fileName = "w$i.jpg", createdAt = i.toLong(), partId = o) }
        repo.saveRecord(rec, pics, emptyList(), listOf(part("f", "Фильтр", 350.0), part("o", "Масло", 1500.0), part("s", "Свечи", 900.0)), emptyList())

        val s = repo.partsToStock("r", setOf("s"), "Полка 2", 99L).single()
        assertEquals(listOf<Any?>("Свечи", 900.0, "АТЛ", "Полка 2", 99L), listOf(s.name, s.price, s.shop, s.location, s.returnUntil))
        assertEquals(listOf(1), s.photoFiles().map { ph.file(it).readBytes()[0].toInt() })
        assertEquals("копия чека", listOf(2), s.receiptFiles().map { ph.file(it).readBytes()[0].toInt() })
        val left = repo.getRecord("r")!!
        assertEquals("Фильтр, масло", left.title)
        assertEquals(1850.0, left.cost, 0.0)
        assertEquals(setOf("w0", "w2"), repo.getPhotos("r").map { it.id }.toSet())
        assertEquals("файлы: фильтр, чек, свечи и копия чека", 4, ph.allFileNames().size)
        assertEquals(2750.0, total(), 0.0)
        repo.cleanupOrphanPhotos()
        assertEquals("копия чека — не мусор", 4, ph.allFileNames().size)

        // остальное — тоже в гараж: запись уходит, пробег остаётся
        assertEquals(2, repo.partsToStock("r", setOf("f", "o")).size)
        assertNull(repo.getRecord("r"))
        assertEquals(1000, repo.getReadings("veh").single().odometer)
        assertEquals(2750.0, total(), 0.0)
        // копия и обратно: чек на месте
        val zip = ByteArrayOutputStream().also { BackupManager(ctx, a, ph, files).export(it) }.toByteArray()
        val pb = PhotoStorage(ctx, "photos_parts_b"); pb.deleteAllFiles()
        val b = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        BackupManager(ctx, b, pb, files).import(ByteArrayInputStream(zip), ImportMode.REPLACE)
        assertEquals(a.garageDao().getItems().toSet(), b.garageDao().getItems().toSet())
        b.garageDao().getItems().flatMap { it.allFiles() }.forEach { assertTrue(it, pb.file(it).exists()) }
        a.close(); b.close()
    }

    // ===================== PDF и CSV =====================

    @Test
    fun pdfAndCsv_areGenerated() = runBlocking {
        val app = ctx.applicationContext as AvtoApp
        val c = app.container
        c.db.clearAllTables()
        val v = fillSample(c.db, c.photos, AttachmentStorage(ctx, "files_pdf_test"))

        val pdf = ByteArrayOutputStream()
        PdfReport(c).write(v, ReportOptions(withFuel = true), pdf)
        val bytes = pdf.toByteArray()
        assertTrue("PDF не пустой", bytes.size > 1000)
        assertEquals("%PDF", String(bytes, 0, 4, Charsets.US_ASCII))

        val csv = ByteArrayOutputStream()
        val n = CsvExport(c).write(csv)
        assertEquals(3, n)
        val text = csv.toString(Charsets.UTF_8.name())
        assertTrue(text.contains("Замена масла"))
        assertTrue(text.contains("Масляный фильтр"))
        assertTrue(text.contains("Autodoc"))

        c.db.clearAllTables()
    }
}
