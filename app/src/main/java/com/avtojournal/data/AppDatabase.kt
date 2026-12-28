package com.avtojournal.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Vehicle::class, CarRecord::class, Photo::class, Reminder::class,
        Part::class, MaintenanceItem::class, CarDocument::class, DocumentPhoto::class,
        TireSet::class, OdometerReading::class,
        Place::class, Attachment::class, RecordCode::class, CodeNote::class, Complaint::class,
        Tombstone::class, MyPoint::class,
        StockItem::class, StockOut::class, GarageEntry::class,
    ],
    version = 12,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun recordDao(): RecordDao
    abstract fun photoDao(): PhotoDao
    abstract fun reminderDao(): ReminderDao
    abstract fun partDao(): PartDao
    abstract fun maintenanceDao(): MaintenanceDao
    abstract fun documentDao(): DocumentDao
    abstract fun documentPhotoDao(): DocumentPhotoDao
    abstract fun tireDao(): TireDao
    abstract fun odometerDao(): OdometerDao
    abstract fun placeDao(): PlaceDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun codeDao(): CodeDao
    abstract fun complaintDao(): ComplaintDao
    abstract fun tombstoneDao(): TombstoneDao
    abstract fun pointDao(): PointDao
    abstract fun garageDao(): GarageDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "avtojournal.db")
                .addMigrations(*MIGRATIONS)
                .build()

        /**
         * Версия 1 → 2: ГБО, регламент ТО, запчасти, документы, шины, показания пробега.
         * Старые данные сохраняются.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // --- новые поля ---
                db.execSQL("ALTER TABLE `vehicles` ADD COLUMN `secondFuel` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `vehicles` ADD COLUMN `odometerPromptDays` INTEGER NOT NULL DEFAULT 14")
                db.execSQL("ALTER TABLE `vehicles` ADD COLUMN `baseConsumption` REAL")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `fullTank` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `fuelKind` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `doneItemIds` TEXT NOT NULL DEFAULT ''")

                // --- запчасти ---
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `parts` (`id` TEXT NOT NULL, `recordId` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, `brand` TEXT NOT NULL, `partNumber` TEXT NOT NULL, `shop` TEXT NOT NULL, " +
                        "`price` REAL, `quantity` REAL, `warrantyUntil` INTEGER, `notes` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`recordId`) REFERENCES `records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_parts_recordId` ON `parts` (`recordId`)")

                // --- регламент ---
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `maintenance_items` (`id` TEXT NOT NULL, `vehicleId` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, `intervalKm` INTEGER, `intervalMonths` INTEGER, `enabled` INTEGER NOT NULL, " +
                        "`lastDoneDate` INTEGER, `lastDoneOdometer` INTEGER, `notifyKm` INTEGER NOT NULL, " +
                        "`notifyDays` INTEGER NOT NULL, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_items_vehicleId` ON `maintenance_items` (`vehicleId`)")

                // --- документы ---
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `documents` (`id` TEXT NOT NULL, `vehicleId` TEXT NOT NULL, " +
                        "`type` TEXT NOT NULL, `title` TEXT NOT NULL, `number` TEXT NOT NULL, `issueDate` INTEGER, " +
                        "`expiryDate` INTEGER, `notifyDays` INTEGER NOT NULL, `notes` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_documents_vehicleId` ON `documents` (`vehicleId`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `document_photos` (`id` TEXT NOT NULL, `documentId` TEXT NOT NULL, " +
                        "`fileName` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_photos_documentId` ON `document_photos` (`documentId`)")

                // --- шины ---
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tires` (`id` TEXT NOT NULL, `vehicleId` TEXT NOT NULL, " +
                        "`season` TEXT NOT NULL, `brand` TEXT NOT NULL, `model` TEXT NOT NULL, `size` TEXT NOT NULL, " +
                        "`dotYear` INTEGER, `storage` TEXT NOT NULL, `treadMm` REAL, `installed` INTEGER NOT NULL, " +
                        "`installedDate` INTEGER, `installedOdometer` INTEGER, `kmDriven` INTEGER NOT NULL, " +
                        "`notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tires_vehicleId` ON `tires` (`vehicleId`)")

                // --- показания пробега ---
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `odometer_readings` (`id` TEXT NOT NULL, `vehicleId` TEXT NOT NULL, " +
                        "`date` INTEGER NOT NULL, `odometer` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_odometer_readings_vehicleId` ON `odometer_readings` (`vehicleId`)")
            }
        }
    
        /**
         * Версия 2 → 3: справочник мест, файлы, коды ошибок, валюта, работа/запчасти,
         * паспорт машины, наборы запчастей, разовые пункты регламента (бывшие напоминания).
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `vehicles` ADD COLUMN `passportJson` TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE `records` ADD COLUMN `laborCost` REAL")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `currency` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `amountOriginal` REAL")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `rate` REAL")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `diagSystem` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `diagTool` TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE `maintenance_items` ADD COLUMN `oneTime` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `maintenance_items` ADD COLUMN `dueDate` INTEGER")
                db.execSQL("ALTER TABLE `maintenance_items` ADD COLUMN `dueOdometer` INTEGER")
                db.execSQL("ALTER TABLE `maintenance_items` ADD COLUMN `done` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `maintenance_items` ADD COLUMN `kitJson` TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `places` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`phone` TEXT NOT NULL, `address` TEXT NOT NULL, `notes` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `attachments` (`id` TEXT NOT NULL, `ownerId` TEXT NOT NULL, " +
                        "`fileName` TEXT NOT NULL, `originalName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `size` INTEGER NOT NULL, " +
                        "`description` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_ownerId` ON `attachments` (`ownerId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `record_codes` (`id` TEXT NOT NULL, `recordId` TEXT NOT NULL, " +
                        "`code` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`recordId`) REFERENCES `records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_record_codes_recordId` ON `record_codes` (`recordId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_record_codes_code` ON `record_codes` (`code`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `code_notes` (`id` TEXT NOT NULL, `code` TEXT NOT NULL, " +
                        "`vehicleId` TEXT NOT NULL, `description` TEXT NOT NULL, `notes` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_code_notes_code` ON `code_notes` (`code`)")

                // Напоминания становятся разовыми пунктами регламента
                db.execSQL(
                    "INSERT OR IGNORE INTO `maintenance_items` (`id`, `vehicleId`, `title`, `intervalKm`, `intervalMonths`, " +
                        "`enabled`, `lastDoneDate`, `lastDoneOdometer`, `notifyKm`, `notifyDays`, `notes`, `createdAt`, " +
                        "`updatedAt`, `oneTime`, `dueDate`, `dueOdometer`, `done`, `kitJson`) " +
                        "SELECT `id`, `vehicleId`, `title`, NULL, NULL, 1, NULL, NULL, 500, 3, `notes`, `createdAt`, " +
                        "`updatedAt`, 1, `dueDate`, `dueOdometer`, `done`, '' FROM `reminders`"
                )
                db.execSQL("DELETE FROM `reminders`")
            }
        }
    
        /** Версия 3 → 4: объём бака у машины, отметка «пропустил прошлую заправку». */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `vehicles` ADD COLUMN `tankVolume` REAL")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `missedPrevious` INTEGER NOT NULL DEFAULT 0")
            }
        }
    
        /** Версия 4 → 5: жалобы к мастеру. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `complaints` (`id` TEXT NOT NULL, `vehicleId` TEXT NOT NULL, `text` TEXT NOT NULL, " +
                        "`date` INTEGER NOT NULL, `odometer` INTEGER, `resolved` INTEGER NOT NULL, `resolvedRecordId` TEXT, " +
                        "`resolvedDate` INTEGER, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_complaints_vehicleId` ON `complaints` (`vehicleId`)")
            }
        }
    
        /** Версия 5 → 6: способ оплаты у записи. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `records` ADD COLUMN `paymentMethod` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Версия 6 → 7: мои места связываются с точками общей карты. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `places` ADD COLUMN `mapId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `places` ADD COLUMN `lat` REAL")
                db.execSQL("ALTER TABLE `places` ADD COLUMN `lon` REAL")
            }
        }

        /** Версия 7 → 8: «надгробия» удалённых записей (для честного «Объединить» из копии). */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tombstones` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`deletedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        /** Версия 8 → 9: мои точки на карте; запись знает мастера по id и место на тот день; гарантия на работу. */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `my_points` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `lat` REAL NOT NULL, " +
                        "`lon` REAL NOT NULL, `notes` TEXT NOT NULL, `vehicleIds` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("ALTER TABLE `places` ADD COLUMN `pointId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `places` ADD COLUMN `movesJson` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `placeId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `pointId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `placeWhere` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `records` ADD COLUMN `workWarrantyUntil` INTEGER")
            }
        }

        /** Версия 9 → 10: «Мой гараж» — склад, что ушло со склада, общие расходы / «Купить» / заметки. */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `parts` ADD COLUMN `stockId` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `stock_items` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT NOT NULL, " +
                        "`partNumber` TEXT NOT NULL, `price` REAL NOT NULL, `quantity` REAL NOT NULL, `unit` TEXT NOT NULL, `shop` TEXT NOT NULL, " +
                        "`boughtAt` INTEGER NOT NULL, `vehicleIds` TEXT NOT NULL, `location` TEXT NOT NULL, `returnUntil` INTEGER, " +
                        "`photoFile` TEXT, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `stock_outs` (`id` TEXT NOT NULL, `itemId` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`quantity` REAL NOT NULL, `amount` REAL NOT NULL, `date` INTEGER NOT NULL, `note` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_outs_itemId` ON `stock_outs` (`itemId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `garage_entries` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                        "`text` TEXT NOT NULL, `vehicleId` TEXT NOT NULL, `amount` REAL NOT NULL, `date` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_garage_entries_kind` ON `garage_entries` (`kind`)")
            }
        }

        /** Версия 10 → 11: у детали на складе несколько фото и гарантия. */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `stock_items` ADD COLUMN `morePhotos` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `stock_items` ADD COLUMN `warrantyUntil` INTEGER")
            }
        }

        /** Версия 11 → 12: у каждой детали свои фото, чек — отдельно. */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `photos` ADD COLUMN `partId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `stock_items` ADD COLUMN `receiptPhotos` TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * Все переходы по порядку. ПРАВИЛО: записи людей при обновлении не стираем — никакого
         * fallbackToDestructiveMigration. Новая версия базы = новый переход здесь + данные новых таблиц
         * в DatabaseTest.seedVersion (тест проверяет обновление с КАЖДОЙ старой версии).
         */
        val MIGRATIONS = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
            MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12,
        )
    }
}
