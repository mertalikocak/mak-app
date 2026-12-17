package com.makapp.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelStatsDao {
    @Query("SELECT * FROM channel_stats ORDER BY platform ASC")
    fun observeAll(): Flow<List<ChannelStatsEntity>>

    @Query("SELECT * FROM channel_stats ORDER BY platform ASC")
    suspend fun getAll(): List<ChannelStatsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ChannelStatsEntity>)

    @Query("DELETE FROM channel_stats WHERE platform = :platform")
    suspend fun deleteByPlatform(platform: String)

    @Query("DELETE FROM channel_stats WHERE isDemo = 1")
    suspend fun deleteDemo()

    @Query("DELETE FROM channel_stats")
    suspend fun clearAll()
}

@Dao
interface DailySnapshotDao {
    @Query("SELECT * FROM daily_snapshots ORDER BY dateIso ASC, platform ASC")
    fun observeAll(): Flow<List<DailySnapshotEntity>>

    @Query("SELECT * FROM daily_snapshots ORDER BY dateIso ASC, platform ASC")
    suspend fun getAll(): List<DailySnapshotEntity>

    @Query(
        "SELECT * FROM daily_snapshots WHERE platform = :platform AND dateIso < :beforeDateIso ORDER BY dateIso DESC LIMIT 1"
    )
    suspend fun getLatestBefore(platform: String, beforeDateIso: String): DailySnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<DailySnapshotEntity>)

    @Query("DELETE FROM daily_snapshots")
    suspend fun clearAll()
}

@Dao
interface RecentVideoDao {
    @Query("SELECT * FROM recent_videos ORDER BY publishedAtEpochMs DESC LIMIT 30")
    fun observeRecent(): Flow<List<RecentVideoEntity>>

    @Query("SELECT * FROM recent_videos ORDER BY publishedAtEpochMs DESC LIMIT 30")
    suspend fun getRecent(): List<RecentVideoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<RecentVideoEntity>)

    @Query("DELETE FROM recent_videos WHERE platform = :platform")
    suspend fun deleteByPlatform(platform: String)

    @Query("DELETE FROM recent_videos")
    suspend fun clearAll()
}
