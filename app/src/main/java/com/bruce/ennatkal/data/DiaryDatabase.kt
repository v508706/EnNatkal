package com.bruce.ennatkal.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(entities = [Entry::class], version = 1, exportSchema = true)
abstract class DiaryDatabase : RoomDatabase() {
    abstract fun entries(): EntryDao

    companion object {
        const val FILE_NAME = "ennatkal.db"

        @Volatile private var nativeLoaded = false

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
                .build()
            // Force the file open now so a wrong key fails here, not later in the UI.
            db.openHelper.writableDatabase
            return db
        }
    }
}
