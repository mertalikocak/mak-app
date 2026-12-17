package com.makapp.android.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ChannelStatsEntity::class,
        DailySnapshotEntity::class,
        RecentVideoEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class MakAppDatabase : RoomDatabase() {
    abstract fun channelStatsDao(): ChannelStatsDao
    abstract fun dailySnapshotDao(): DailySnapshotDao
    abstract fun recentVideoDao(): RecentVideoDao

    companion object {
        @Volatile
        private var instance: MakAppDatabase? = null

        fun getInstance(context: Context): MakAppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MakAppDatabase::class.java,
                    "makapp.db",
                ).build().also { instance = it }
            }
        }
    }
}
