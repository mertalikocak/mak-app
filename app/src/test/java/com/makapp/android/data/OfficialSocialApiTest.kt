package com.makapp.android.data

import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.RecentVideo
import com.makapp.android.data.remote.InstagramGraphApiClient
import com.makapp.android.data.remote.TikTokDisplayApiClient
import com.makapp.android.data.remote.TikTokTokenResult
import com.makapp.android.ui.social.latestVideoPerPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialSocialApiTest {

    private val igClient = InstagramGraphApiClient(nowProvider = { 1_734_600_000_000L })
    private val ttClient = TikTokDisplayApiClient(nowProvider = { 1_734_600_000_000L })

    @Test
    fun `InstagramGraphApiClient parses profile, media, and insights views`() {
        val profileJson = """
            {
              "id": "17841479861831553",
              "username": "merakettinmisende",
              "name": "Mert Ali",
              "followers_count": 12450
            }
        """.trimIndent()
        val profile = igClient.parseProfileJson(profileJson)
        assertNotNull(profile)
        assertEquals("merakettinmisende", profile?.username)
        assertEquals(12_450L, profile?.followers)

        val mediaJson = """
            {
              "data": [
                {
                  "id": "1801",
                  "caption": "Yeni Reels\nDetaylar aşağıda",
                  "like_count": 430,
                  "comments_count": 22,
                  "media_type": "REELS",
                  "permalink": "https://www.instagram.com/reel/XYZ/",
                  "timestamp": "2026-12-19T12:00:00+0000"
                }
              ]
            }
        """.trimIndent()
        val media = igClient.parseMediaListJson(mediaJson)
        assertEquals(1, media.size)
        assertTrue(media.single().isVideo)
        assertEquals("Yeni Reels", media.single().video.title)
        assertEquals(430L, media.single().video.likes)
        assertEquals(22L, media.single().video.comments)

        val insightsJson = """
            {
              "data": [
                {
                  "name": "views",
                  "values": [{ "value": 9840 }]
                }
              ]
            }
        """.trimIndent()
        assertEquals(9_840L, igClient.parseInsightViewsJson(insightsJson))
    }

    @Test
    fun `InstagramGraphApiClient returns null profile when error payload is returned`() {
        val errorJson = """{"error":{"message":"Invalid OAuth access token.","type":"OAuthException","code":190}}"""
        assertNull(igClient.parseProfileJson(errorJson))
    }

    @Test
    fun `InstagramGraphApiClient extractGraphError includes code and error_subcode when present`() {
        val withSubcode = """
            {"error":{"message":"API access blocked.","type":"OAuthException","code":200,"error_subcode":5258005}}
        """.trimIndent()
        assertEquals("API access blocked. (code 200/5258005)", igClient.extractGraphError(withSubcode))

        val withoutSubcode = """
            {"error":{"message":"Invalid OAuth access token.","type":"OAuthException","code":190}}
        """.trimIndent()
        assertEquals("Invalid OAuth access token. (code 190)", igClient.extractGraphError(withoutSubcode))
    }

    @Test
    fun `latestVideoPerPlatform returns only the newest video per platform`() {
        val videos = listOf(
            RecentVideo("yt_old", PlatformType.YOUTUBE, "Eski YT", 100L, 10L, 1L, 1_000L, null),
            RecentVideo("yt_new", PlatformType.YOUTUBE, "Yeni YT", 250L, 25L, 2L, 3_000L, null),
            RecentVideo("ig_new", PlatformType.INSTAGRAM, "Yeni IG", 500L, 40L, 3L, 4_000L, null),
            RecentVideo("ig_old", PlatformType.INSTAGRAM, "Eski IG", 900L, 80L, 5L, 2_000L, null),
            RecentVideo("tt_only", PlatformType.TIKTOK, "Tek TT", 1_200L, 90L, 7L, 5_000L, null),
        )
        val latest = latestVideoPerPlatform(videos)
        assertEquals(3, latest.size)
        assertEquals("yt_new", latest[PlatformType.YOUTUBE]?.id)
        assertEquals("ig_new", latest[PlatformType.INSTAGRAM]?.id)
        assertEquals("tt_only", latest[PlatformType.TIKTOK]?.id)
    }

    @Test
    fun `InstagramGraphApiClient parses +0000 and ISO timestamps accurately for latest video sorting`() {
        assertEquals(1_797_681_600_000L, igClient.parseTimestampMs("2026-12-19T12:00:00+0000"))
        assertEquals(1_797_670_800_000L, igClient.parseTimestampMs("2026-12-19T12:00:00+0300"))
        assertEquals(1_797_681_600_000L, igClient.parseTimestampMs("2026-12-19T12:00:00+00:00"))
        assertEquals(1_797_681_600_000L, igClient.parseTimestampMs("2026-12-19T12:00:00Z"))
        assertEquals(0L, igClient.parseTimestampMs("invalid-timestamp"))

        val mediaJson = """
            {
              "data": [
                {
                  "id": "ig_newest",
                  "caption": "En Yeni Video",
                  "like_count": 500,
                  "comments_count": 20,
                  "media_type": "REELS",
                  "timestamp": "2026-12-22T15:00:00+0000"
                },
                {
                  "id": "ig_older",
                  "caption": "Eski Video",
                  "like_count": 900,
                  "comments_count": 40,
                  "media_type": "REELS",
                  "timestamp": "2026-12-10T10:00:00+0000"
                }
              ]
            }
        """.trimIndent()
        val parsed = igClient.parseMediaListJson(mediaJson).map { it.video }
        val latest = latestVideoPerPlatform(parsed)
        assertEquals("ig_newest", latest[PlatformType.INSTAGRAM]?.id)
    }

    @Test
    fun `TikTokDisplayApiClient extracts auth code from callback URL or raw code`() {
        val callbackUrl = "https://mertalikocak.github.io/mak-app/callback?code=abc%2A123%21&scopes=user.info.basic&state=makapp"
        assertEquals("abc*123!", ttClient.extractAuthCode(callbackUrl))
        assertEquals("raw_code_99", ttClient.extractAuthCode("  raw_code_99  "))
    }

    @Test
    fun `TikTokDisplayApiClient parses token, user info, and video list responses`() {
        val tokenJson = """
            {
              "access_token": "act.12345",
              "refresh_token": "rft.67890",
              "expires_in": 86400
            }
        """.trimIndent()
        val tokenResult = ttClient.parseTokenJson(tokenJson)
        assertTrue(tokenResult is TikTokTokenResult.Success)
        val bundle = (tokenResult as TikTokTokenResult.Success).bundle
        assertEquals("act.12345", bundle.accessToken)
        assertEquals("rft.67890", bundle.refreshToken)
        assertEquals(1_734_600_000_000L + 86_400_000L, bundle.expiresAtEpochMs)

        val userJson = """
            {
              "data": {
                "user": {
                  "open_id": "open_1",
                  "username": "merttt",
                  "display_name": "Mert TikTok",
                  "follower_count": 33200,
                  "likes_count": 195000
                }
              },
              "error": { "code": "ok" }
            }
        """.trimIndent()
        val user = ttClient.parseUserInfoJson(userJson)
        assertNotNull(user)
        assertEquals("merttt", user?.username)
        assertEquals(33_200L, user?.followers)
        assertEquals(195_000L, user?.likes)

        val videoListJson = """
            {
              "data": {
                "videos": [
                  {
                    "id": "v1",
                    "title": "Test TikTok",
                    "create_time": 1734500000,
                    "share_url": "https://www.tiktok.com/@merttt/video/v1",
                    "view_count": 15400,
                    "like_count": 910,
                    "comment_count": 14
                  }
                ]
              },
              "error": { "code": "ok" }
            }
        """.trimIndent()
        val videos = ttClient.parseVideoListJson(videoListJson)
        assertEquals(1, videos.size)
        assertEquals(PlatformType.TIKTOK, videos.single().platform)
        assertEquals(15_400L, videos.single().views)
        assertEquals(910L, videos.single().likes)
    }
}
