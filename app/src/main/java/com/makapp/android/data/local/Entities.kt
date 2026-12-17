package com.makapp.android.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.makapp.android.core.model.ChannelStats
import com.makapp.android.core.model.DailySnapshot
import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.RecentVideo

@Entity(tableName = "channel_stats")
data class ChannelStatsEntity(
    @PrimaryKey
    val platform: String,
    val handle: String,
    val displayName: String,
    val followers: Long,
    val totalViews: Long,
    val totalLikes: Long,
    val followerDelta: Long,
    val viewsDelta: Long,
    val likesDelta: Long,
    val updatedAtEpochMs: Long,
    val isDemo: Boolean,
)

@Entity(
    tableName = "daily_snapshots",
    primaryKeys = ["dateIso", "platform"],
)
data class DailySnapshotEntity(
    val dateIso: String,
    val platform: String,
    val views: Long,
    val followers: Long,
    val likes: Long,
)

@Entity(tableName = "recent_videos")
data class RecentVideoEntity(
    @PrimaryKey
    val id: String,
    val platform: String,
    val title: String,
    val views: Long,
    val likes: Long,
    val comments: Long,
    val publishedAtEpochMs: Long,
    val url: String?,
)

fun ChannelStatsEntity.toDomain(): ChannelStats? {
    val parsedPlatform = runCatching { PlatformType.valueOf(platform) }.getOrNull() ?: return null
    return ChannelStats(
        platform = parsedPlatform,
        handle = handle,
        displayName = displayName,
        followers = followers,
        totalViews = totalViews,
        totalLikes = totalLikes,
        followerDelta = followerDelta,
        viewsDelta = viewsDelta,
        likesDelta = likesDelta,
        updatedAtEpochMs = updatedAtEpochMs,
        isDemo = isDemo,
    )
}

fun ChannelStats.toEntity(): ChannelStatsEntity = ChannelStatsEntity(
    platform = platform.name,
    handle = handle,
    displayName = displayName,
    followers = followers,
    totalViews = totalViews,
    totalLikes = totalLikes,
    followerDelta = followerDelta,
    viewsDelta = viewsDelta,
    likesDelta = likesDelta,
    updatedAtEpochMs = updatedAtEpochMs,
    isDemo = isDemo,
)

fun DailySnapshotEntity.toDomain(): DailySnapshot? {
    val parsedPlatform = runCatching { PlatformType.valueOf(platform) }.getOrNull() ?: return null
    return DailySnapshot(
        dateIso = dateIso,
        platform = parsedPlatform,
        views = views,
        followers = followers,
        likes = likes,
    )
}

fun DailySnapshot.toEntity(): DailySnapshotEntity = DailySnapshotEntity(
    dateIso = dateIso,
    platform = platform.name,
    views = views,
    followers = followers,
    likes = likes,
)

fun RecentVideoEntity.toDomain(): RecentVideo? {
    val parsedPlatform = runCatching { PlatformType.valueOf(platform) }.getOrNull() ?: return null
    return RecentVideo(
        id = id,
        platform = parsedPlatform,
        title = title,
        views = views,
        likes = likes,
        comments = comments,
        publishedAtEpochMs = publishedAtEpochMs,
        url = url,
    )
}

fun RecentVideo.toEntity(): RecentVideoEntity = RecentVideoEntity(
    id = id,
    platform = platform.name,
    title = title,
    views = views,
    likes = likes,
    comments = comments,
    publishedAtEpochMs = publishedAtEpochMs,
    url = url,
)
