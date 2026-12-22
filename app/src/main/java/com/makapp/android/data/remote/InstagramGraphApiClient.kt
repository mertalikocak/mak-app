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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

internal data class InstagramGraphProfile(
    val id: String,
    val username: String,
    val displayName: String,
    val followers: Long,
)

class InstagramGraphApiClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val igGraphBaseUrl: HttpUrl = "https://graph.instagram.com/v21.0".toHttpUrl(),
    private val fbGraphBaseUrl: HttpUrl = "https://graph.facebook.com/v21.0".toHttpUrl(),
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {

    suspend fun fetchProfile(
        accessToken: String,
        accountId: String = "",
        fallbackUsername: String = "",
    ): RemoteFetchResult = withContext(Dispatchers.IO) {
        val cleanToken = accessToken.trim()
        if (cleanToken.isBlank()) {
            return@withContext RemoteFetchResult.Error("Instagram Access Token boş olamaz.")
        }

        val useIgHost = cleanToken.startsWith("IG", ignoreCase = true)
        val explicitId = accountId.trim()
        val resolvedLinkedId = if (!useIgHost && explicitId.isBlank()) {
            resolveFacebookLinkedIgId(fbGraphBaseUrl, cleanToken, "")
        } else {
            null
        }

        val baseUrl = when {
            useIgHost -> igGraphBaseUrl
            explicitId.isNotBlank() || !resolvedLinkedId.isNullOrBlank() -> fbGraphBaseUrl
            else -> igGraphBaseUrl
        }

        val targetId = when {
            explicitId.isNotBlank() -> explicitId
            !resolvedLinkedId.isNullOrBlank() -> resolvedLinkedId
            else -> "me"
        }

        val profileUrl = baseUrl.newBuilder()
            .addPathSegment(targetId)
            .addQueryParameter("fields", "id,username,name,followers_count,media_count")
            .addQueryParameter("access_token", cleanToken)
            .build()

        val profileBody = when (val http = executeGet(profileUrl)) {
            is GraphHttpResult.Success -> http.body
            is GraphHttpResult.Error -> {
                val hint = if (!useIgHost && explicitId.isBlank() && resolvedLinkedId.isNullOrBlank()) {
                    " (EAA token için Ayarlar'dan Instagram Hesap ID'yi girin)"
                } else {
                    ""
                }
                return@withContext RemoteFetchResult.Error("${http.message}$hint")
            }
        }

        val profile = parseProfileJson(profileBody, fallbackUsername)
            ?: return@withContext RemoteFetchResult.Error(
                extractGraphError(profileBody) ?: "Instagram Graph profili okunamadı.",
            )

        val mediaNodeId = if (targetId == "me") "me" else profile.id.ifBlank { targetId }
        val mediaUrl = baseUrl.newBuilder()
            .addPathSegment(mediaNodeId)
            .addPathSegment("media")
            .addQueryParameter(
                "fields",
                "id,caption,like_count,comments_count,media_type,media_product_type,permalink,timestamp",
            )
            .addQueryParameter("limit", "10")
            .addQueryParameter("access_token", cleanToken)
            .build()

        val rawMedia = when (val http = executeGet(mediaUrl)) {
            is GraphHttpResult.Success -> parseMediaListJson(http.body)
            is GraphHttpResult.Error -> emptyList()
        }
            .sortedByDescending { it.video.publishedAtEpochMs }
            .take(10)

        var stopInsights = false
        val enrichedVideos = rawMedia.map { item ->
            val views = if (stopInsights) {
                0L
            } else {
                val (fetchedViews, shouldStop) = fetchMediaViews(baseUrl, item.video.id, cleanToken)
                if (shouldStop) {
                    stopInsights = true
                }
                fetchedViews
            }
            item.video.copy(views = views)
        }

        RemoteFetchResult.Success(
            RemoteChannelData(
                platform = PlatformType.INSTAGRAM,
                handle = "@${profile.username.ifBlank { fallbackUsername.trim().removePrefix("@") }}",
                displayName = profile.displayName.ifBlank { profile.username },
                followers = profile.followers,
                totalViews = enrichedVideos.sumOf { it.views },
                totalLikes = enrichedVideos.sumOf { it.likes },
                recentVideos = enrichedVideos.take(10),
            )
        )
    }

    private fun resolveFacebookLinkedIgId(
        baseUrl: HttpUrl,
        accessToken: String,
        explicitId: String,
    ): String? {
        if (explicitId.isNotBlank()) return explicitId
        val accountsUrl = baseUrl.newBuilder()
            .addPathSegment("me")
            .addPathSegment("accounts")
            .addQueryParameter("fields", "instagram_business_account{id,username}")
            .addQueryParameter("access_token", accessToken)
            .build()

        val result = executeGet(accountsUrl)
        if (result is GraphHttpResult.Success) {
            val resolved = parseLinkedIgAccountId(result.body)
            if (!resolved.isNullOrBlank()) return resolved
        }
        return null
    }

    private fun fetchMediaViews(
        baseUrl: HttpUrl,
        mediaId: String,
        accessToken: String,
    ): Pair<Long, Boolean> {
        val metrics = listOf("views", "reach")
        for (metric in metrics) {
            val url = baseUrl.newBuilder()
                .addPathSegment(mediaId)
                .addPathSegment("insights")
                .addQueryParameter("metric", metric)
                .addQueryParameter("access_token", accessToken)
                .build()
            when (val result = executeGet(url)) {
                is GraphHttpResult.Success -> {
                    val parsed = parseInsightViewsJson(result.body)
                    if (parsed != null) return parsed to false
                }
                is GraphHttpResult.Error -> {
                    val shouldStop = result.httpCode == 401 ||
                        result.httpCode == 403 ||
                        result.httpCode == 429 ||
                        result.message.contains("blocked", ignoreCase = true) ||
                        result.message.contains("limit", ignoreCase = true)
                    if (shouldStop) {
                        return 0L to true
                    }
                }
            }
        }
        return 0L to false
    }

    internal fun parseLinkedIgAccountId(body: String): String? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonArray ?: return null
        for (entry in data) {
            val obj = entry as? JsonObject ?: continue
            val igAccount = obj["instagram_business_account"] as? JsonObject ?: continue
            val id = igAccount.graphStr("id")
            if (id.isNotBlank()) return id
        }
        return null
    }

    internal fun parseProfileJson(
        body: String,
        fallbackUsername: String = "",
    ): InstagramGraphProfile? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        if (root.containsKey("error")) return null
        val id = root.graphStr("id")
        val username = root.graphStr("username").ifBlank { fallbackUsername.trim().removePrefix("@") }
        if (id.isBlank() && username.isBlank()) return null
        val displayName = root.graphStr("name").ifBlank { username }
        val followers = root.graphLong("followers_count")
        return InstagramGraphProfile(
            id = id,
            username = username,
            displayName = displayName,
            followers = followers,
        )
    }

    internal data class ParsedGraphMedia(
        val video: RecentVideo,
        val isVideo: Boolean,
    )

    internal fun parseMediaListJson(body: String): List<ParsedGraphMedia> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val data = root["data"] as? JsonArray ?: return emptyList()
        val result = mutableListOf<ParsedGraphMedia>()
        for (entry in data) {
            val item = entry as? JsonObject ?: continue
            val id = item.graphStr("id")
            if (id.isBlank()) continue
            val mediaType = item.graphStr("media_type").uppercase()
            val mediaProductType = item.graphStr("media_product_type").uppercase()
            val isVideo = mediaType == "VIDEO" || mediaType == "REELS" || mediaProductType == "REELS"
            val caption = item.graphStr("caption")
            val title = caption.lineSequence().firstOrNull()?.trim().orEmpty()
                .ifBlank { if (isVideo) "Instagram Reels" else "Instagram Gönderisi" }
            val likes = item.graphLong("like_count")
            val comments = item.graphLong("comments_count")
            val url = item.graphStr("permalink").ifBlank { null }
            val publishedMs = parseTimestampMs(item.graphStr("timestamp"))
            result += ParsedGraphMedia(
                video = RecentVideo(
                    id = id,
                    platform = PlatformType.INSTAGRAM,
                    title = title,
                    views = 0L,
                    likes = likes,
                    comments = comments,
                    publishedAtEpochMs = publishedMs,
                    url = url,
                ),
                isVideo = isVideo,
            )
        }
        return result
    }

    internal fun parseInsightViewsJson(body: String): Long? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        if (root.containsKey("error")) return null
        val data = root["data"] as? JsonArray ?: return null
        val first = data.firstOrNull() as? JsonObject ?: return null
        val values = first["values"] as? JsonArray ?: return null
        val firstVal = values.firstOrNull() as? JsonObject ?: return null
        return firstVal.graphLongOrNull("value")
    }

    internal fun extractGraphError(body: String): String? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val error = root["error"] as? JsonObject ?: return null
        val message = error.graphStr("message").ifBlank { return null }
        val code = error.graphLongOrNull("code")
        val subcode = error.graphLongOrNull("error_subcode")
        return when {
            code != null && subcode != null -> "$message (code $code/$subcode)"
            code != null -> "$message (code $code)"
            else -> message
        }
    }

    internal fun parseTimestampMs(raw: String): Long {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return 0L
        return runCatching { OffsetDateTime.parse(trimmed, GRAPH_TIMESTAMP_FORMATTER).toInstant().toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }
            .recoverCatching { Instant.parse(trimmed).toEpochMilli() }
            .getOrDefault(0L)
    }

    private fun executeGet(url: HttpUrl): GraphHttpResult {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val apiMsg = extractGraphError(bodyText)
                    val msg = when {
                        response.code == 401 || response.code == 403 ->
                            apiMsg ?: "Instagram token geçersiz veya süresi dolmuş (HTTP ${response.code})."
                        response.code == 429 ->
                            apiMsg ?: "Instagram API hız sınırına ulaşıldı (HTTP 429)."
                        apiMsg != null -> "Instagram API hatası: $apiMsg"
                        else -> "Instagram API hatası (HTTP ${response.code})."
                    }
                    return GraphHttpResult.Error(msg, response.code)
                }
                if (bodyText.isBlank()) {
                    GraphHttpResult.Error("Instagram API boş yanıt döndürdü.")
                } else {
                    GraphHttpResult.Success(bodyText)
                }
            }
        } catch (_: SocketTimeoutException) {
            GraphHttpResult.Error("Instagram API isteği zaman aşımına uğradı.")
        } catch (io: IOException) {
            GraphHttpResult.Error("Instagram ağ hatası: ${io.message ?: "bağlantı kurulamadı"}")
        }
    }

    private sealed interface GraphHttpResult {
        data class Success(val body: String) : GraphHttpResult
        data class Error(val message: String, val httpCode: Int? = null) : GraphHttpResult
    }

    companion object {
        private val GRAPH_TIMESTAMP_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXX")

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}

private fun JsonObject.graphStr(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

private fun JsonObject.graphLong(key: String): Long =
    graphLongOrNull(key) ?: 0L

private fun JsonObject.graphLongOrNull(key: String): Long? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    return primitive.longOrNull ?: primitive.contentOrNull?.toLongOrNull()
}
