package com.makapp.android.data.remote

import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.RecentVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.util.concurrent.TimeUnit

class YouTubeApiClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val baseUrl: HttpUrl = "https://www.googleapis.com/youtube/v3".toHttpUrl(),
) : YouTubeDataSource {

    override suspend fun fetchChannel(apiKey: String, channelInput: String): RemoteFetchResult =
        withContext(Dispatchers.IO) {
            val trimmedKey = apiKey.trim()
            val normalized = normalizeChannelInput(channelInput)
            if (trimmedKey.isBlank()) {
                return@withContext RemoteFetchResult.Error("YouTube API anahtarı boş olamaz.")
            }
            if (normalized.value.isBlank()) {
                return@withContext RemoteFetchResult.Error("YouTube kanal kimliği veya kullanıcı adı boş olamaz.")
            }

            val channelOutcome = when (normalized.kind) {
                ChannelQueryKind.ID -> fetchChannelByParam(trimmedKey, "id", normalized.value)
                ChannelQueryKind.HANDLE -> {
                    val byHandle = fetchChannelByParam(trimmedKey, "forHandle", normalized.value)
                    if (byHandle is ChannelLookupResult.Empty) {
                        fetchChannelByParam(trimmedKey, "forUsername", normalized.value)
                    } else {
                        byHandle
                    }
                }
                ChannelQueryKind.USERNAME -> fetchChannelByParam(trimmedKey, "forUsername", normalized.value)
            }

            val channelItem = when (channelOutcome) {
                is ChannelLookupResult.Found -> channelOutcome.channel
                is ChannelLookupResult.Empty -> {
                    return@withContext RemoteFetchResult.Error("YouTube kanalı bulunamadı: ${channelInput.trim()}")
                }
                is ChannelLookupResult.Failed -> {
                    return@withContext RemoteFetchResult.Error(channelOutcome.message)
                }
            }

            val uploadsPlaylistId = channelItem.uploadsPlaylistId
            val recentVideos = if (!uploadsPlaylistId.isNullOrBlank()) {
                when (val idsResult = fetchPlaylistVideoIds(trimmedKey, uploadsPlaylistId)) {
                    is VideoIdsResult.Success -> {
                        if (idsResult.ids.isEmpty()) {
                            emptyList()
                        } else {
                            when (val videosResult = fetchVideosDetails(trimmedKey, idsResult.ids)) {
                                is VideosResult.Success -> videosResult.videos
                                is VideosResult.Failed -> emptyList()
                            }
                        }
                    }
                    is VideoIdsResult.Failed -> emptyList()
                }
            } else {
                emptyList()
            }

            val totalLikes = recentVideos.sumOf { it.likes }
            val handleText = formatHandle(channelItem.customUrl, normalized.value)
            RemoteFetchResult.Success(
                RemoteChannelData(
                    platform = PlatformType.YOUTUBE,
                    handle = handleText,
                    displayName = channelItem.title.ifBlank { handleText },
                    followers = channelItem.subscriberCount,
                    totalViews = channelItem.viewCount,
                    totalLikes = totalLikes,
                    recentVideos = recentVideos,
                )
            )
        }

    private fun fetchChannelByParam(
        apiKey: String,
        paramName: String,
        paramValue: String,
    ): ChannelLookupResult {
        val url = baseUrl.newBuilder()
            .addPathSegment("channels")
            .addQueryParameter("part", "snippet,statistics,contentDetails")
            .addQueryParameter(paramName, paramValue)
            .addQueryParameter("key", apiKey)
            .build()

        return when (val httpResult = executeGet(url)) {
            is HttpCallResult.Success -> parseChannelResponse(httpResult.body)
            is HttpCallResult.Error -> ChannelLookupResult.Failed(httpResult.message)
        }
    }

    private fun fetchPlaylistVideoIds(
        apiKey: String,
        playlistId: String,
    ): VideoIdsResult {
        val url = baseUrl.newBuilder()
            .addPathSegment("playlistItems")
            .addQueryParameter("part", "contentDetails")
            .addQueryParameter("maxResults", "10")
            .addQueryParameter("playlistId", playlistId)
            .addQueryParameter("key", apiKey)
            .build()

        return when (val httpResult = executeGet(url)) {
            is HttpCallResult.Success -> parsePlaylistItemsResponse(httpResult.body)
            is HttpCallResult.Error -> VideoIdsResult.Failed(httpResult.message)
        }
    }

    private fun fetchVideosDetails(
        apiKey: String,
        videoIds: List<String>,
    ): VideosResult {
        val url = baseUrl.newBuilder()
            .addPathSegment("videos")
            .addQueryParameter("part", "snippet,statistics")
            .addQueryParameter("id", videoIds.take(10).joinToString(","))
            .addQueryParameter("key", apiKey)
            .build()

        return when (val httpResult = executeGet(url)) {
            is HttpCallResult.Success -> parseVideosResponse(httpResult.body)
            is HttpCallResult.Error -> VideosResult.Failed(httpResult.message)
        }
    }

    private fun executeGet(url: HttpUrl): HttpCallResult {
        val request = Request.Builder()
            .url(url)
            .get()
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    HttpCallResult.Success(body)
                } else {
                    HttpCallResult.Error(parseYouTubeError(response.code, body))
                }
            }
        } catch (_: SocketTimeoutException) {
            HttpCallResult.Error("YouTube yanıt süresi doldu. Lütfen tekrar deneyin.")
        } catch (_: IOException) {
            HttpCallResult.Error("YouTube bağlantısı kurulamadı. İnternet bağlantınızı kontrol edin.")
        }
    }

    internal fun parseChannelResponse(responseBody: String): ChannelLookupResult {
        val dto = try {
            json.decodeFromString<YouTubeChannelListResponse>(responseBody)
        } catch (_: Exception) {
            return ChannelLookupResult.Failed("YouTube kanal yanıtı okunamadı.")
        }

        val item = dto.items.firstOrNull() ?: return ChannelLookupResult.Empty
        val title = item.snippet?.title?.trim().orEmpty()
        val customUrl = item.snippet?.customUrl?.trim()
        val subscribers = item.statistics?.subscriberCount?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val views = item.statistics?.viewCount?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val uploadsPlaylistId = item.contentDetails?.relatedPlaylists?.uploads?.trim()

        return ChannelLookupResult.Found(
            ParsedYouTubeChannel(
                id = item.id,
                title = title,
                customUrl = customUrl,
                subscriberCount = subscribers,
                viewCount = views,
                uploadsPlaylistId = uploadsPlaylistId,
            )
        )
    }

    internal fun parsePlaylistItemsResponse(responseBody: String): VideoIdsResult {
        val dto = try {
            json.decodeFromString<YouTubePlaylistItemListResponse>(responseBody)
        } catch (_: Exception) {
            return VideoIdsResult.Failed("YouTube yükleme listesi okunamadı.")
        }
        val ids = dto.items
            .mapNotNull { it.contentDetails?.videoId?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
        return VideoIdsResult.Success(ids)
    }

    internal fun parseVideosResponse(responseBody: String): VideosResult {
        val dto = try {
            json.decodeFromString<YouTubeVideoListResponse>(responseBody)
        } catch (_: Exception) {
            return VideosResult.Failed("YouTube video detayları okunamadı.")
        }

        val videos = dto.items.mapNotNull { item ->
            val videoId = item.id.trim()
            if (videoId.isEmpty()) return@mapNotNull null
            val title = item.snippet?.title?.trim().orEmpty().ifBlank { "YouTube videosu" }
            val publishedMs = item.snippet?.publishedAt?.let(::parseIsoInstantToEpochMs) ?: 0L
            val views = item.statistics?.viewCount?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val likes = item.statistics?.likeCount?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val comments = item.statistics?.commentCount?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            RecentVideo(
                id = "yt_$videoId",
                platform = PlatformType.YOUTUBE,
                title = title,
                views = views,
                likes = likes,
                comments = comments,
                publishedAtEpochMs = publishedMs,
                url = "https://www.youtube.com/watch?v=$videoId",
            )
        }.sortedByDescending { it.publishedAtEpochMs }

        return VideosResult.Success(videos)
    }

    internal fun parseYouTubeError(statusCode: Int, responseBody: String): String {
        val errorDto = runCatching {
            json.decodeFromString<YouTubeErrorEnvelope>(responseBody)
        }.getOrNull()

        val reasons = errorDto?.error?.errors.orEmpty().mapNotNull { it.reason }
        val apiMessage = errorDto?.error?.message.orEmpty()

        return when {
            reasons.any { it.equals("keyInvalid", ignoreCase = true) } ||
                apiMessage.contains("API key not valid", ignoreCase = true) ->
                "YouTube API anahtarı geçersiz."
            reasons.any {
                it.equals("quotaExceeded", ignoreCase = true) ||
                    it.equals("dailyLimitExceeded", ignoreCase = true)
            } -> "YouTube API günlük kotası doldu."
            statusCode == 400 -> "YouTube isteği geçersiz (HTTP 400)."
            statusCode == 401 -> "YouTube API yetkilendirme hatası (HTTP 401)."
            statusCode == 403 -> "YouTube API erişimi reddedildi (HTTP 403)."
            statusCode == 404 -> "YouTube kanalı bulunamadı (HTTP 404)."
            statusCode == 429 -> "YouTube API istek sınırı aşıldı. Daha sonra tekrar deneyin."
            statusCode in 500..599 -> "YouTube sunucu hatası (HTTP $statusCode)."
            else -> "YouTube hatası (HTTP $statusCode)."
        }
    }

    internal enum class ChannelQueryKind { ID, HANDLE, USERNAME }
    internal data class NormalizedChannelInput(val kind: ChannelQueryKind, val value: String)

    internal fun normalizeChannelInput(rawInput: String): NormalizedChannelInput {
        val trimmed = rawInput.trim().trimEnd('/')
        if (trimmed.isEmpty()) return NormalizedChannelInput(ChannelQueryKind.HANDLE, "")

        val extracted = when {
            trimmed.contains("youtube.com/channel/", ignoreCase = true) ->
                trimmed.substringAfter("youtube.com/channel/", "").substringBefore('/').substringBefore('?')
            trimmed.contains("youtube.com/@", ignoreCase = true) ->
                "@" + trimmed.substringAfter("youtube.com/@", "").substringBefore('/').substringBefore('?')
            trimmed.contains("youtube.com/user/", ignoreCase = true) ->
                return NormalizedChannelInput(
                    ChannelQueryKind.USERNAME,
                    trimmed.substringAfter("youtube.com/user/", "").substringBefore('/').substringBefore('?'),
                )
            trimmed.contains("youtube.com/c/", ignoreCase = true) ->
                trimmed.substringAfter("youtube.com/c/", "").substringBefore('/').substringBefore('?')
            else -> trimmed
        }.trim()

        return if (extracted.startsWith("UC") && !extracted.contains(" ") && extracted.length >= 12) {
            NormalizedChannelInput(ChannelQueryKind.ID, extracted)
        } else {
            NormalizedChannelInput(ChannelQueryKind.HANDLE, extracted.removePrefix("@"))
        }
    }

    private fun formatHandle(customUrl: String?, fallback: String): String {
        val candidate = customUrl?.takeIf { it.isNotBlank() } ?: fallback
        return if (candidate.startsWith("@") || candidate.startsWith("UC")) {
            candidate
        } else {
            "@$candidate"
        }
    }

    private fun parseIsoInstantToEpochMs(iso: String): Long {
        return runCatching { Instant.parse(iso.trim()).toEpochMilli() }.getOrDefault(0L)
    }

    internal data class ParsedYouTubeChannel(
        val id: String,
        val title: String,
        val customUrl: String?,
        val subscriberCount: Long,
        val viewCount: Long,
        val uploadsPlaylistId: String?,
    )

    internal sealed interface ChannelLookupResult {
        data class Found(val channel: ParsedYouTubeChannel) : ChannelLookupResult
        data object Empty : ChannelLookupResult
        data class Failed(val message: String) : ChannelLookupResult
    }

    internal sealed interface VideoIdsResult {
        data class Success(val ids: List<String>) : VideoIdsResult
        data class Failed(val message: String) : VideoIdsResult
    }

    internal sealed interface VideosResult {
        data class Success(val videos: List<RecentVideo>) : VideosResult
        data class Failed(val message: String) : VideosResult
    }

    private sealed interface HttpCallResult {
        data class Success(val body: String) : HttpCallResult
        data class Error(val message: String) : HttpCallResult
    }

    @Serializable
    private data class YouTubeChannelListResponse(
        val items: List<YouTubeChannelItem> = emptyList(),
    )

    @Serializable
    private data class YouTubeChannelItem(
        val id: String = "",
        val snippet: YouTubeChannelSnippet? = null,
        val statistics: YouTubeChannelStatistics? = null,
        val contentDetails: YouTubeChannelContentDetails? = null,
    )

    @Serializable
    private data class YouTubeChannelSnippet(
        val title: String? = null,
        val customUrl: String? = null,
    )

    @Serializable
    private data class YouTubeChannelStatistics(
        val subscriberCount: String? = null,
        val viewCount: String? = null,
    )

    @Serializable
    private data class YouTubeChannelContentDetails(
        val relatedPlaylists: YouTubeRelatedPlaylists? = null,
    )

    @Serializable
    private data class YouTubeRelatedPlaylists(
        val uploads: String? = null,
    )

    @Serializable
    private data class YouTubePlaylistItemListResponse(
        val items: List<YouTubePlaylistItem> = emptyList(),
    )

    @Serializable
    private data class YouTubePlaylistItem(
        val contentDetails: YouTubePlaylistItemContentDetails? = null,
    )

    @Serializable
    private data class YouTubePlaylistItemContentDetails(
        val videoId: String? = null,
    )

    @Serializable
    private data class YouTubeVideoListResponse(
        val items: List<YouTubeVideoItem> = emptyList(),
    )

    @Serializable
    private data class YouTubeVideoItem(
        val id: String = "",
        val snippet: YouTubeVideoSnippet? = null,
        val statistics: YouTubeVideoStatistics? = null,
    )

    @Serializable
    private data class YouTubeVideoSnippet(
        val title: String? = null,
        val publishedAt: String? = null,
    )

    @Serializable
    private data class YouTubeVideoStatistics(
        val viewCount: String? = null,
        val likeCount: String? = null,
        val commentCount: String? = null,
    )

    @Serializable
    private data class YouTubeErrorEnvelope(
        val error: YouTubeErrorBody? = null,
    )

    @Serializable
    private data class YouTubeErrorBody(
        val code: Int? = null,
        val message: String? = null,
        val errors: List<YouTubeErrorDetail> = emptyList(),
    )

    @Serializable
    private data class YouTubeErrorDetail(
        val reason: String? = null,
        @SerialName("message")
        val detailMessage: String? = null,
    )

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
