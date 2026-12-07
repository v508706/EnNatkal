package com.bruce.ennatkal.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [Entry::class, AudioClip::class, AppSecret::class, Transcript::class, DictEntry::class, Kv::class],
    version = 3,
    exportSchema = true,
)
abstract class DiaryDatabase : RoomDatabase() {
    abstract fun entries(): EntryDao
    abstract fun clips(): AudioClipDao
    abstract fun secrets(): SecretDao
    abstract fun transcripts(): TranscriptDao
    abstract fun dictionary(): DictionaryDao
    abstract fun kv(): KvDao

    companion object {
        const val FILE_NAME = "ennatkal.db"

        @Volatile private var nativeLoaded = false

        /** M1 → M2: voice clips + in-database secrets. Keeps every existing entry. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `audio_clips` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`entryId` INTEGER NOT NULL, `fileName` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`entryId`) REFERENCES `entries`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_audio_clips_entryId` ON `audio_clips` (`entryId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `app_secrets` (" +
                        "`name` TEXT NOT NULL, `value` BLOB NOT NULL, PRIMARY KEY(`name`))"
                )
            }
        }

        /** M2 → M3: transcripts, auto-correct dictionary, private settings. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `transcripts` (" +
                        "`clipId` INTEGER NOT NULL, `machineText` TEXT NOT NULL, `text` TEXT NOT NULL, " +
                        "`segments` TEXT NOT NULL, `model` TEXT NOT NULL, `language` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `edited` INTEGER NOT NULL, PRIMARY KEY(`clipId`), " +
                        "FOREIGN KEY(`clipId`) REFERENCES `audio_clips`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `dictionary` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`wrong` TEXT NOT NULL, `right` TEXT NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `kv` (" +
                        "`name` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`name`))"
                )
            }
        }

        /**
         * Opens the SQLCipher-encrypted database (AES-256). The passphrase is a random
         * 32-byte key that only exists unwrapped in memory after the user unlocks.
         */
        fun open(context: Context, passphrase: ByteArray): DiaryDatabase {
            if (!nativeLoaded) {
                System.loadLibrary("sqlcipher")
                nativeLoaded = true
            }
            val factory = SupportOpenHelperFactory(passphrase.copyOf())
            val db = Room.databaseBuilder(context, DiaryDatabase::class.java, FILE_NAME)
                .openHelperFactory(factory)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
            // Force the file open now so a wrong key fails here, not later in the UI.
            db.openHelper.writableDatabase
            return db
        }
    }
}
