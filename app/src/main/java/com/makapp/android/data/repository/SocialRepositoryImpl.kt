package com.makapp.android.data.repository

import com.makapp.android.core.data.SettingsRepository
import com.makapp.android.core.data.SocialRepository
import com.makapp.android.core.model.AppSettings
import com.makapp.android.core.model.ChannelStats
import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.RecentVideo
import com.makapp.android.core.model.SocialDashboardState
import com.makapp.android.core.model.SyncResult
import com.makapp.android.data.local.ChannelStatsDao
import com.makapp.android.data.local.ChannelStatsEntity
import com.makapp.android.data.local.DailySnapshotDao
import com.makapp.android.data.local.DailySnapshotEntity
import com.makapp.android.data.local.MakAppDatabase
import com.makapp.android.data.local.RecentVideoDao
import com.makapp.android.data.local.RecentVideoEntity
import com.makapp.android.data.local.toDomain
import com.makapp.android.data.local.toEntity
import com.makapp.android.data.remote.ApifyApiClient
import com.makapp.android.data.remote.InstagramDataSource
import com.makapp.android.data.remote.InstagramGraphApiClient
import com.makapp.android.data.remote.RemoteChannelData
import com.makapp.android.data.remote.RemoteFetchResult
import com.makapp.android.data.remote.SocialWebProfileClient
import com.makapp.android.data.remote.TikTokDataSource
import com.makapp.android.data.remote.TikTokDisplayApiClient
import com.makapp.android.data.remote.TikTokTokenBundle
import com.makapp.android.data.remote.YouTubeApiClient
import com.makapp.android.data.remote.YouTubeDataSource
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

