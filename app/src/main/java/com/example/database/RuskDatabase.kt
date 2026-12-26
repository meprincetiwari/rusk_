package com.example.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        NetworkConnectionEntity::class,
        HostKeyEntity::class,
        TransferTaskEntity::class,
        TrashEntryEntity::class,
        BookmarkEntity::class,
        RecentEntryEntity::class,
        SafGrantEntity::class,
        LocationPreferenceEntity::class,
        FileIndexEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class RuskDatabase : RoomDatabase() {
    abstract fun dao(): RuskDao

    companion object {
        @Volatile
        private var INSTANCE: RuskDatabase? = null

        fun getInstance(context: Context): RuskDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RuskDatabase::class.java,
                    "rusk_database"
                )
                    .fallbackToDestructiveMigration(false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
