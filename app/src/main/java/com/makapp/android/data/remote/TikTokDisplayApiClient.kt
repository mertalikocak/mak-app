package com.makapp.android.data.remote

import com.makapp.android.core.model.AppSettings
import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.RecentVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.math.max

data class TikTokTokenBundle(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
)

sealed interface TikTokTokenResult {
    data class Success(val bundle: TikTokTokenBundle) : TikTokTokenResult
    data class Error(val message: String) : TikTokTokenResult
}

internal data class TikTokUserInfo(
    val openId: String,
    val username: String,
    val displayName: String,
    val followers: Long,
    val likes: Long,
)

class TikTokDisplayApiClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val openApiBaseUrl: HttpUrl = "https://open.tiktokapis.com/v2".toHttpUrl(),
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {

    fun buildAuthorizeUrl(clientKey: String): String {
        val cleanKey = clientKey.trim()
        return "https://www.tiktok.com/v2/auth/authorize/".toHttpUrl()
            .newBuilder()
            .addQueryParameter("client_key", cleanKey)
            .addQueryParameter("scope", SCOPES)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", REDIRECT_URI)
            .addQueryParameter("state", "makapp")
            .build()
            .toString()
    }

    fun extractAuthCode(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return ""
        val marker = "code="
        val idx = trimmed.indexOf(marker)
        if (idx >= 0 && (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.contains("?"))) {
            val afterCode = trimmed.substring(idx + marker.length)
            val rawCode = afterCode.substringBefore("&").substringBefore("#").trim()
            return runCatching { URLDecoder.decode(rawCode, StandardCharsets.UTF_8.name()) }
                .getOrDefault(rawCode)
        }
        return runCatching { URLDecoder.decode(trimmed, StandardCharsets.UTF_8.name()) }
            .getOrDefault(trimmed)
    }

    suspend fun exchangeCodeForToken(
        clientKey: String,
        clientSecret: String,
        rawCodeOrUrl: String,
    ): TikTokTokenResult = withContext(Dispatchers.IO) {
        val cleanKey = clientKey.trim()
        val cleanSecret = clientSecret.trim()
        val code = extractAuthCode(rawCodeOrUrl)
        if (cleanKey.isBlank() || cleanSecret.isBlank()) {
            return@withContext TikTokTokenResult.Error("TikTok Client Key ve Client Secret gerekli.")
        }
        if (code.isBlank()) {
            return@withContext TikTokTokenResult.Error("TikTok yetkilendirme kodu veya yönlendirme linki boş.")
        }

        val form = FormBody.Builder()
            .add("client_key", cleanKey)
            .add("client_secret", cleanSecret)
            .add("code", code)
            .add("grant_type", "authorization_code")
            .add("redirect_uri", REDIRECT_URI)
            .build()

        executeTokenRequest(form)
    }

    suspend fun refreshAccessToken(
        clientKey: String,
        clientSecret: String,
        refreshToken: String,
    ): TikTokTokenResult = withContext(Dispatchers.IO) {
        val cleanKey = clientKey.trim()
        val cleanSecret = clientSecret.trim()
        val cleanRefresh = refreshToken.trim()
        if (cleanKey.isBlank() || cleanSecret.isBlank() || cleanRefresh.isBlank()) {
            return@withContext TikTokTokenResult.Error("TikTok yenileme bilgileri eksik.")
        }

        val form = FormBody.Builder()
            .add("client_key", cleanKey)
            .add("client_secret", cleanSecret)
            .add("grant_type", "refresh_token")
            .add("refresh_token", cleanRefresh)
            .build()

        executeTokenRequest(form)
    }

    suspend fun fetchProfile(
        settings: AppSettings,
        onTokensUpdated: suspend (TikTokTokenBundle) -> Unit,
    ): RemoteFetchResult = withContext(Dispatchers.IO) {
        var activeToken = settings.tiktokAccessToken.trim()
        var activeRefresh = settings.tiktokRefreshToken.trim()
        val expiresAt = settings.tiktokTokenExpiresAtEpochMs
        val nowMs = nowProvider()

        val needsRefresh = activeToken.isBlank() ||
            (expiresAt > 0L && nowMs >= expiresAt - TOKEN_REFRESH_LEEWAY_MS)

        if (needsRefresh && activeRefresh.isNotBlank()) {
            when (
                val refreshed = refreshAccessToken(
                    clientKey = settings.tiktokClientKey,
                    clientSecret = settings.tiktokClientSecret,
                    refreshToken = activeRefresh,
                )
            ) {
                is TikTokTokenResult.Success -> {
                    activeToken = refreshed.bundle.accessToken
                    activeRefresh = refreshed.bundle.refreshToken.ifBlank { activeRefresh }
                    onTokensUpdated(refreshed.bundle.copy(refreshToken = activeRefresh))
                }
                is TikTokTokenResult.Error -> {
                    if (activeToken.isBlank()) {
                        return@withContext RemoteFetchResult.Error(refreshed.message)
                    }
                }
            }
        }

        if (activeToken.isBlank()) {
            return@withContext RemoteFetchResult.Error("TikTok bağlantısı yok. Ayarlar'dan TikTok ile bağlanın.")
        }

        var userHttp = executeUserInfoGet(activeToken)
        if (userHttp is TikTokHttpResult.Unauthorized && activeRefresh.isNotBlank()) {
            when (
                val refreshed = refreshAccessToken(
                    clientKey = settings.tiktokClientKey,
                    clientSecret = settings.tiktokClientSecret,
                    refreshToken = activeRefresh,
                )
            ) {
                is TikTokTokenResult.Success -> {
                    activeToken = refreshed.bundle.accessToken
                    activeRefresh = refreshed.bundle.refreshToken.ifBlank { activeRefresh }
                    onTokensUpdated(refreshed.bundle.copy(refreshToken = activeRefresh))
                    userHttp = executeUserInfoGet(activeToken)
                }
                is TikTokTokenResult.Error -> return@withContext RemoteFetchResult.Error(refreshed.message)
            }
        }

        val userBody = when (userHttp) {
            is TikTokHttpResult.Success -> userHttp.body
            is TikTokHttpResult.Unauthorized -> return@withContext RemoteFetchResult.Error(
                "TikTok oturum süresi doldu. Ayarlar'dan yeniden bağlanın.",
            )
            is TikTokHttpResult.Error -> return@withContext RemoteFetchResult.Error(userHttp.message)
        }

        val userInfo = parseUserInfoJson(userBody, settings.tiktokUsername)
            ?: return@withContext RemoteFetchResult.Error(
                extractApiError(userBody) ?: "TikTok kullanıcı bilgisi okunamadı.",
            )

        val videos = fetchVideoList(activeToken)
        val totalViews = videos.sumOf { it.views }
        val totalLikes = max(userInfo.likes, videos.sumOf { it.likes })
        val cleanHandle = userInfo.username.ifBlank { settings.tiktokUsername.trim().removePrefix("@") }

        RemoteFetchResult.Success(
            RemoteChannelData(
                platform = PlatformType.TIKTOK,
                handle = if (cleanHandle.isNotBlank()) "@$cleanHandle" else userInfo.displayName,
                displayName = userInfo.displayName.ifBlank { cleanHandle.ifBlank { "TikTok" } },
                followers = userInfo.followers,
                totalViews = totalViews,
                totalLikes = totalLikes,
                recentVideos = videos,
            )
        )
    }

    private fun executeTokenRequest(formBody: FormBody): TikTokTokenResult {
        val url = openApiBaseUrl.newBuilder()
            .addPathSegments("oauth/token/")
            .build()
        val request = Request.Builder()
            .url(url)
            .post(formBody)
            .header("Accept", "application/json")
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val msg = extractApiError(body) ?: "TikTok token hatası (HTTP ${response.code})."
                    return TikTokTokenResult.Error(msg)
                }
                parseTokenJson(body)
            }
        } catch (_: SocketTimeoutException) {
            TikTokTokenResult.Error("TikTok token isteği zaman aşımına uğradı.")
        } catch (io: IOException) {
            TikTokTokenResult.Error("TikTok ağ hatası: ${io.message ?: "bağlantı kurulamadı"}")
        }
    }

    internal fun parseTokenJson(body: String): TikTokTokenResult {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return TikTokTokenResult.Error("TikTok token yanıtı çözümlenemedi.")

        val errorDesc = root.ttStr("error_description").ifBlank { root.ttStr("error") }
        val accessToken = root.ttStr("access_token")
        if (accessToken.isBlank()) {
            return TikTokTokenResult.Error(
                errorDesc.ifBlank { extractApiError(body) ?: "TikTok access_token alınamadı." },
            )
        }
        val refreshToken = root.ttStr("refresh_token")
        val expiresInSec = root.ttLong("expires_in").takeIf { it > 0L } ?: 86_400L
        return TikTokTokenResult.Success(
            TikTokTokenBundle(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtEpochMs = nowProvider() + expiresInSec * 1_000L,
            )
        )
    }

    private fun executeUserInfoGet(accessToken: String): TikTokHttpResult {
        val url = openApiBaseUrl.newBuilder()
            .addPathSegments("user/info/")
            .addQueryParameter("fields", "open_id,display_name,username,follower_count,likes_count,video_count")
            .build()
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .build()
        return executeAuthorized(request, "TikTok")
    }

    private fun fetchVideoList(accessToken: String): List<RecentVideo> {
        val url = openApiBaseUrl.newBuilder()
            .addPathSegments("video/list/")
            .addQueryParameter(
                "fields",
                "id,title,video_description,create_time,share_url,view_count,like_count,comment_count",
            )
            .build()
        val payload = buildJsonObject {
            put("max_count", 10)
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())

        val request = Request.Builder()
            .url(url)
            .post(payload)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .build()

        val result = executeAuthorized(request, "TikTok")
        return if (result is TikTokHttpResult.Success) {
            parseVideoListJson(result.body)
        } else {
            emptyList()
        }
    }

    internal fun parseUserInfoJson(
        body: String,
        fallbackUsername: String = "",
    ): TikTokUserInfo? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val errCode = (root["error"] as? JsonObject)?.ttStr("code").orEmpty()
        if (errCode.isNotBlank() && errCode != "ok") return null
        val user = (root["data"] as? JsonObject)?.get("user") as? JsonObject ?: return null
        val openId = user.ttStr("open_id")
        val username = user.ttStr("username").ifBlank { fallbackUsername.trim().removePrefix("@") }
        val displayName = user.ttStr("display_name").ifBlank { username }
        return TikTokUserInfo(
            openId = openId,
            username = username,
            displayName = displayName,
            followers = user.ttLong("follower_count"),
            likes = user.ttLong("likes_count"),
        )
    }

    internal fun parseVideoListJson(body: String): List<RecentVideo> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val videos = (root["data"] as? JsonObject)?.get("videos") as? JsonArray ?: return emptyList()
        val list = mutableListOf<RecentVideo>()
        for (entry in videos) {
            val item = entry as? JsonObject ?: continue
            val id = item.ttStr("id")
            if (id.isBlank()) continue
            val title = item.ttStr("title").ifBlank { item.ttStr("video_description") }.ifBlank { "TikTok Videosu" }
            val createSec = item.ttLong("create_time")
            val publishedMs = if (createSec > 0L) createSec * 1_000L else nowProvider()
            list += RecentVideo(
                id = id,
                platform = PlatformType.TIKTOK,
                title = title,
                views = item.ttLong("view_count"),
                likes = item.ttLong("like_count"),
                comments = item.ttLong("comment_count"),
                publishedAtEpochMs = publishedMs,
                url = item.ttStr("share_url").ifBlank { null },
            )
        }
        return list.sortedByDescending { it.publishedAtEpochMs }.take(10)
    }

    private fun extractApiError(body: String): String? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val errObj = root["error"] as? JsonObject
        val errMsg = errObj?.ttStr("message").orEmpty()
        if (errMsg.isNotBlank() && errObj?.ttStr("code") != "ok") return errMsg
        return root.ttStr("error_description").ifBlank { null }
    }

    private fun executeAuthorized(request: Request, label: String): TikTokHttpResult {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (response.code == 401) {
                    return TikTokHttpResult.Unauthorized
                }
                if (!response.isSuccessful) {
                    val msg = extractApiError(bodyText) ?: "$label API hatası (HTTP ${response.code})."
                    return TikTokHttpResult.Error(msg)
                }
                if (bodyText.isBlank()) {
                    TikTokHttpResult.Error("$label API boş yanıt döndürdü.")
                } else {
                    TikTokHttpResult.Success(bodyText)
                }
            }
        } catch (_: SocketTimeoutException) {
            TikTokHttpResult.Error("$label API isteği zaman aşımına uğradı.")
        } catch (io: IOException) {
            TikTokHttpResult.Error("$label ağ hatası: ${io.message ?: "bağlantı kurulamadı"}")
        }
    }

    private sealed interface TikTokHttpResult {
        data class Success(val body: String) : TikTokHttpResult
        data object Unauthorized : TikTokHttpResult
        data class Error(val message: String) : TikTokHttpResult
    }

    companion object {
        const val REDIRECT_URI = "https://mertalikocak.github.io/mak-app/callback"
        private const val SCOPES = "user.info.basic,user.info.stats,video.list"
        private const val TOKEN_REFRESH_LEEWAY_MS = 5 * 60 * 1_000L

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}

private fun JsonObject.ttStr(key: String): String =
    (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

private fun JsonObject.ttLong(key: String): Long {
    val primitive = this[key] as? JsonPrimitive ?: return 0L
    return primitive.longOrNull ?: primitive.contentOrNull?.toLongOrNull() ?: 0L
}
