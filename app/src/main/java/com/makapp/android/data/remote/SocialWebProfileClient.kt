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
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Ücretsiz sayfa okuyucu: Instagram ve TikTok herkese açık profillerini doğrudan okuyarak
 * Apify kredisi harcamadan veri çeker. Engellenirse opsiyonel Apify yedeğine düşer.
 */
class SocialWebProfileClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val instagramBaseUrl: HttpUrl = "https://www.instagram.com".toHttpUrl(),
    private val tikTokBaseUrl: HttpUrl = "https://www.tiktok.com".toHttpUrl(),
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {

    suspend fun fetchInstagramProfile(username: String): RemoteFetchResult =
        withContext(Dispatchers.IO) {
            val cleanUsername = cleanHandle(username)
            if (cleanUsername.isBlank()) {
                return@withContext RemoteFetchResult.Error("Instagram kullanıcı adı boş olamaz.")
            }

            val url = instagramBaseUrl.newBuilder()
                .addPathSegments("api/v1/users/web_profile_info/")
                .addQueryParameter("username", cleanUsername)
                .build()

            val request = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Accept", "application/json")
                .header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8")
                .header("X-IG-App-ID", IG_WEB_APP_ID)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", "https://www.instagram.com/$cleanUsername/")
                .build()

            when (val http = executeGet(request, "Instagram")) {
                is WebHttpResult.Success -> parseInstagramWebProfileJson(http.body, cleanUsername)
                is WebHttpResult.Error -> RemoteFetchResult.Error(http.message)
            }
        }

    suspend fun fetchTikTokProfile(username: String): RemoteFetchResult =
        withContext(Dispatchers.IO) {
            val cleanUsername = cleanHandle(username)
            if (cleanUsername.isBlank()) {
                return@withContext RemoteFetchResult.Error("TikTok kullanıcı adı boş olamaz.")
            }

            val url = tikTokBaseUrl.newBuilder()
                .addPathSegment("@$cleanUsername")
                .build()

            val request = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8")
                .build()

            when (val http = executeGet(request, "TikTok")) {
                is WebHttpResult.Success -> parseTikTokHtml(http.body, cleanUsername)
                is WebHttpResult.Error -> RemoteFetchResult.Error(http.message)
            }
        }

    fun asHybridInstagramDataSource(fallback: InstagramDataSource): InstagramDataSource =
        asHybridDataSource(
            primary = { _, username -> fetchInstagramProfile(username) },
            fallback = { token, username -> fallback.fetchProfile(token, username) },
        ).let { hybrid -> InstagramDataSource { token, username -> hybrid(token, username) } }

    fun asHybridTikTokDataSource(fallback: TikTokDataSource): TikTokDataSource =
        asHybridDataSource(
            primary = { _, username -> fetchTikTokProfile(username) },
            fallback = { token, username -> fallback.fetchProfile(token, username) },
        ).let { hybrid -> TikTokDataSource { token, username -> hybrid(token, username) } }

    internal fun parseInstagramWebProfileJson(
        body: String,
        fallbackUsername: String,
    ): RemoteFetchResult {
        val trimmed = body.trim()
        if (!trimmed.startsWith("{")) {
            return RemoteFetchResult.Error("Instagram sayfa okuyucu oturum/limit engeline takıldı.")
        }

        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
            ?: return RemoteFetchResult.Error("Instagram web profili ayrıştırılamadı.")

        val userObj = root["data"]?.asObjectOrNull()?.get("user")?.asObjectOrNull()
            ?: return RemoteFetchResult.Error("Instagram profil verisi bulunamadı veya giriş istendi.")

        val cleanHandle = userObj.str("username").ifBlank { cleanHandle(fallbackUsername) }
        val displayName = userObj.str("full_name").ifBlank { cleanHandle }
        val followers = userObj["edge_followed_by"]?.asObjectOrNull()?.long("count") ?: 0L

        val timelineEdges = userObj["edge_owner_to_timeline_media"]?.asObjectOrNull()
            ?.get("edges")?.asArrayOrNull().orEmpty()
        val reelsEdges = userObj["edge_felix_video_timeline"]?.asObjectOrNull()
            ?.get("edges")?.asArrayOrNull().orEmpty()

        val seenKeys = mutableSetOf<String>()
        val recentVideos = mutableListOf<RecentVideo>()

        for (edge in timelineEdges + reelsEdges) {
            val node = edge.asObjectOrNull()?.get("node")?.asObjectOrNull() ?: continue
            val shortcode = node.str("shortcode")
            val id = node.str("id").ifBlank { shortcode }
            if (id.isBlank()) continue
            val dedupeKey = shortcode.ifBlank { id }
            if (!seenKeys.add(dedupeKey)) continue

            val views = max(node.long("video_play_count"), node.long("video_view_count"))
            val likes = node["edge_liked_by"]?.asObjectOrNull()?.long("count")
                ?.takeIf { it > 0L }
                ?: node["edge_media_preview_like"]?.asObjectOrNull()?.long("count")
                ?: 0L
            val comments = node["edge_media_to_comment"]?.asObjectOrNull()?.long("count") ?: 0L
            val caption = node["edge_media_to_caption"]?.asObjectOrNull()
                ?.get("edges")?.asArrayOrNull()
                ?.firstOrNull()?.asObjectOrNull()
                ?.get("node")?.asObjectOrNull()
                ?.str("text")
                .orEmpty()
            val title = caption.lineSequence().firstOrNull()?.trim().orEmpty()
                .ifBlank { if (node.bool("is_video")) "Instagram Videosu" else "Instagram Gönderisi" }
            val timestampSeconds = node.long("taken_at_timestamp")
            val publishedMs = if (timestampSeconds > 0L) timestampSeconds * 1_000L else nowProvider()
            val postUrl = if (shortcode.isNotBlank()) "https://www.instagram.com/p/$shortcode/" else null

            recentVideos += RecentVideo(
                id = id,
                platform = PlatformType.INSTAGRAM,
                title = title,
                views = views,
                likes = likes,
                comments = comments,
                publishedAtEpochMs = publishedMs,
                url = postUrl,
            )
        }

        val sortedVideos = recentVideos.sortedByDescending { it.publishedAtEpochMs }.take(10)
        return RemoteFetchResult.Success(
            RemoteChannelData(
                platform = PlatformType.INSTAGRAM,
                handle = "@$cleanHandle",
                displayName = displayName,
                followers = followers,
                totalViews = sortedVideos.sumOf { it.views },
                totalLikes = sortedVideos.sumOf { it.likes },
                recentVideos = sortedVideos,
            )
        )
    }

    internal fun parseTikTokHtml(
        html: String,
        fallbackUsername: String,
    ): RemoteFetchResult {
        val universalJson = extractScriptJson(html, TIKTOK_UNIVERSAL_SCRIPT_ID)
        if (universalJson != null) {
            parseTikTokUniversalJson(universalJson, fallbackUsername)?.let { return it }
        }

        val sigiJson = extractScriptJson(html, TIKTOK_SIGI_SCRIPT_ID)
        if (sigiJson != null) {
            parseTikTokSigiJson(sigiJson, fallbackUsername)?.let { return it }
        }

        return RemoteFetchResult.Error("TikTok sayfası doğrulanamadı veya bot engeline takıldı.")
    }

    private fun parseTikTokUniversalJson(
        rawJson: String,
        fallbackUsername: String,
    ): RemoteFetchResult? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val defaultScope = root["__DEFAULT_SCOPE__"]?.asObjectOrNull() ?: return null
        val userDetail = defaultScope["webapp.user-detail"]?.asObjectOrNull() ?: return null
        val userInfo = userDetail["userInfo"]?.asObjectOrNull() ?: return null
        val userObj = userInfo["user"]?.asObjectOrNull() ?: return null
        val statsObj = userInfo["stats"]?.asObjectOrNull() ?: userInfo["statsV2"]?.asObjectOrNull()

        val cleanHandle = userObj.str("uniqueId").ifBlank { cleanHandle(fallbackUsername) }
        val displayName = userObj.str("nickname").ifBlank { cleanHandle }
        val followers = statsObj?.longAny("followerCount", "followerCountStr") ?: 0L
        val profileLikes = statsObj?.longAny("heartCount", "heart") ?: 0L

        val videoNodes = mutableListOf<JsonObject>()
        userDetail["itemList"]?.asArrayOrNull()?.forEach { elem ->
            elem.asObjectOrNull()?.let(videoNodes::add)
        }
        defaultScope["webapp.video-detail"]?.asObjectOrNull()
            ?.get("itemInfo")?.asObjectOrNull()
            ?.get("itemStruct")?.asObjectOrNull()
            ?.let(videoNodes::add)

        val videos = extractTikTokVideos(videoNodes, cleanHandle)
        val totalViews = videos.sumOf { it.views }
        val totalLikes = max(profileLikes, videos.sumOf { it.likes })

        return RemoteFetchResult.Success(
            RemoteChannelData(
                platform = PlatformType.TIKTOK,
                handle = "@$cleanHandle",
                displayName = displayName,
                followers = followers,
                totalViews = totalViews,
                totalLikes = totalLikes,
                recentVideos = videos,
            )
        )
    }

    private fun parseTikTokSigiJson(
        rawJson: String,
        fallbackUsername: String,
    ): RemoteFetchResult? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val userModule = root["UserModule"]?.asObjectOrNull() ?: return null
        val usersMap = userModule["users"]?.asObjectOrNull() ?: return null
        val cleanFallback = cleanHandle(fallbackUsername)
        val userKey = usersMap.keys.firstOrNull { it.equals(cleanFallback, ignoreCase = true) }
            ?: usersMap.keys.firstOrNull()
            ?: return null
        val userObj = usersMap[userKey]?.asObjectOrNull() ?: return null
        val statsObj = userModule["stats"]?.asObjectOrNull()?.get(userKey)?.asObjectOrNull()

        val cleanHandle = userObj.str("uniqueId").ifBlank { cleanFallback }
        val displayName = userObj.str("nickname").ifBlank { cleanHandle }
        val followers = statsObj?.longAny("followerCount") ?: 0L
        val profileLikes = statsObj?.longAny("heartCount", "heart") ?: 0L

        val itemModule = root["ItemModule"]?.asObjectOrNull()
        val videoNodes = itemModule?.values?.mapNotNull { it.asObjectOrNull() }.orEmpty()
        val videos = extractTikTokVideos(videoNodes, cleanHandle)

        return RemoteFetchResult.Success(
            RemoteChannelData(
                platform = PlatformType.TIKTOK,
                handle = "@$cleanHandle",
                displayName = displayName,
                followers = followers,
                totalViews = videos.sumOf { it.views },
                totalLikes = max(profileLikes, videos.sumOf { it.likes }),
                recentVideos = videos,
            )
        )
    }

    private fun extractTikTokVideos(
        nodes: List<JsonObject>,
        handle: String,
    ): List<RecentVideo> {
        val seenIds = mutableSetOf<String>()
        val result = mutableListOf<RecentVideo>()
        for (item in nodes) {
            val id = item.str("id")
            if (id.isBlank() || !seenIds.add(id)) continue
            val stats = item["stats"]?.asObjectOrNull() ?: item["statsV2"]?.asObjectOrNull()
            val views = stats?.longAny("playCount") ?: 0L
            val likes = stats?.longAny("diggCount") ?: 0L
            val comments = stats?.longAny("commentCount") ?: 0L
            val createSec = item.long("createTime")
            val publishedMs = if (createSec > 0L) createSec * 1_000L else nowProvider()
            val title = item.str("desc").ifBlank { "TikTok Videosu" }

            result += RecentVideo(
                id = id,
                platform = PlatformType.TIKTOK,
                title = title,
                views = views,
                likes = likes,
                comments = comments,
                publishedAtEpochMs = publishedMs,
                url = "https://www.tiktok.com/@$handle/video/$id",
            )
        }
        return result.sortedByDescending { it.publishedAtEpochMs }.take(10)
    }

    private fun executeGet(request: Request, platformLabel: String): WebHttpResult {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return WebHttpResult.Error(
                        when (response.code) {
                            401, 403 -> "$platformLabel sayfa okuyucu oturum veya bot engeline takıldı (HTTP ${response.code})."
                            404 -> "$platformLabel kullanıcısı bulunamadı (HTTP 404)."
                            429 -> "$platformLabel sayfa okuyucu istek limitine takıldı (HTTP 429)."
                            else -> "$platformLabel sayfa okuyucu hatası (HTTP ${response.code})."
                        }
                    )
                }
                if (bodyText.isBlank()) {
                    WebHttpResult.Error("$platformLabel boş yanıt döndürdü.")
                } else {
                    WebHttpResult.Success(bodyText)
                }
            }
        } catch (_: SocketTimeoutException) {
            WebHttpResult.Error("$platformLabel sayfa isteği zaman aşımına uğradı.")
        } catch (io: IOException) {
            WebHttpResult.Error("$platformLabel ağ hatası: ${io.message ?: "bağlantı kurulamadı"}")
        }
    }

    private fun extractScriptJson(html: String, scriptId: String): String? {
        val pattern = Regex(
            """<script[^>]*\bid=["']${Regex.escape(scriptId)}["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        return pattern.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.startsWith("{") }
    }

    private fun cleanHandle(raw: String): String = raw.trim().removePrefix("@").trim()

    private sealed interface WebHttpResult {
        data class Success(val body: String) : WebHttpResult
        data class Error(val message: String) : WebHttpResult
    }

    companion object {
        private const val IG_WEB_APP_ID = "936619743392459"
        private const val TIKTOK_UNIVERSAL_SCRIPT_ID = "__UNIVERSAL_DATA_FOR_REHYDRATION__"
        private const val TIKTOK_SIGI_SCRIPT_ID = "SIGI_STATE"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()

        internal fun asHybridDataSource(
            primary: suspend (token: String, username: String) -> RemoteFetchResult,
            fallback: suspend (token: String, username: String) -> RemoteFetchResult,
        ): suspend (token: String, username: String) -> RemoteFetchResult = { token, username ->
            val primaryResult = primary(token, username)
            if (primaryResult is RemoteFetchResult.Success || token.isBlank()) {
                primaryResult
            } else {
                fallback(token, username)
            }
        }
    }
}

private fun JsonElement.asObjectOrNull(): JsonObject? = this as? JsonObject
private fun JsonElement.asArrayOrNull(): JsonArray? = this as? JsonArray

private fun JsonObject.str(key: String): String {
    return (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
}

private fun JsonObject.long(key: String): Long {
    val primitive = this[key] as? JsonPrimitive ?: return 0L
    return primitive.longOrNull ?: primitive.contentOrNull?.toLongOrNull() ?: 0L
}

private fun JsonObject.longAny(vararg keys: String): Long {
    for (key in keys) {
        val value = long(key)
        if (value != 0L) return value
    }
    return 0L
}

private fun JsonObject.bool(key: String): Boolean {
    return (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: false
}
