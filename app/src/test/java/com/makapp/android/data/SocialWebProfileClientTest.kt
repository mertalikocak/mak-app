package com.makapp.android.data

import com.makapp.android.core.model.PlatformType
import com.makapp.android.data.remote.RemoteChannelData
import com.makapp.android.data.remote.RemoteFetchResult
import com.makapp.android.data.remote.SocialWebProfileClient
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialWebProfileClientTest {

    private val client = SocialWebProfileClient(nowProvider = { 1_734_500_000_000L })

    @Test
    fun `parseTikTokHtml parses universal rehydration script with stats and videos`() {
        val html = """
            <html>
            <head><title>TikTok</title></head>
            <body>
            <script id="__UNIVERSAL_DATA_FOR_REHYDRATION__" type="application/json">
            {
              "__DEFAULT_SCOPE__": {
                "webapp.user-detail": {
                  "userInfo": {
                    "user": {
                      "uniqueId": "makappstudio",
                      "nickname": "MakApp Stüdyo"
                    },
                    "stats": {
                      "followerCount": 42500,
                      "heartCount": 310000
                    }
                  },
                  "itemList": [
                    {
                      "id": "741234567890",
                      "desc": "İlk kısa video",
                      "createTime": 1734400000,
                      "stats": {
                        "playCount": 18500,
                        "diggCount": 1200,
                        "commentCount": 45
                      }
                    },
                    {
                      "id": "741234567891",
                      "desc": "İkinci video",
                      "createTime": 1734450000,
                      "stats": {
                        "playCount": 9500,
                        "diggCount": 700,
                        "commentCount": 19
                      }
                    }
                  ]
                }
              }
            }
            </script>
            </body>
            </html>
        """.trimIndent()

        val result = client.parseTikTokHtml(html, "@makappstudio")
        assertTrue(result is RemoteFetchResult.Success)
        val data = (result as RemoteFetchResult.Success).data
        assertEquals(PlatformType.TIKTOK, data.platform)
        assertEquals("@makappstudio", data.handle)
        assertEquals("MakApp Stüdyo", data.displayName)
        assertEquals(42_500L, data.followers)
        assertEquals(28_000L, data.totalViews)
        assertEquals(310_000L, data.totalLikes)
        assertEquals(2, data.recentVideos.size)
        assertEquals("741234567891", data.recentVideos.first().id)
    }

    @Test
    fun `parseTikTokHtml returns Error when script payload is missing`() {
        val result = client.parseTikTokHtml("<html><body>Captcha required</body></html>", "makapp")
        assertTrue(result is RemoteFetchResult.Error)
    }

    @Test
    fun `parseInstagramWebProfileJson extracts followers and video metrics`() {
        val body = """
            {
              "data": {
                "user": {
                  "username": "makappstudio",
                  "full_name": "MakApp Studio",
                  "edge_followed_by": { "count": 19400 },
                  "edge_owner_to_timeline_media": {
                    "edges": [
                      {
                        "node": {
                          "id": "101",
                          "shortcode": "ABC123",
                          "is_video": true,
                          "video_play_count": 14200,
                          "edge_liked_by": { "count": 880 },
                          "edge_media_to_comment": { "count": 34 },
                          "taken_at_timestamp": 1734450000,
                          "edge_media_to_caption": {
                            "edges": [{ "node": { "text": "Yeni Reels yayında" } }]
                          }
                        }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val result = client.parseInstagramWebProfileJson(body, "makappstudio")
        assertTrue(result is RemoteFetchResult.Success)
        val data = (result as RemoteFetchResult.Success).data
        assertEquals(PlatformType.INSTAGRAM, data.platform)
        assertEquals("@makappstudio", data.handle)
        assertEquals("MakApp Studio", data.displayName)
        assertEquals(19_400L, data.followers)
        assertEquals(14_200L, data.totalViews)
        assertEquals(880L, data.totalLikes)
        assertEquals(1, data.recentVideos.size)
        assertEquals("https://www.instagram.com/p/ABC123/", data.recentVideos.single().url)
    }

    @Test
    fun `parseInstagramWebProfileJson returns Error on non-JSON login page`() {
        val result = client.parseInstagramWebProfileJson("<!DOCTYPE html><html>Login</html>", "makapp")
        assertTrue(result is RemoteFetchResult.Error)
    }

    @Test
    fun `hybrid data source skips Apify fallback when free reader succeeds`() = runTest {
        var fallbackCalled = false
        val hybrid = SocialWebProfileClient.asHybridDataSource(
            primary = { _, username ->
                RemoteFetchResult.Success(
                    RemoteChannelData(
                        platform = PlatformType.TIKTOK,
                        handle = "@$username",
                        displayName = username,
                        followers = 100L,
                        totalViews = 500L,
                        totalLikes = 40L,
                        recentVideos = emptyList(),
                    )
                )
            },
            fallback = { _, _ ->
                fallbackCalled = true
                RemoteFetchResult.Error("Should not run")
            },
        )

        val result = hybrid("apify-token", "makapp")
        assertTrue(result is RemoteFetchResult.Success)
        assertFalse(fallbackCalled)
    }

    @Test
    fun `hybrid data source falls back to Apify only when primary fails and token is present`() = runTest {
        var fallbackCalledWithToken: String? = null
        val hybrid = SocialWebProfileClient.asHybridDataSource(
            primary = { _, _ -> RemoteFetchResult.Error("Bot engeli") },
            fallback = { token, username ->
                fallbackCalledWithToken = token
                RemoteFetchResult.Success(
                    RemoteChannelData(
                        platform = PlatformType.INSTAGRAM,
                        handle = "@$username",
                        displayName = username,
                        followers = 200L,
                        totalViews = 1_000L,
                        totalLikes = 50L,
                        recentVideos = emptyList(),
                    )
                )
            },
        )

        val withoutToken = hybrid("", "makapp")
        assertTrue(withoutToken is RemoteFetchResult.Error)
        assertEquals(null, fallbackCalledWithToken)

        val withToken = hybrid("apify_123", "makapp")
        assertTrue(withToken is RemoteFetchResult.Success)
        assertEquals("apify_123", fallbackCalledWithToken)
    }
}
