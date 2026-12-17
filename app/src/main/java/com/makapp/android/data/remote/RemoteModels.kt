package com.makapp.android.data.remote

import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.RecentVideo

data class RemoteChannelData(
    val platform: PlatformType,
    val handle: String,
    val displayName: String,
    val followers: Long,
    val totalViews: Long,
    val totalLikes: Long,
    val recentVideos: List<RecentVideo>,
)

sealed interface RemoteFetchResult {
    data class Success(val data: RemoteChannelData) : RemoteFetchResult
    data class Error(val message: String) : RemoteFetchResult
}

fun interface YouTubeDataSource {
    suspend fun fetchChannel(apiKey: String, channelInput: String): RemoteFetchResult
}

fun interface InstagramDataSource {
    suspend fun fetchProfile(token: String, username: String): RemoteFetchResult
}

fun interface TikTokDataSource {
    suspend fun fetchProfile(token: String, username: String): RemoteFetchResult
}
