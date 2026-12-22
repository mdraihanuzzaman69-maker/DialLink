package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [SipAccountEntity::class, CallLogEntity::class, ContactEntity::class],
    version = 2,
    exportSchema = false
)
abstract class DialLinkDatabase : RoomDatabase() {
    abstract fun dialLinkDao(): DialLinkDao

    companion object {
        @Volatile
        private var INSTANCE: DialLinkDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sip_accounts ADD COLUMN portalUrl TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): DialLinkDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DialLinkDatabase::class.java,
                    "diallink.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