class SocialRepositoryImpl(
    private val channelStatsDao: ChannelStatsDao,
    private val dailySnapshotDao: DailySnapshotDao,
    private val recentVideoDao: RecentVideoDao,
    private val settingsRepository: SettingsRepository,
    private val youTubeDataSource: YouTubeDataSource,
    private val instagramDataSource: InstagramDataSource,
    private val tikTokDataSource: TikTokDataSource,
    private val clock: Clock = Clock.systemDefaultZone(),
) : SocialRepository {

    private var officialInstagramClient: InstagramGraphApiClient? = null
    private var officialTikTokClient: TikTokDisplayApiClient? = null

    constructor(
        database: MakAppDatabase,
        settingsRepository: SettingsRepository,
        youTubeApiClient: YouTubeApiClient = YouTubeApiClient(),
        apifyApiClient: ApifyApiClient = ApifyApiClient(),
        socialWebProfileClient: SocialWebProfileClient = SocialWebProfileClient(),
        instagramGraphApiClient: InstagramGraphApiClient = InstagramGraphApiClient(),
        tikTokDisplayApiClient: TikTokDisplayApiClient = TikTokDisplayApiClient(),
        clock: Clock = Clock.systemDefaultZone(),
    ) : this(
        channelStatsDao = database.channelStatsDao(),
        dailySnapshotDao = database.dailySnapshotDao(),
        recentVideoDao = database.recentVideoDao(),
        settingsRepository = settingsRepository,
        youTubeDataSource = youTubeApiClient,
        instagramDataSource = socialWebProfileClient.asHybridInstagramDataSource(
            apifyApiClient.asInstagramDataSource(),
        ),
        tikTokDataSource = socialWebProfileClient.asHybridTikTokDataSource(
            apifyApiClient.asTikTokDataSource(),
        ),
        clock = clock,
    ) {
        this.officialInstagramClient = instagramGraphApiClient
        this.officialTikTokClient = tikTokDisplayApiClient
    }

    private val syncMutex = Mutex()
    private val seedMutex = Mutex()
    private val isRefreshingFlow = MutableStateFlow(false)
    private val errorMessageFlow = MutableStateFlow<String?>(null)

    override fun observeDashboard(): Flow<SocialDashboardState> {
        return combine(
            channelStatsDao.observeAll(),
            dailySnapshotDao.observeAll(),
            recentVideoDao.observeRecent(),
            isRefreshingFlow,
            errorMessageFlow,
        ) { channelEntities, snapshotEntities, videoEntities, isRefreshing, errorMessage ->
            if (channelEntities.isEmpty()) {
                seedDemoIfEmptyAndUnconfigured()
            }
            buildDashboardState(
                channelEntities = channelEntities,
                snapshotEntities = snapshotEntities,
                videoEntities = videoEntities,
                isRefreshing = isRefreshing,
                errorMessage = errorMessage,
            )
        }.onStart {
            seedDemoIfEmptyAndUnconfigured()
        }
    }

    override suspend fun getWidgetSnapshot(): SocialDashboardState {
        seedDemoIfEmptyAndUnconfigured()
        return buildDashboardState(
            channelEntities = channelStatsDao.getAll(),
            snapshotEntities = dailySnapshotDao.getAll(),
            videoEntities = recentVideoDao.getRecent(),
            isRefreshing = isRefreshingFlow.value,
            errorMessage = errorMessageFlow.value,
        )
    }

    override suspend fun refreshAll(force: Boolean): SyncResult = syncMutex.withLock {
        isRefreshingFlow.value = true
        try {
            val settings = settingsRepository.getSettings()
            val configured = configuredPlatforms(settings)

            if (configured.isEmpty()) {
                seedOrRefreshDemoData()
                errorMessageFlow.value = null
                return@withLock SyncResult.Success
            }

            val outcomes = fetchConfiguredPlatforms(settings, configured)
            val succeeded = outcomes.values.filterIsInstance<RemoteFetchResult.Success>().map { it.data }
            val errors = outcomes.entries.mapNotNull { (platform, outcome) ->
                (outcome as? RemoteFetchResult.Error)?.let { "${platform.displayName}: ${it.message}" }
            }

            if (succeeded.isEmpty()) {
                val combinedError = errors.joinToString(" | ").ifBlank { "Veriler alınamadı." }
                errorMessageFlow.value = combinedError
                return@withLock SyncResult.Error(combinedError)
            }

            persistSucceededPlatforms(
                succeeded = succeeded,
                configuredPlatforms = configured,
            )

            return@withLock if (errors.isEmpty()) {
                errorMessageFlow.value = null
                SyncResult.Success
            } else {
                val partialMessage = errors.joinToString(" | ")
                errorMessageFlow.value = partialMessage
                SyncResult.Partial(partialMessage)
            }
        } finally {
            isRefreshingFlow.value = false
        }
    }

    private suspend fun fetchConfiguredPlatforms(
        settings: AppSettings,
        configured: Set<PlatformType>,
    ): Map<PlatformType, RemoteFetchResult> = coroutineScope {
        val jobs = buildMap<PlatformType, Deferred<RemoteFetchResult>> {
            if (PlatformType.YOUTUBE in configured) {
                put(
                    PlatformType.YOUTUBE,
                    async {
                        youTubeDataSource.fetchChannel(
                            apiKey = settings.youtubeApiKey,
                            channelInput = settings.youtubeChannelInput,
                        )
                    },
                )
            }
            if (PlatformType.INSTAGRAM in configured) {
                put(
                    PlatformType.INSTAGRAM,
                    async { fetchInstagramWithPriority(settings) },
                )
            }
            if (PlatformType.TIKTOK in configured) {
                put(
                    PlatformType.TIKTOK,
                    async { fetchTikTokWithPriority(settings) },
                )
            }
        }
        jobs.mapValues { (_, deferred) -> deferred.await() }
    }

    private suspend fun persistSucceededPlatforms(
        succeeded: List<RemoteChannelData>,
        configuredPlatforms: Set<PlatformType>,
    ) {
        val existingChannels = channelStatsDao.getAll().associateBy { it.platform }
        val wasDemoOnly = existingChannels.isNotEmpty() && existingChannels.values.all { it.isDemo }

        val nowMs = clock.millis()
        val today = LocalDate.now(clock)
        val todayIso = today.toString()

        val newChannelEntities = mutableListOf<ChannelStatsEntity>()
        val newSnapshotEntities = mutableListOf<DailySnapshotEntity>()

        for (data in succeeded) {
            val platformKey = data.platform.name
            val previousChannel = existingChannels[platformKey]?.takeIf { !it.isDemo }
            val previousSnapshot = if (!wasDemoOnly) {
                dailySnapshotDao.getLatestBefore(platformKey, todayIso)
            } else {
                null
            }

            val (followerDelta, viewsDelta, likesDelta) = computeDeltas(
                current = data,
                previousChannel = previousChannel,
                previousSnapshot = previousSnapshot,
                today = today,
            )

            newChannelEntities += ChannelStatsEntity(
                platform = platformKey,
                handle = data.handle,
                displayName = data.displayName,
                followers = data.followers,
                totalViews = data.totalViews,
                totalLikes = data.totalLikes,
                followerDelta = followerDelta,
                viewsDelta = viewsDelta,
                likesDelta = likesDelta,
                updatedAtEpochMs = nowMs,
                isDemo = false,
            )

            newSnapshotEntities += DailySnapshotEntity(
                dateIso = todayIso,
                platform = platformKey,
                views = data.totalViews,
                followers = data.followers,
                likes = data.totalLikes,
            )
        }

        if (wasDemoOnly) {
            channelStatsDao.clearAll()
            dailySnapshotDao.clearAll()
            recentVideoDao.clearAll()
        } else {
            channelStatsDao.deleteDemo()
            PlatformType.entries
                .filter { it !in configuredPlatforms }
                .forEach { unconfigured ->
                    channelStatsDao.deleteByPlatform(unconfigured.name)
                    recentVideoDao.deleteByPlatform(unconfigured.name)
                }
        }

        channelStatsDao.upsertAll(newChannelEntities)
        dailySnapshotDao.upsertAll(newSnapshotEntities)

        for (data in succeeded) {
            recentVideoDao.deleteByPlatform(data.platform.name)
            if (data.recentVideos.isNotEmpty()) {
                recentVideoDao.upsertAll(data.recentVideos.map { it.toEntity() })
            }
        }
    }

    private fun computeDeltas(
        current: RemoteChannelData,
        previousChannel: ChannelStatsEntity?,
        previousSnapshot: DailySnapshotEntity?,
        today: LocalDate,
    ): Triple<Long, Long, Long> {
        if (previousChannel != null) {
            val prevDate = Instant.ofEpochMilli(previousChannel.updatedAtEpochMs)
                .atZone(clock.zone)
                .toLocalDate()
            val unchangedSameDay = prevDate == today &&
                current.followers == previousChannel.followers &&
                current.totalViews == previousChannel.totalViews &&
                current.totalLikes == previousChannel.totalLikes

            if (unchangedSameDay) {
                return if (previousSnapshot != null) {
                    Triple(
                        current.followers - previousSnapshot.followers,
                        current.totalViews - previousSnapshot.views,
                        current.totalLikes - previousSnapshot.likes,
                    )
                } else {
                    Triple(
                        previousChannel.followerDelta,
                        previousChannel.viewsDelta,
                        previousChannel.likesDelta,
                    )
                }
            }

            return Triple(
                current.followers - previousChannel.followers,
                current.totalViews - previousChannel.totalViews,
                current.totalLikes - previousChannel.totalLikes,
            )
        }

        if (previousSnapshot != null) {
            return Triple(
                current.followers - previousSnapshot.followers,
                current.totalViews - previousSnapshot.views,
                current.totalLikes - previousSnapshot.likes,
            )
        }

        return Triple(0L, 0L, 0L)
    }

    private suspend fun fetchInstagramWithPriority(settings: AppSettings): RemoteFetchResult {
        val official = officialInstagramClient
        if (official != null && settings.instagramAccessToken.isNotBlank()) {
            val result = official.fetchProfile(
                accessToken = settings.instagramAccessToken,
                accountId = settings.instagramAccountId,
                fallbackUsername = settings.instagramUsername,
            )
            if (result is RemoteFetchResult.Success || settings.instagramUsername.isBlank()) {
                return result
            }
        }
        return instagramDataSource.fetchProfile(
            token = settings.apifyToken,
            username = settings.instagramUsername,
        )
    }

    private suspend fun fetchTikTokWithPriority(settings: AppSettings): RemoteFetchResult {
        val official = officialTikTokClient
        val hasOfficialSession = settings.tiktokAccessToken.isNotBlank() ||
            settings.tiktokRefreshToken.isNotBlank()
        if (official != null && hasOfficialSession) {
            val result = official.fetchProfile(settings) { bundle ->
                persistRefreshedTikTokTokens(bundle)
            }
            if (result is RemoteFetchResult.Success || settings.tiktokUsername.isBlank()) {
                return result
            }
        }
        return tikTokDataSource.fetchProfile(
            token = settings.apifyToken,
            username = settings.tiktokUsername,
        )
    }

    private suspend fun persistRefreshedTikTokTokens(bundle: TikTokTokenBundle) {
        val current = settingsRepository.getSettings()
        settingsRepository.updateSettings(
            current.copy(
                tiktokAccessToken = bundle.accessToken,
                tiktokRefreshToken = bundle.refreshToken.ifBlank { current.tiktokRefreshToken },
                tiktokTokenExpiresAtEpochMs = bundle.expiresAtEpochMs,
            )
        )
    }

    private fun configuredPlatforms(settings: AppSettings): Set<PlatformType> = buildSet {
        if (settings.youtubeApiKey.isNotBlank() && settings.youtubeChannelInput.isNotBlank()) {
            add(PlatformType.YOUTUBE)
        }
        if (settings.instagramAccessToken.isNotBlank() || settings.instagramUsername.isNotBlank()) {
            add(PlatformType.INSTAGRAM)
        }
        if (
            settings.tiktokAccessToken.isNotBlank() ||
            settings.tiktokRefreshToken.isNotBlank() ||
            settings.tiktokUsername.isNotBlank()
        ) {
            add(PlatformType.TIKTOK)
        }
    }

    private suspend fun seedDemoIfEmptyAndUnconfigured() = seedMutex.withLock {
        if (channelStatsDao.getAll().isNotEmpty()) return@withLock
        val settings = settingsRepository.getSettings()
        if (configuredPlatforms(settings).isNotEmpty()) return@withLock
        writeDemoData()
    }

    private suspend fun seedOrRefreshDemoData() = seedMutex.withLock {
        writeDemoData()
    }

    private suspend fun writeDemoData() {
        val nowMs = clock.millis()
        val today = LocalDate.now(clock)

        val demoChannels = listOf(
            ChannelStats(
                platform = PlatformType.YOUTUBE,
                handle = "@makappstudio",
                displayName = "MakApp Stüdyo",
                followers = 148_400L,
                totalViews = 2_840_500L,
                totalLikes = 164_200L,
                followerDelta = 1_240L,
                viewsDelta = 38_400L,
                likesDelta = 2_180L,
                updatedAtEpochMs = nowMs,
                isDemo = true,
            ),
            ChannelStats(
                platform = PlatformType.INSTAGRAM,
                handle = "@makappstudio",
                displayName = "MakApp Stüdyo",
                followers = 92_600L,
                totalViews = 1_415_200L,
                totalLikes = 118_900L,
                followerDelta = 860L,
                viewsDelta = 24_150L,
                likesDelta = 1_740L,
                updatedAtEpochMs = nowMs,
                isDemo = true,
            ),
            ChannelStats(
                platform = PlatformType.TIKTOK,
                handle = "@makappstudio",
                displayName = "MakApp Stüdyo",
                followers = 214_800L,
                totalViews = 4_920_300L,
                totalLikes = 342_600L,
                followerDelta = 2_450L,
                viewsDelta = 62_800L,
                likesDelta = 4_920L,
                updatedAtEpochMs = nowMs,
                isDemo = true,
            ),
        )

        val ytViewsSeries = listOf(2_628_000L, 2_664_500L, 2_698_200L, 2_734_100L, 2_769_800L, 2_802_100L, 2_840_500L)
        val igViewsSeries = listOf(1_284_000L, 1_305_400L, 1_326_900L, 1_348_300L, 1_369_700L, 1_391_050L, 1_415_200L)
        val ttViewsSeries = listOf(4_562_000L, 4_621_500L, 4_680_400L, 4_741_200L, 4_798_900L, 4_857_500L, 4_920_300L)

        val snapshots = mutableListOf<DailySnapshotEntity>()
        for (dayOffset in 0..6) {
            val dateIso = today.minusDays((6 - dayOffset).toLong()).toString()
            val reverseStep = 6 - dayOffset
            snapshots += DailySnapshotEntity(
                dateIso = dateIso,
                platform = PlatformType.YOUTUBE.name,
                views = ytViewsSeries[dayOffset],
                followers = 148_400L - reverseStep * 1_120L,
                likes = 164_200L - reverseStep * 1_950L,
            )
            snapshots += DailySnapshotEntity(
                dateIso = dateIso,
                platform = PlatformType.INSTAGRAM.name,
                views = igViewsSeries[dayOffset],
                followers = 92_600L - reverseStep * 790L,
                likes = 118_900L - reverseStep * 1_620L,
            )
            snapshots += DailySnapshotEntity(
                dateIso = dateIso,
                platform = PlatformType.TIKTOK.name,
                views = ttViewsSeries[dayOffset],
                followers = 214_800L - reverseStep * 2_210L,
                likes = 342_600L - reverseStep * 4_540L,
            )
        }

        val hourMs = 3_600_000L
        val demoVideos = listOf(
            RecentVideo(
                id = "demo_yt_1",
                platform = PlatformType.YOUTUBE,
                title = "Kurgu Masasında Ses Tasarımı ve Renk Dengesi",
                views = 84_200L,
                likes = 5_140L,
                comments = 312L,
                publishedAtEpochMs = nowMs - 6 * hourMs,
                url = null,
            ),
            RecentVideo(
                id = "demo_ig_1",
                platform = PlatformType.INSTAGRAM,
                title = "Işık Kurulumu Tek Plan Kamera Arkası",
                views = 112_400L,
                likes = 8_420L,
                comments = 194L,
                publishedAtEpochMs = nowMs - 14 * hourMs,
                url = null,
            ),
            RecentVideo(
                id = "demo_tt_1",
                platform = PlatformType.TIKTOK,
                title = "Üç Dakikada Mikrofon Yerleşimi ve Akustik",
                views = 248_900L,
                likes = 19_400L,
                comments = 426L,
                publishedAtEpochMs = nowMs - 22 * hourMs,
                url = null,
            ),
            RecentVideo(
                id = "demo_yt_2",
                platform = PlatformType.YOUTUBE,
                title = "Haftalık Stüdyo Günlüğü ve Ekipman İncelemesi",
                views = 61_500L,
                likes = 3_890L,
                comments = 218L,
                publishedAtEpochMs = nowMs - 40 * hourMs,
                url = null,
            ),
            RecentVideo(
                id = "demo_ig_2",
                platform = PlatformType.INSTAGRAM,
                title = "Mobil Kurgu Akışı ve Renk Profili Notları",
                views = 79_800L,
                likes = 6_110L,
                comments = 142L,
                publishedAtEpochMs = nowMs - 64 * hourMs,
                url = null,
            ),
            RecentVideo(
                id = "demo_tt_2",
                platform = PlatformType.TIKTOK,
                title = "Stüdyo Masası Kablo Düzeni ve Zaman Kazancı",
                views = 194_300L,
                likes = 14_850L,
                comments = 285L,
                publishedAtEpochMs = nowMs - 88 * hourMs,
                url = null,
            ),
        )

        channelStatsDao.clearAll()
        dailySnapshotDao.clearAll()
        recentVideoDao.clearAll()

        channelStatsDao.upsertAll(demoChannels.map { it.toEntity() })
        dailySnapshotDao.upsertAll(snapshots)
        recentVideoDao.upsertAll(demoVideos.map { it.toEntity() })
    }

    private fun buildDashboardState(
        channelEntities: List<ChannelStatsEntity>,
        snapshotEntities: List<DailySnapshotEntity>,
        videoEntities: List<RecentVideoEntity>,
        isRefreshing: Boolean,
        errorMessage: String?,
    ): SocialDashboardState {
        val channels = channelEntities
            .mapNotNull { it.toDomain() }
            .sortedBy { it.platform.ordinal }

        val cutoffIso = LocalDate.now(clock).minusDays(13).toString()
        val snapshots = snapshotEntities
            .filter { it.dateIso >= cutoffIso }
            .mapNotNull { it.toDomain() }
            .sortedWith(compareBy({ it.dateIso }, { it.platform.ordinal }))

        val videos = videoEntities
            .mapNotNull { it.toDomain() }
            .sortedByDescending { it.publishedAtEpochMs }

        return SocialDashboardState(
            channels = channels,
            snapshots = snapshots,
            recentVideos = videos,
            totalViews = channels.sumOf { it.totalViews },
            totalViewsDelta = channels.sumOf { it.viewsDelta },
            totalFollowers = channels.sumOf { it.followers },
            totalFollowersDelta = channels.sumOf { it.followerDelta },
            totalLikes = channels.sumOf { it.totalLikes },
            totalLikesDelta = channels.sumOf { it.likesDelta },
            isDemoMode = channels.isNotEmpty() && channels.all { it.isDemo },
            isRefreshing = isRefreshing,
            lastSyncedAtEpochMs = channels.maxOfOrNull { it.updatedAtEpochMs },
            errorMessage = errorMessage,
        )
    }
}
