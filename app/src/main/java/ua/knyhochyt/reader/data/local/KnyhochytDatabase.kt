package ua.knyhochyt.reader.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BookEntity::class,
        GlobalReaderStyleEntity::class,
        CustomTabEntity::class,
        BookCustomTabCrossRef::class,
    ],
    version = 5,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class KnyhochytDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun readerStyleDao(): ReaderStyleDao
    abstract fun customTabDao(): CustomTabDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN description TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN publishYear TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN genre TEXT")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_tabs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `book_custom_tabs` (
                        `bookId` INTEGER NOT NULL,
                        `tabId` INTEGER NOT NULL,
                        PRIMARY KEY(`bookId`, `tabId`),
                        FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`tabId`) REFERENCES `custom_tabs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_book_custom_tabs_bookId` ON `book_custom_tabs` (`bookId`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_book_custom_tabs_tabId` ON `book_custom_tabs` (`tabId`)",
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE books ADD COLUMN addedAtLaunchCount INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE books ADD COLUMN currentCharOffset INTEGER NOT NULL DEFAULT -1",
                )
            }
        }

        @Volatile
        private var instance: KnyhochytDatabase? = null

        fun getInstance(context: Context): KnyhochytDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    KnyhochytDatabase::class.java,
                    "knyhochyt_reader.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
