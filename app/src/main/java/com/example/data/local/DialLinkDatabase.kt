package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SipAccountEntity::class, CallLogEntity::class, ContactEntity::class],
    version = 1,
    exportSchema = false
)
abstract class DialLinkDatabase : RoomDatabase() {
    abstract fun dialLinkDao(): DialLinkDao

    companion object {
        @Volatile
        private var INSTANCE: DialLinkDatabase? = null

        fun getInstance(context: Context): DialLinkDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DialLinkDatabase::class.java,
                    "diallink.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
