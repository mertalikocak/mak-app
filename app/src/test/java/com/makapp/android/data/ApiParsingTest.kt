package com.makapp.android.data

import com.makapp.android.core.model.PlatformType
import com.makapp.android.data.remote.ApifyApiClient
import com.makapp.android.data.remote.RemoteFetchResult
import com.makapp.android.data.remote.YouTubeApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiParsingTest {

    private val youTubeClient = YouTubeApiClient()
    private val apifyClient = ApifyApiClient(nowProvider = { 1_766_000_000_000L })

    @Test
    fun `normalizeChannelInput handles UC id, handle, and youtube urls`() {
        val uc = youTubeClient.normalizeChannelInput("UC1234567890abcdef1234")
        assertEquals(YouTubeApiClient.ChannelQueryKind.ID, uc.kind)
        assertEquals("UC1234567890abcdef1234", uc.value)

        val handle = youTubeClient.normalizeChannelInput("@makappstudio")
        assertEquals(YouTubeApiClient.ChannelQueryKind.HANDLE, handle.kind)
        assertEquals("makappstudio", handle.value)

        val handleUrl = youTubeClient.normalizeChannelInput("https://www.youtube.com/@makappstudio/")
        assertEquals(YouTubeApiClient.ChannelQueryKind.HANDLE, handleUrl.kind)
        assertEquals("makappstudio", handleUrl.value)

        val idUrl = youTubeClient.normalizeChannelInput("https://youtube.com/channel/UCabcdef1234567890")
        assertEquals(YouTubeApiClient.ChannelQueryKind.ID, idUrl.kind)
        assertEquals("UCabcdef1234567890", idUrl.value)

        val userUrl = youTubeClient.normalizeChannelInput("https://www.youtube.com/user/makapp")
        assertEquals(YouTubeApiClient.ChannelQueryKind.USERNAME, userUrl.kind)
        assertEquals("makapp", userUrl.value)
    }

    @Test
    fun `youtube channel, playlist, and videos json parse cleanly`() {
        val channelJson = """
            {
              "items": [
                {
                  "id": "UC123456789012",
                  "snippet": {
                    "title": "MakApp Stüdyo",
                    "customUrl": "@makappstudio"
                  },
                  "statistics": {
                    "subscriberCount": "148400",
                    "viewCount": "2840500"
                  },
                  "contentDetails": {
                    "relatedPlaylists": {
                      "uploads": "UU123456789012"
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val channelResult = youTubeClient.parseChannelResponse(channelJson)
        assertTrue(channelResult is YouTubeApiClient.ChannelLookupResult.Found)
        val channel = (channelResult as YouTubeApiClient.ChannelLookupResult.Found).channel
        assertEquals("MakApp Stüdyo", channel.title)
        assertEquals("@makappstudio", channel.customUrl)
        assertEquals(148_400L, channel.subscriberCount)
        assertEquals(2_840_500L, channel.viewCount)
        assertEquals("UU123456789012", channel.uploadsPlaylistId)

        val playlistJson = """
            {
              "items": [
                { "contentDetails": { "videoId": "vid1" } },
                { "contentDetails": { "videoId": "vid2" } }
              ]
            }
        """.trimIndent()

        val idsResult = youTubeClient.parsePlaylistItemsResponse(playlistJson)
        assertTrue(idsResult is YouTubeApiClient.VideoIdsResult.Success)
        assertEquals(listOf("vid1", "vid2"), (idsResult as YouTubeApiClient.VideoIdsResult.Success).ids)

        val videosJson = """
            {
              "items": [
                {
                  "id": "vid1",
                  "snippet": {
                    "title": "Ses Tasarımı İpuçları",
                    "publishedAt": "2026-12-10T14:30:00Z"
                  },
                  "statistics": {
                    "viewCount": "84200",
                    "likeCount": "5140",
                    "commentCount": "312"
                  }
                },
                {
                  "id": "vid2",
                  "snippet": {
                    "title": "Renk Dengesi Rehberi",
                    "publishedAt": "2026-12-12T10:00:00Z"
                  },
                  "statistics": {
                    "viewCount": "61500",
                    "likeCount": "3890",
                    "commentCount": "218"
                  }
                }
              ]
            }
        """.trimIndent()

        val videosResult = youTubeClient.parseVideosResponse(videosJson)
        assertTrue(videosResult is YouTubeApiClient.VideosResult.Success)
        val videos = (videosResult as YouTubeApiClient.VideosResult.Success).videos
        assertEquals(2, videos.size)
        // Sorted descending by publishedAtEpochMs
        assertEquals("yt_vid2", videos[0].id)
        assertEquals("Renk Dengesi Rehberi", videos[0].title)
        assertEquals(61_500L, videos[0].views)
        assertEquals(3_890L, videos[0].likes)
        assertEquals(218L, videos[0].comments)
        assertEquals("https://www.youtube.com/watch?v=vid2", videos[0].url)
    }

    @Test
    fun `youtube error json maps to clean Turkish error messages`() {
        val keyInvalidBody = """
            {
              "error": {
                "code": 400,
                "message": "API key not valid. Please pass a valid API key.",
                "errors": [{ "reason": "keyInvalid" }]
              }
            }
        """.trimIndent()
        assertEquals(
            "YouTube API anahtarı geçersiz.",
            youTubeClient.parseYouTubeError(400, keyInvalidBody),
        )

        val quotaBody = """
            {
              "error": {
                "code": 403,
                "message": "Quota exceeded",
                "errors": [{ "reason": "quotaExceeded" }]
              }
            }
        """.trimIndent()
        assertEquals(
            "YouTube API günlük kotası doldu.",
            youTubeClient.parseYouTubeError(403, quotaBody),
        )
    }

    @Test
    fun `instagram apify response parses defensively with negative likes coerced and fallback urls`() {
        val instagramJson = """
            [
              {
                "username": "makappstudio",
                "fullName": "MakApp Stüdyo",
                "followersCount": 92600,
                "latestPosts": [
                  {
                    "id": "p1",
                    "shortCode": "C123ABC",
                    "caption": "Işık Kurulumu Tek Plan\nDetaylar açıklamada",
                    "videoPlayCount": 112400,
                    "likesCount": 8420,
                    "commentsCount": 194,
                    "timestamp": "2026-12-16T18:00:00Z"
                  },
                  {
                    "shortCode": "C456DEF",
                    "caption": "Gizli beğeni testi",
                    "videoViewCount": 50000,
                    "likesCount": -1,
                    "commentsCount": 42,
                    "timestamp": 1765800000
                  }
                ]
              }
            ]
        """.trimIndent()

        val result = apifyClient.parseInstagramResponse(instagramJson, "makappstudio")
        assertTrue(result is RemoteFetchResult.Success)
        val data = (result as RemoteFetchResult.Success).data
        assertEquals(PlatformType.INSTAGRAM, data.platform)
        assertEquals("@makappstudio", data.handle)
        assertEquals("MakApp Stüdyo", data.displayName)
        assertEquals(92_600L, data.followers)
        assertEquals(162_400L, data.totalViews)
        assertEquals(8_420L, data.totalLikes)
        assertEquals(2, data.recentVideos.size)

        val firstPost = data.recentVideos.first { it.id == "ig_p1" }
        assertEquals("Işık Kurulumu Tek Plan", firstPost.title)
        assertEquals(112_400L, firstPost.views)
        assertEquals(8_420L, firstPost.likes)
        assertEquals(194L, firstPost.comments)
        assertEquals("https://www.instagram.com/p/C123ABC/", firstPost.url)

        val secondPost = data.recentVideos.first { it.id == "ig_C456DEF" }
        assertEquals(50_000L, secondPost.views)
        assertEquals(0L, secondPost.likes)
        assertEquals(1_765_800_000_000L, secondPost.publishedAtEpochMs)
    }

    @Test
    fun `instagram empty dataset returns Turkish not found error`() {
        val result = apifyClient.parseInstagramResponse("[]", "yokboylehesap")
        assertTrue(result is RemoteFetchResult.Error)
        assertTrue((result as RemoteFetchResult.Error).message.contains("Instagram profili bulunamadı"))
    }

    @Test
    fun `tiktok apify response parses authorMeta and video items cleanly`() {
        val tiktokJson = """
            [
              {
                "id": "74123456789",
                "text": "Üç Dakikada Mikrofon Yerleşimi #ses #kurgu",
                "playCount": 248900,
                "diggCount": 19400,
                "commentCount": 426,
                "webVideoUrl": "https://www.tiktok.com/@makappstudio/video/74123456789",
                "createTime": 1765900000,
                "authorMeta": {
                  "name": "makappstudio",
                  "nickName": "MakApp Stüdyo",
                  "fans": 214800,
                  "heart": 342600
                }
              },
              {
                "id": "74123456790",
                "text": "Kablo Düzeni Rehberi",
                "playCount": 194300,
                "diggCount": 14850,
                "commentCount": 285,
                "webVideoUrl": "https://www.tiktok.com/@makappstudio/video/74123456790",
                "createTimeISO": "2025-12-15T12:00:00Z"
              }
            ]
        """.trimIndent()

        val result = apifyClient.parseTikTokResponse(tiktokJson, "makappstudio")
        assertTrue(result is RemoteFetchResult.Success)
        val data = (result as RemoteFetchResult.Success).data
        assertEquals(PlatformType.TIKTOK, data.platform)
        assertEquals("@makappstudio", data.handle)
        assertEquals("MakApp Stüdyo", data.displayName)
        assertEquals(214_800L, data.followers)
        assertEquals(443_200L, data.totalViews)
        assertEquals(342_600L, data.totalLikes)
        assertEquals(2, data.recentVideos.size)

        val newest = data.recentVideos.first()
        assertEquals("tt_74123456789", newest.id)
        assertEquals(248_900L, newest.views)
        assertEquals(19_400L, newest.likes)
        assertEquals(426L, newest.comments)
        assertNotNull(newest.url)
    }

    @Test
    fun `instagram zero videoPlayCount falls back to positive videoViewCount`() {
        val instagramJson = """
            [
              {
                "username": "makappstudio",
                "followersCount": 1200,
                "latestPosts": [
                  {
                    "id": "p_fallback",
                    "shortCode": "ABC123",
                    "videoPlayCount": 0,
                    "videoViewCount": 34500,
                    "likesCount": 910,
                    "commentsCount": 25,
                    "timestamp": "2026-12-17T12:00:00Z"
                  }
                ]
              }
            ]
        """.trimIndent()

        val result = apifyClient.parseInstagramResponse(instagramJson, "makappstudio")
        assertTrue(result is RemoteFetchResult.Success)
        val data = (result as RemoteFetchResult.Success).data
        assertEquals(34_500L, data.totalViews)
        assertEquals(34_500L, data.recentVideos.first().views)
    }

    @Test
    fun `instagram reels response parses play counts and merges into zero-view profile`() {
        val profileJson = """
            [
              {
                "username": "makappstudio",
                "fullName": "MakApp Stüdyo",
                "followersCount": 14500,
                "latestPosts": [
                  {
                    "id": "1001",
                    "shortCode": "ReelOne1",
                    "url": "https://www.instagram.com/p/ReelOne1/",
                    "caption": "Kamera Açısı Denemesi",
                    "likesCount": 320,
                    "commentsCount": 12,
                    "timestamp": "2026-12-16T10:00:00Z"
                  }
                ]
              }
            ]
        """.trimIndent()

        val profileResult = apifyClient.parseInstagramResponse(profileJson, "makappstudio")
        assertTrue(profileResult is RemoteFetchResult.Success)
        val profileData = (profileResult as RemoteFetchResult.Success).data
        assertEquals(0L, profileData.totalViews)

        val reelsJson = """
            [
              {
                "id": "9991001",
                "shortCode": "ReelOne1",
                "url": "https://www.instagram.com/reel/ReelOne1/",
                "caption": "Kamera Açısı Denemesi",
                "videoPlayCount": 82400,
                "likesCount": 350,
                "commentsCount": 15,
                "timestamp": "2026-12-16T10:00:00Z"
              },
              {
                "id": "9991002",
                "shortCode": "ReelTwo2",
                "url": "https://www.instagram.com/reel/ReelTwo2/",
                "caption": "Yeni Mikrofon Testi",
                "videoPlayCount": 41600,
                "likesCount": 210,
                "commentsCount": 8,
                "timestamp": "2026-12-17T10:00:00Z"
              }
            ]
        """.trimIndent()

        val reels = apifyClient.parseInstagramReelsResponse(reelsJson)
        assertEquals(2, reels.size)

        val merged = apifyClient.mergeInstagramProfileWithReels(profileData, reels)
        assertEquals(14_500L, merged.followers)
        assertEquals(124_000L, merged.totalViews)
        assertEquals(560L, merged.totalLikes)
        assertEquals(2, merged.recentVideos.size)
        assertEquals("ig_1001", merged.recentVideos.first { it.url?.contains("ReelOne1") == true }.id)
        assertEquals(82_400L, merged.recentVideos.first { it.id == "ig_1001" }.views)
    }
}
