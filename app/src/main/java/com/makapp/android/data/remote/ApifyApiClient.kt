package com.makapp.android.data.remote

import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.RecentVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.util.concurrent.TimeUnit

class ApifyApiClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val baseUrl: HttpUrl = "https://api.apify.com/v2".toHttpUrl(),
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {

    suspend fun fetchInstagramProfile(token: String, username: String): RemoteFetchResult =
        withContext(Dispatchers.IO) {
            val cleanToken = token.trim()
            val cleanUsername = cleanInstagramUsername(username)
            if (cleanToken.isBlank()) {
                return@withContext RemoteFetchResult.Error("Apify token boş olamaz.")
            }
            if (cleanUsername.isBlank()) {
                return@withContext RemoteFetchResult.Error("Instagram kullanıcı adı boş olamaz.")
            }

            val payload = buildJsonObject {
                put("usernames", buildJsonArray { add(JsonPrimitive(cleanUsername)) })
            }.toString()

            val url = baseUrl.newBuilder()
                .addPathSegment("acts")
                .addPathSegment("apify~instagram-profile-scraper")
                .addPathSegment("run-sync-get-dataset-items")
                .addQueryParameter("token", cleanToken)
                .build()

            when (val httpResult = executePost(url, payload, "Instagram")) {
                is HttpCallResult.Success -> {
                    val parsed = parseInstagramResponse(httpResult.body, cleanUsername)
                    if (parsed is RemoteFetchResult.Success && parsed.data.totalViews == 0L) {
                        val reels = fetchInstagramReels(cleanToken, cleanUsername)
                        if (reels.isNotEmpty()) {
                            RemoteFetchResult.Success(mergeInstagramProfileWithReels(parsed.data, reels))
                        } else {
                            parsed
                        }
                    } else {
                        parsed
                    }
                }
                is HttpCallResult.Error -> RemoteFetchResult.Error(httpResult.message)
            }
        }

    suspend fun fetchTikTokProfile(token: String, username: String): RemoteFetchResult =
        withContext(Dispatchers.IO) {
            val cleanToken = token.trim()
            val cleanUsername = cleanTikTokUsername(username)
            if (cleanToken.isBlank()) {
                return@withContext RemoteFetchResult.Error("Apify token boş olamaz.")
            }
            if (cleanUsername.isBlank()) {
                return@withContext RemoteFetchResult.Error("TikTok kullanıcı adı boş olamaz.")
            }

            val payload = buildJsonObject {
                put("profiles", buildJsonArray { add(JsonPrimitive(cleanUsername)) })
                put("resultsPerPage", 10)
            }.toString()

            val url = baseUrl.newBuilder()
                .addPathSegment("acts")
                .addPathSegment("clockworks~tiktok-profile-scraper")
                .addPathSegment("run-sync-get-dataset-items")
                .addQueryParameter("token", cleanToken)
                .build()

            when (val httpResult = executePost(url, payload, "TikTok")) {
                is HttpCallResult.Success -> parseTikTokResponse(httpResult.body, cleanUsername)
                is HttpCallResult.Error -> RemoteFetchResult.Error(httpResult.message)
            }
        }

    fun asInstagramDataSource(): InstagramDataSource = InstagramDataSource { token, username ->
        fetchInstagramProfile(token, username)
    }

    fun asTikTokDataSource(): TikTokDataSource = TikTokDataSource { token, username ->
        fetchTikTokProfile(token, username)
    }

    internal fun parseInstagramResponse(
        responseBody: String,
        fallbackUsername: String,
    ): RemoteFetchResult {
        val rootElement = try {
            json.parseToJsonElement(responseBody)
        } catch (_: Exception) {
            return RemoteFetchResult.Error("Instagram yanıtı okunamadı.")
        }

        val items = (rootElement as? JsonArray)
            ?: return RemoteFetchResult.Error(
                extractEnvelopeError(rootElement) ?: "Instagram veri formatı beklenenden farklı."
            )

        val profileObj = items.firstOrNull()?.let { it as? JsonObject }
            ?: return RemoteFetchResult.Error("Instagram profili bulunamadı: @$fallbackUsername")

        val itemError = profileObj.stringOrNull("errorDescription")
            ?: profileObj.stringOrNull("error")
        if (!itemError.isNullOrBlank() && profileObj["followersCount"] == null && profileObj["latestPosts"] == null) {
            return RemoteFetchResult.Error("Instagram profili alınamadı: $itemError")
        }

        val username = profileObj.stringOrNull("username")?.removePrefix("@") ?: fallbackUsername
        val displayName = profileObj.stringOrNull("fullName")
            ?: profileObj.stringOrNull("name")
            ?: "@$username"

        val followers = profileObj.longOrNull("followersCount")
            ?: profileObj.longOrNull("followerCount")
            ?: profileObj.nestedLongOrNull("edge_followed_by", "count")
            ?: 0L

        val postObjects = buildList {
            (profileObj["latestPosts"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.let(::addAll)
            (profileObj["posts"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.let(::addAll)
            (profileObj["latestIgtvVideos"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.let(::addAll)
        }

        val nowMs = nowProvider()
        val recentVideos = parseInstagramPostObjects(postObjects, nowMs)
            .take(10)
            .sortedByDescending { it.publishedAtEpochMs }

        val totalViews = recentVideos.sumOf { it.views }
        val totalLikes = recentVideos.sumOf { it.likes }

        return RemoteFetchResult.Success(
            RemoteChannelData(
                platform = PlatformType.INSTAGRAM,
                handle = "@$username",
                displayName = displayName,
                followers = followers.coerceAtLeast(0L),
                totalViews = totalViews,
                totalLikes = totalLikes,
                recentVideos = recentVideos,
            )
        )
    }

    internal suspend fun fetchInstagramReels(
        token: String,
        cleanUsername: String,
    ): List<RecentVideo> {
        val payload = buildJsonObject {
            put("username", buildJsonArray { add(JsonPrimitive(cleanUsername)) })
            put("resultsLimit", 20)
        }.toString()

        val url = baseUrl.newBuilder()
            .addPathSegment("acts")
            .addPathSegment("apify~instagram-reel-scraper")
            .addPathSegment("run-sync-get-dataset-items")
            .addQueryParameter("token", token)
            .build()

        return when (val httpResult = executePost(url, payload, "Instagram Reels")) {
            is HttpCallResult.Success -> parseInstagramReelsResponse(httpResult.body)
            is HttpCallResult.Error -> emptyList()
        }
    }

    internal fun parseInstagramReelsResponse(responseBody: String): List<RecentVideo> {
        val rootElement = runCatching { json.parseToJsonElement(responseBody) }.getOrNull() ?: return emptyList()
        val items = rootElement as? JsonArray ?: return emptyList()
        val postObjects = items.mapNotNull { it as? JsonObject }
        return parseInstagramPostObjects(postObjects, nowProvider())
    }

    internal fun mergeInstagramProfileWithReels(
        profile: RemoteChannelData,
        reels: List<RecentVideo>,
    ): RemoteChannelData {
        if (reels.isEmpty()) return profile

        val merged = LinkedHashMap<String, RecentVideo>()
        val keyAliasMap = HashMap<String, String>()

        fun registerAndMerge(video: RecentVideo) {
            val shortCode = extractInstagramShortCode(video.url)
            val existingKey = merged.keys.firstOrNull { it == video.id }
                ?: shortCode?.let { keyAliasMap[it] }

            if (existingKey == null) {
                merged[video.id] = video
                if (shortCode != null) {
                    keyAliasMap[shortCode] = video.id
                }
            } else {
                val existing = merged.getValue(existingKey)
                val updated = existing.copy(
                    title = if (existing.title == DEFAULT_IG_TITLE && video.title != DEFAULT_IG_TITLE) {
                        video.title
                    } else {
                        existing.title
                    },
                    views = maxOf(existing.views, video.views),
                    likes = maxOf(existing.likes, video.likes),
                    comments = maxOf(existing.comments, video.comments),
                    publishedAtEpochMs = maxOf(existing.publishedAtEpochMs, video.publishedAtEpochMs),
                    url = existing.url ?: video.url,
                )
                merged[existingKey] = updated
                if (shortCode != null) {
                    keyAliasMap[shortCode] = existingKey
                }
            }
        }

        profile.recentVideos.forEach(::registerAndMerge)
        reels.forEach(::registerAndMerge)

        val allMerged = merged.values.sortedByDescending { it.publishedAtEpochMs }
        val totalViews = allMerged.sumOf { it.views }
        val totalLikes = maxOf(profile.totalLikes, allMerged.sumOf { it.likes })

        return profile.copy(
            totalViews = totalViews,
            totalLikes = totalLikes,
            recentVideos = allMerged.take(10),
        )
    }

    private fun parseInstagramPostObjects(
        postObjects: List<JsonObject>,
        nowMs: Long,
    ): List<RecentVideo> {
        val seenIds = HashSet<String>()
        return postObjects.mapIndexedNotNull { index, postObj ->
            if (postObj.containsKey("error") && postObj["shortCode"] == null && postObj["id"] == null) {
                return@mapIndexedNotNull null
            }
            val shortCode = postObj.stringOrNull("shortCode") ?: postObj.stringOrNull("shortcode")
            val rawId = postObj.stringOrNull("id") ?: shortCode ?: "post_$index"
            val id = "ig_$rawId"
            if (!seenIds.add(id)) return@mapIndexedNotNull null

            val views = firstPositiveLong(
                postObj.longOrNull("videoPlayCount"),
                postObj.longOrNull("videoViewCount"),
                postObj.longOrNull("igPlayCount"),
                postObj.longOrNull("viewsCount"),
                postObj.longOrNull("views"),
                postObj.longOrNull("playCount"),
                postObj.longOrNull("play_count"),
                postObj.longOrNull("view_count"),
            )
            val likes = firstNonNegativeLong(
                postObj.longOrNull("likesCount"),
                postObj.longOrNull("likeCount"),
                postObj.longOrNull("likes"),
            )
            val comments = firstNonNegativeLong(
                postObj.longOrNull("commentsCount"),
                postObj.longOrNull("commentCount"),
                postObj.longOrNull("comments"),
            )
            val caption = postObj.stringOrNull("caption")
                ?.lineSequence()
                ?.map { it.trim() }
                ?.firstOrNull { it.isNotEmpty() }
                ?.take(90)
                ?: DEFAULT_IG_TITLE

            val postUrl = postObj.stringOrNull("url")
                ?: shortCode?.let { "https://www.instagram.com/p/$it/" }

            val publishedMs = parseTimestampMs(
                postObj["timestamp"] ?: postObj["takenAtTimestamp"] ?: postObj["taken_at_timestamp"],
                fallbackMs = nowMs - index * 1000L,
            )

            RecentVideo(
                id = id,
                platform = PlatformType.INSTAGRAM,
                title = caption,
                views = views,
                likes = likes,
                comments = comments,
                publishedAtEpochMs = publishedMs,
                url = postUrl,
            )
        }
    }

    private fun extractInstagramShortCode(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val marker = when {
            url.contains("/reel/") -> "/reel/"
            url.contains("/p/") -> "/p/"
            url.contains("/tv/") -> "/tv/"
            else -> return null
        }
        return url.substringAfter(marker, "")
            .substringBefore('/')
            .substringBefore('?')
            .takeIf { it.isNotBlank() }
    }

    internal fun parseTikTokResponse(
        responseBody: String,
        fallbackUsername: String,
    ): RemoteFetchResult {
        val rootElement = try {
            json.parseToJsonElement(responseBody)
        } catch (_: Exception) {
            return RemoteFetchResult.Error("TikTok yanıtı okunamadı.")
        }

        val items = (rootElement as? JsonArray)
            ?: return RemoteFetchResult.Error(
                extractEnvelopeError(rootElement) ?: "TikTok veri formatı beklenenden farklı."
            )

        if (items.isEmpty()) {
            return RemoteFetchResult.Error("TikTok profili bulunamadı: @$fallbackUsername")
        }

        val objects = items.mapNotNull { it as? JsonObject }
        if (objects.isEmpty()) {
            return RemoteFetchResult.Error("TikTok profili bulunamadı: @$fallbackUsername")
        }

        val firstObj = objects.first()
        val itemError = firstObj.stringOrNull("errorDescription") ?: firstObj.stringOrNull("error")
        if (!itemError.isNullOrBlank() && firstObj["authorMeta"] == null && firstObj["playCount"] == null) {
            return RemoteFetchResult.Error("TikTok profili alınamadı: $itemError")
        }

        val authorMeta = objects.firstNotNullOfOrNull { it["authorMeta"] as? JsonObject } ?: firstObj
        val username = (authorMeta.stringOrNull("name")
            ?: authorMeta.stringOrNull("uniqueId")
            ?: fallbackUsername).removePrefix("@")
        val displayName = authorMeta.stringOrNull("nickName")
            ?: authorMeta.stringOrNull("nickname")
            ?: authorMeta.stringOrNull("name")
            ?: "@$username"
        val followers = firstNonNegativeLong(
            authorMeta.longOrNull("fans"),
            authorMeta.longOrNull("followers"),
            authorMeta.longOrNull("followerCount"),
            firstObj.longOrNull("fans"),
        )
        val authorHeartTotal = authorMeta.longOrNull("heart")
            ?: authorMeta.longOrNull("likes")
            ?: authorMeta.longOrNull("totalLikes")

        val nowMs = nowProvider()
        val recentVideos = objects
            .mapIndexedNotNull { index, itemObj ->
                val hasVideoFields = itemObj.containsKey("playCount") ||
                    itemObj.containsKey("diggCount") ||
                    itemObj.containsKey("webVideoUrl") ||
                    itemObj.containsKey("text") ||
                    itemObj.containsKey("stats")
                if (!hasVideoFields) return@mapIndexedNotNull null

                val rawId = itemObj.stringOrNull("id")
                    ?: itemObj.stringOrNull("webVideoUrl")?.substringAfterLast('/')
                    ?: "tt_$index"

                val views = firstNonNegativeLong(
                    itemObj.longOrNull("playCount"),
                    itemObj.nestedLongOrNull("stats", "playCount"),
                    itemObj.nestedLongOrNull("videoMeta", "playCount"),
                )
                val likes = firstNonNegativeLong(
                    itemObj.longOrNull("diggCount"),
                    itemObj.longOrNull("likesCount"),
                    itemObj.nestedLongOrNull("stats", "diggCount"),
                )
                val comments = firstNonNegativeLong(
                    itemObj.longOrNull("commentCount"),
                    itemObj.nestedLongOrNull("stats", "commentCount"),
                )
                val title = itemObj.stringOrNull("text")
                    ?.lineSequence()
                    ?.map { it.trim() }
                    ?.firstOrNull { it.isNotEmpty() }
                    ?.take(90)
                    ?: "TikTok videosu"

                val videoUrl = itemObj.stringOrNull("webVideoUrl") ?: itemObj.stringOrNull("url")
                val publishedMs = parseTimestampMs(
                    itemObj["createTimeISO"] ?: itemObj["createTime"],
                    fallbackMs = nowMs - index * 1000L,
                )

                RecentVideo(
                    id = "tt_$rawId",
                    platform = PlatformType.TIKTOK,
                    title = title,
                    views = views,
                    likes = likes,
                    comments = comments,
                    publishedAtEpochMs = publishedMs,
                    url = videoUrl,
                )
            }
            .take(10)
            .sortedByDescending { it.publishedAtEpochMs }

        val totalViews = recentVideos.sumOf { it.views }
        val totalLikes = authorHeartTotal?.takeIf { it >= 0L } ?: recentVideos.sumOf { it.likes }

        return RemoteFetchResult.Success(
            RemoteChannelData(
                platform = PlatformType.TIKTOK,
                handle = "@$username",
                displayName = displayName,
                followers = followers,
                totalViews = totalViews,
                totalLikes = totalLikes,
                recentVideos = recentVideos,
            )
        )
    }

    private fun executePost(
        url: HttpUrl,
        jsonBody: String,
        platformLabel: String,
    ): HttpCallResult {
        val request = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    HttpCallResult.Success(body)
                } else {
                    HttpCallResult.Error(parseApifyHttpError(response.code, body, platformLabel))
                }
            }
        } catch (_: SocketTimeoutException) {
            HttpCallResult.Error("Apify ($platformLabel) yanıt süresi doldu. Lütfen tekrar deneyin.")
        } catch (_: IOException) {
            HttpCallResult.Error("Apify bağlantısı kurulamadı. İnternet bağlantınızı kontrol edin.")
        }
    }

    internal fun parseApifyHttpError(statusCode: Int, responseBody: String, platformLabel: String): String {
        val detail = runCatching { extractEnvelopeError(json.parseToJsonElement(responseBody)) }.getOrNull()
        return when (statusCode) {
            401, 403 -> "Apify API token geçersiz veya yetkisiz."
            402 -> "Apify kullanım kredisi yetersiz."
            404 -> "Apify ($platformLabel) aktörü bulunamadı."
            408 -> "Apify ($platformLabel) yanıt süresi doldu."
            429 -> "Apify istek sınırı aşıldı. Daha sonra tekrar deneyin."
            in 500..599 -> "Apify sunucu hatası (HTTP $statusCode)."
            else -> detail?.let { "Apify ($platformLabel) hatası: $it" }
                ?: "Apify ($platformLabel) hatası (HTTP $statusCode)."
        }
    }

    private fun extractEnvelopeError(element: JsonElement): String? {
        val obj = element as? JsonObject ?: return null
        val errorObj = runCatching { obj["error"]?.jsonObject }.getOrNull()
        return errorObj?.stringOrNull("message") ?: obj.stringOrNull("message")
    }

    private fun cleanInstagramUsername(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        val extracted = if (trimmed.contains("instagram.com/", ignoreCase = true)) {
            trimmed.substringAfter("instagram.com/", "").substringBefore('/').substringBefore('?')
        } else {
            trimmed
        }
        return extracted.trim().removePrefix("@")
    }

    private fun cleanTikTokUsername(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        val extracted = if (trimmed.contains("tiktok.com/", ignoreCase = true)) {
            trimmed.substringAfter("tiktok.com/", "").substringBefore('/').substringBefore('?')
        } else {
            trimmed
        }
        return extracted.trim().removePrefix("@")
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun JsonObject.longOrNull(key: String): Long? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.longOrNull ?: primitive.contentOrNull?.trim()?.toLongOrNull()
    }

    private fun JsonObject.nestedLongOrNull(parentKey: String, childKey: String): Long? {
        val parent = this[parentKey] as? JsonObject ?: return null
        return parent.longOrNull(childKey)
    }

    private fun firstPositiveLong(vararg values: Long?): Long {
        for (value in values) {
            if (value != null && value > 0L) return value
        }
        return 0L
    }

    private fun firstNonNegativeLong(vararg values: Long?): Long {
        for (value in values) {
            if (value != null && value >= 0L) return value
        }
        return 0L
    }

    private fun parseTimestampMs(element: JsonElement?, fallbackMs: Long): Long {
        val primitive = element as? JsonPrimitive ?: return fallbackMs
        val numeric = primitive.longOrNull ?: primitive.contentOrNull?.trim()?.toLongOrNull()
        if (numeric != null && numeric > 0L) {
            return if (numeric < 10_000_000_000L) numeric * 1000L else numeric
        }
        val text = primitive.contentOrNull?.trim() ?: return fallbackMs
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrDefault(fallbackMs)
    }

    private sealed interface HttpCallResult {
        data class Success(val body: String) : HttpCallResult
        data class Error(val message: String) : HttpCallResult
    }

    companion object {
        private const val DEFAULT_IG_TITLE = "Instagram gönderisi"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
