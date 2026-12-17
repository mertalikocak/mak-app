package com.makapp.android.data

import com.makapp.android.core.data.SettingsRepository
import com.makapp.android.core.model.AppSettings
import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.RecentVideo
import com.makapp.android.core.model.SyncResult
import com.makapp.android.data.local.ChannelStatsDao
import com.makapp.android.data.local.ChannelStatsEntity
import com.makapp.android.data.local.DailySnapshotDao
import com.makapp.android.data.local.DailySnapshotEntity
import com.makapp.android.data.local.RecentVideoDao
import com.makapp.android.data.local.RecentVideoEntity
import com.makapp.android.data.remote.InstagramDataSource
import com.makapp.android.data.remote.RemoteChannelData
import com.makapp.android.data.remote.RemoteFetchResult
import com.makapp.android.data.remote.TikTokDataSource
import com.makapp.android.data.remote.YouTubeDataSource
import com.makapp.android.data.repository.SocialRepositoryImpl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class SocialRepositoryTest {

    private val channelDao = FakeChannelStatsDao()
    private val snapshotDao = FakeDailySnapshotDao()
    private val videoDao = FakeRecentVideoDao()
    private val settingsRepo = FakeSettingsRepository()

    private var currentInstant = Instant.parse("2026-12-17T12:00:00Z")
    private val mutableClock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?) = this
        override fun instant() = currentInstant
    }

    private var youTubeHandler: (String, String) -> RemoteFetchResult = { _, _ ->
        RemoteFetchResult.Error("Yapılandırılmadı")
    }
    private var instagramHandler: (String, String) -> RemoteFetchResult = { _, _ ->
        RemoteFetchResult.Error("Yapılandırılmadı")
    }
    private var tikTokHandler: (String, String) -> RemoteFetchResult = { _, _ ->
        RemoteFetchResult.Error("Yapılandırılmadı")
    }

    private fun createRepository(): SocialRepositoryImpl = SocialRepositoryImpl(
        channelStatsDao = channelDao,
        dailySnapshotDao = snapshotDao,
        recentVideoDao = videoDao,
        settingsRepository = settingsRepo,
        youTubeDataSource = YouTubeDataSource { k, c -> youTubeHandler(k, c) },
        instagramDataSource = InstagramDataSource { t, u -> instagramHandler(t, u) },
        tikTokDataSource = TikTokDataSource { t, u -> tikTokHandler(t, u) },
        clock = mutableClock,
    )

    @Test
    fun `observeDashboard seeds Turkish demo data when empty and unconfigured`() = runTest {
        val repo = createRepository()

        val state = repo.observeDashboard().first { it.channels.isNotEmpty() }

        assertTrue(state.isDemoMode)
        assertEquals(3, state.channels.size)
        assertTrue(state.channels.all { it.displayName == "MakApp Stüdyo" && it.handle == "@makappstudio" && it.isDemo })
        assertEquals(21, state.snapshots.size) // 7 days x 3 platforms
        assertEquals(6, state.recentVideos.size)
        assertNull(state.errorMessage)
        assertTrue(state.totalViews > 0L)
        assertTrue(state.totalFollowers > 0L)
        assertTrue(state.totalLikes > 0L)
        // Verify no emojis or exclamation marks in demo titles
        state.recentVideos.forEach { video ->
            assertFalse(video.title.contains("!"))
            assertFalse(video.title.any { Character.getType(it) == Character.OTHER_SYMBOL.toInt() })
        }
    }

    @Test
    fun `refreshAll keeps demo data and returns Success when no platforms are configured`() = runTest {
        val repo = createRepository()
        val result = repo.refreshAll(force = true)

        assertTrue(result is SyncResult.Success)
        val snapshot = repo.getWidgetSnapshot()
        assertTrue(snapshot.isDemoMode)
        assertEquals(3, snapshot.channels.size)
    }

    @Test
    fun `transition from demo to real clears demo rows and subsequent sync computes deltas`() = runTest {
        val repo = createRepository()
        // Seed demo first
        val initialDemo = repo.getWidgetSnapshot()
        assertTrue(initialDemo.isDemoMode)

        // Configure YouTube only
        settingsRepo.updateSettings(
            AppSettings(
                youtubeApiKey = "yt-key",
                youtubeChannelInput = "@makappreal",
            )
        )

        youTubeHandler = { _, _ ->
            RemoteFetchResult.Success(
                RemoteChannelData(
                    platform = PlatformType.YOUTUBE,
                    handle = "@makappreal",
                    displayName = "MakApp Gerçek",
                    followers = 10_000L,
                    totalViews = 200_000L,
                    totalLikes = 15_000L,
                    recentVideos = listOf(
                        RecentVideo(
                            id = "yt_real_1",
                            platform = PlatformType.YOUTUBE,
                            title = "Gerçek Video 1",
                            views = 25_000L,
                            likes = 1_500L,
                            comments = 80L,
                            publishedAtEpochMs = currentInstant.toEpochMilli(),
                            url = "https://www.youtube.com/watch?v=real_1",
                        )
                    ),
                )
            )
        }

        val firstSync = repo.refreshAll(force = true)
        assertTrue(firstSync is SyncResult.Success)

        val afterFirst = repo.getWidgetSnapshot()
        assertFalse(afterFirst.isDemoMode)
        assertEquals(1, afterFirst.channels.size)
        val ytChannel1 = afterFirst.channels.single()
        assertEquals(0L, ytChannel1.followerDelta)
        assertEquals(0L, ytChannel1.viewsDelta)
        assertEquals(0L, ytChannel1.likesDelta)
        // Demo snapshots and videos were cleared; only today's snapshot and real video remain
        assertEquals(1, afterFirst.snapshots.size)
        assertEquals("2026-12-17", afterFirst.snapshots.single().dateIso)
        assertEquals(1, afterFirst.recentVideos.size)
        assertEquals("yt_real_1", afterFirst.recentVideos.single().id)

        // Advance to next day and return increased metrics
        currentInstant = Instant.parse("2026-12-18T12:00:00Z")
        youTubeHandler = { _, _ ->
            RemoteFetchResult.Success(
                RemoteChannelData(
                    platform = PlatformType.YOUTUBE,
                    handle = "@makappreal",
                    displayName = "MakApp Gerçek",
                    followers = 10_250L,
                    totalViews = 208_500L,
                    totalLikes = 15_600L,
                    recentVideos = emptyList(),
                )
            )
        }

        val secondSync = repo.refreshAll(force = true)
        assertTrue(secondSync is SyncResult.Success)

        val afterSecond = repo.getWidgetSnapshot()
        val ytChannel2 = afterSecond.channels.single()
        assertEquals(250L, ytChannel2.followerDelta)
        assertEquals(8_500L, ytChannel2.viewsDelta)
        assertEquals(600L, ytChannel2.likesDelta)
        assertEquals(2, afterSecond.snapshots.size)
        assertEquals(listOf("2026-12-17", "2026-12-18"), afterSecond.snapshots.map { it.dateIso })
    }

    @Test
    fun `partial failure saves succeeded platform and returns Partial`() = runTest {
        val repo = createRepository()
        settingsRepo.updateSettings(
            AppSettings(
                youtubeApiKey = "yt-key",
                youtubeChannelInput = "@makappreal",
                apifyToken = "apify-tok",
                instagramUsername = "makappreal",
            )
        )

        youTubeHandler = { _, _ ->
            RemoteFetchResult.Success(
                RemoteChannelData(
                    platform = PlatformType.YOUTUBE,
                    handle = "@makappreal",
                    displayName = "MakApp Gerçek",
                    followers = 5_000L,
                    totalViews = 90_000L,
                    totalLikes = 4_000L,
                    recentVideos = emptyList(),
                )
            )
        }
        instagramHandler = { _, _ ->
            RemoteFetchResult.Error("Apify kullanım kredisi yetersiz.")
        }

        val result = repo.refreshAll(force = true)
        assertTrue(result is SyncResult.Partial)
        val message = (result as SyncResult.Partial).message
        assertTrue(message.contains("Instagram"))
        assertTrue(message.contains("Apify kullanım kredisi yetersiz."))

        val state = repo.getWidgetSnapshot()
        assertEquals(1, state.channels.size)
        assertEquals(PlatformType.YOUTUBE, state.channels.single().platform)
        assertEquals(message, state.errorMessage)
    }

    @Test
    fun `all configured failures return Error without wiping existing stats`() = runTest {
        val repo = createRepository()
        // Pre-populate existing real channel
        channelDao.upsertAll(
            listOf(
                ChannelStatsEntity(
                    platform = PlatformType.YOUTUBE.name,
                    handle = "@makappreal",
                    displayName = "MakApp Gerçek",
                    followers = 5_000L,
                    totalViews = 90_000L,
                    totalLikes = 4_000L,
                    followerDelta = 100L,
                    viewsDelta = 1_000L,
                    likesDelta = 50L,
                    updatedAtEpochMs = currentInstant.toEpochMilli(),
                    isDemo = false,
                )
            )
        )

        settingsRepo.updateSettings(
            AppSettings(
                youtubeApiKey = "bad-key",
                youtubeChannelInput = "@makappreal",
            )
        )
        youTubeHandler = { _, _ -> RemoteFetchResult.Error("YouTube API anahtarı geçersiz.") }

        val result = repo.refreshAll(force = true)
        assertTrue(result is SyncResult.Error)
        assertTrue((result as SyncResult.Error).message.contains("YouTube API anahtarı geçersiz."))

        val state = repo.getWidgetSnapshot()
        assertEquals(1, state.channels.size)
        assertEquals(5_000L, state.channels.single().followers)
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val state = MutableStateFlow(AppSettings())
        override fun observeSettings(): Flow<AppSettings> = state
        override suspend fun getSettings(): AppSettings = state.value
        override suspend fun updateSettings(settings: AppSettings) {
            state.value = settings
        }
    }

    private class FakeChannelStatsDao : ChannelStatsDao {
        private val rows = MutableStateFlow<Map<String, ChannelStatsEntity>>(emptyMap())

        override fun observeAll(): Flow<List<ChannelStatsEntity>> =
            rows.map { it.values.sortedBy { entity -> entity.platform } }

        override suspend fun getAll(): List<ChannelStatsEntity> =
            rows.value.values.sortedBy { it.platform }

        override suspend fun upsertAll(items: List<ChannelStatsEntity>) {
            val next = rows.value.toMutableMap()
            items.forEach { next[it.platform] = it }
            rows.value = next
        }

        override suspend fun deleteByPlatform(platform: String) {
            rows.value = rows.value - platform
        }

        override suspend fun deleteDemo() {
            rows.value = rows.value.filterValues { !it.isDemo }
        }

        override suspend fun clearAll() {
            rows.value = emptyMap()
        }
    }

    private class FakeDailySnapshotDao : DailySnapshotDao {
        private val rows = MutableStateFlow<Map<Pair<String, String>, DailySnapshotEntity>>(emptyMap())

        override fun observeAll(): Flow<List<DailySnapshotEntity>> =
            rows.map { map ->
                map.values.sortedWith(compareBy({ it.dateIso }, { it.platform }))
            }

        override suspend fun getAll(): List<DailySnapshotEntity> =
            rows.value.values.sortedWith(compareBy({ it.dateIso }, { it.platform }))

        override suspend fun getLatestBefore(platform: String, beforeDateIso: String): DailySnapshotEntity? =
            rows.value.values
                .filter { it.platform == platform && it.dateIso < beforeDateIso }
                .maxByOrNull { it.dateIso }

        override suspend fun upsertAll(items: List<DailySnapshotEntity>) {
            val next = rows.value.toMutableMap()
            items.forEach { next[it.dateIso to it.platform] = it }
            rows.value = next
        }

        override suspend fun clearAll() {
            rows.value = emptyMap()
        }
    }

    private class FakeRecentVideoDao : RecentVideoDao {
        private val rows = MutableStateFlow<Map<String, RecentVideoEntity>>(emptyMap())

        override fun observeRecent(): Flow<List<RecentVideoEntity>> =
            rows.map { map ->
                map.values.sortedByDescending { it.publishedAtEpochMs }.take(30)
            }

        override suspend fun getRecent(): List<RecentVideoEntity> =
            rows.value.values.sortedByDescending { it.publishedAtEpochMs }.take(30)

        override suspend fun upsertAll(items: List<RecentVideoEntity>) {
            val next = rows.value.toMutableMap()
            items.forEach { next[it.id] = it }
            rows.value = next
        }

        override suspend fun deleteByPlatform(platform: String) {
            rows.value = rows.value.filterValues { it.platform != platform }
        }

        override suspend fun clearAll() {
            rows.value = emptyMap()
        }
    }
}
