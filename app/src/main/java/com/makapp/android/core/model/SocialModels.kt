package com.makapp.android.core.model

enum class PlatformType(val displayName: String) {
    YOUTUBE("YouTube"),
    INSTAGRAM("Instagram"),
    TIKTOK("TikTok"),
}

data class ChannelStats(
    val platform: PlatformType,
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

data class DailySnapshot(
    val dateIso: String,
    val platform: PlatformType,
    val views: Long,
    val followers: Long,
    val likes: Long,
)

data class RecentVideo(
    val id: String,
    val platform: PlatformType,
    val title: String,
    val views: Long,
    val likes: Long,
    val comments: Long,
    val publishedAtEpochMs: Long,
    val url: String?,
)

data class SocialDashboardState(
    val channels: List<ChannelStats> = emptyList(),
    val snapshots: List<DailySnapshot> = emptyList(),
    val recentVideos: List<RecentVideo> = emptyList(),
    val totalViews: Long = 0L,
    val totalViewsDelta: Long = 0L,
    val totalFollowers: Long = 0L,
    val totalFollowersDelta: Long = 0L,
    val totalLikes: Long = 0L,
    val totalLikesDelta: Long = 0L,
    val isDemoMode: Boolean = true,
    val isRefreshing: Boolean = false,
    val lastSyncedAtEpochMs: Long? = null,
    val errorMessage: String? = null,
)

data class AppSettings(
    val youtubeApiKey: String = "",
    val youtubeChannelInput: String = "",
    val apifyToken: String = "",
    val instagramUsername: String = "",
    val tiktokUsername: String = "",
    val syncIntervalHours: Int = 2,
    val firebaseProjectId: String = "",
    val firebaseApiKey: String = "",
    val instagramAccessToken: String = "",
    val instagramAccountId: String = "",
    val tiktokClientKey: String = "",
    val tiktokClientSecret: String = "",
    val tiktokAccessToken: String = "",
    val tiktokRefreshToken: String = "",
    val tiktokTokenExpiresAtEpochMs: Long = 0L,
    val walletReminderEnabled: Boolean = false,
    val walletReminderHour: Int = 21,
    val walletReminderMinute: Int = 0,
)

sealed interface SyncResult {
    data object Success : SyncResult
    data class Partial(val message: String) : SyncResult
    data class Error(val message: String) : SyncResult
}
