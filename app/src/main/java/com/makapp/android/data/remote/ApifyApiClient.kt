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
                is HttpCallResult.Success -> parseInstagramResponse(httpResult.body, cleanUsername)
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

        val postsArray = (profileObj["latestPosts"] as? JsonArray)
            ?: (profileObj["posts"] as? JsonArray)
            ?: JsonArray(emptyList())

        val nowMs = nowProvider()
        val recentVideos = postsArray
            .mapIndexedNotNull { index, element ->
                val postObj = element as? JsonObject ?: return@mapIndexedNotNull null
                val shortCode = postObj.stringOrNull("shortCode") ?: postObj.stringOrNull("shortcode")
                val rawId = postObj.stringOrNull("id") ?: shortCode ?: "post_$index"
                val views = firstNonNegativeLong(
                    postObj.longOrNull("videoPlayCount"),
                    postObj.longOrNull("videoViewCount"),
                    postObj.longOrNull("viewsCount"),
                    postObj.longOrNull("views"),
                    postObj.longOrNull("playCount"),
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
                    ?: "Instagram gönderisi"

                val postUrl = postObj.stringOrNull("url")
                    ?: shortCode?.let { "https://www.instagram.com/p/$it/" }

                val publishedMs = parseTimestampMs(
                    postObj["timestamp"] ?: postObj["takenAtTimestamp"] ?: postObj["taken_at_timestamp"],
                    fallbackMs = nowMs - index * 1000L,
                )

                RecentVideo(
                    id = "ig_$rawId",
                    platform = PlatformType.INSTAGRAM,
                    title = caption,
                    views = views,
                    likes = likes,
                    comments = comments,
                    publishedAtEpochMs = publishedMs,
                    url = postUrl,
                )
            }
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
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
