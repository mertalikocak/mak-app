package com.makapp.android.data

import com.makapp.android.core.model.PlatformType
import com.makapp.android.data.remote.InstagramGraphApiClient
import com.makapp.android.data.remote.TikTokDisplayApiClient
import com.makapp.android.data.remote.TikTokTokenResult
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
