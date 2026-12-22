package com.makapp.android.ui.social

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.makapp.android.core.model.ChannelStats
import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.RecentVideo
import com.makapp.android.ui.common.formatCompactCount
import com.makapp.android.ui.common.formatDayMonth
import com.makapp.android.ui.common.formatDeltaCompact
import com.makapp.android.ui.common.formatGroupedInteger
import com.makapp.android.ui.common.formatHourMinute
import com.makapp.android.ui.theme.BgPage
import com.makapp.android.ui.theme.HairlineBorder
import com.makapp.android.ui.theme.MakAppTextStyles
import com.makapp.android.ui.theme.SemanticNegative
import com.makapp.android.ui.theme.SemanticPositive
import com.makapp.android.ui.theme.SurfaceCard
import com.makapp.android.ui.theme.SurfaceRaised
import com.makapp.android.ui.theme.TextMuted
import com.makapp.android.ui.theme.TextPrimary
import com.makapp.android.ui.theme.TextSecondary
import com.makapp.android.ui.theme.accentColor

@Composable
fun SocialDashboardScreen(
    viewModel: SocialViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dashboard = uiState.dashboard

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(BgPage),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            DashboardHeader(
                isDemoMode = dashboard.isDemoMode,
                lastSyncedAtEpochMs = dashboard.lastSyncedAtEpochMs,
                isRefreshing = uiState.isRefreshing,
                onRefresh = viewModel::refresh,
            )
        }

        if (!uiState.inlineMessage.isNullOrBlank()) {
            item(key = "inline_message") {
                InlineStatusBanner(message = uiState.inlineMessage.orEmpty())
            }
        }

        item(key = "platform_breakdown") {
            PlatformBreakdownCard(channels = dashboard.channels)
        }

        item(key = "latest_videos_by_platform") {
            LatestVideosByPlatformSection(videos = dashboard.recentVideos)
        }

        item(key = "stat_summary") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryStatCard(
                    label = "Toplam izlenme",
                    formattedValue = formatGroupedInteger(dashboard.totalViews),
                    delta = dashboard.totalViewsDelta,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SecondaryStatCard(
                        label = "Abone ve takipçi",
                        formattedValue = formatCompactCount(dashboard.totalFollowers),
                        delta = dashboard.totalFollowersDelta,
                        modifier = Modifier.weight(1f),
                    )
                    SecondaryStatCard(
                        label = "Toplam beğeni",
                        formattedValue = formatCompactCount(dashboard.totalLikes),
                        delta = dashboard.totalLikesDelta,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "trend_chart") {
            SocialTrendChart(snapshots = dashboard.snapshots)
        }

        item(key = "recent_videos") {
            RecentVideosCard(videos = dashboard.recentVideos)
        }
    }
}

@Composable
private fun DashboardHeader(
    isDemoMode: Boolean,
    lastSyncedAtEpochMs: Long?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Sosyal Medya",
                style = MaterialTheme.typography.headlineLarge,
                color = TextPrimary,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isDemoMode) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceRaised)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Demo verisi",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceCard)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable(
                            enabled = !isRefreshing,
                            role = Role.Button,
                            onClick = onRefresh,
                        )
                        .alpha(if (isRefreshing) 0.45f else 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Yenile",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        val syncText = if (lastSyncedAtEpochMs != null) {
            "Son güncelleme: ${formatHourMinute(lastSyncedAtEpochMs)}"
        } else {
            "Son güncelleme: Bekleniyor"
        }
        val statusLine = if (isRefreshing) "$syncText · Yenileniyor" else syncText
        Text(
            text = statusLine,
            style = MakAppTextStyles.tabularMuted,
        )
    }
}

internal fun latestVideoPerPlatform(videos: List<RecentVideo>): Map<PlatformType, RecentVideo> =
    PlatformType.entries.mapNotNull { platform ->
        videos
            .asSequence()
            .filter { it.platform == platform }
            .maxByOrNull { it.publishedAtEpochMs }
            ?.let { platform to it }
    }.toMap()

@Composable
private fun LatestVideosByPlatformSection(videos: List<RecentVideo>) {
    val latestByPlatform = latestVideoPerPlatform(videos)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Son Video İstatistikleri",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
        )
        PlatformType.entries.forEach { platform ->
            LatestPlatformVideoCard(
                platform = platform,
                video = latestByPlatform[platform],
            )
        }
    }
}

@Composable
private fun LatestPlatformVideoCard(
    platform: PlatformType,
    video: RecentVideo?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(platform.accentColor()),
                )
                Text(
                    text = platform.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
            }
            if (video != null) {
                Text(
                    text = formatDayMonth(video.publishedAtEpochMs),
                    style = MakAppTextStyles.tabularMuted,
                )
            }
        }

        if (video != null) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatCompactCount(video.views),
                        style = MakAppTextStyles.tabularCell,
                        maxLines = 1,
                    )
                    Text(
                        text = "izlenme",
                        style = MakAppTextStyles.tabularMuted,
                        maxLines = 1,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatCompactCount(video.likes),
                        style = MakAppTextStyles.tabularCell,
                        maxLines = 1,
                    )
                    Text(
                        text = "beğeni",
                        style = MakAppTextStyles.tabularMuted,
                        maxLines = 1,
                    )
                }
            }
        } else {
            Text(
                text = "Henüz video verisi yok",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun InlineStatusBanner(message: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(SemanticNegative),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
    }
}

@Composable
private fun PrimaryStatCard(
    label: String,
    formattedValue: String,
    delta: Long,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Text(
            text = formattedValue,
            style = MakAppTextStyles.primaryMetric,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        DeltaComparisonText(delta = delta)
    }
}

@Composable
private fun SecondaryStatCard(
    label: String,
    formattedValue: String,
    delta: Long,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = formattedValue,
            style = MakAppTextStyles.secondaryMetric,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        DeltaComparisonText(delta = delta)
    }
}

@Composable
private fun DeltaComparisonText(delta: Long) {
    val deltaColor = when {
        delta > 0L -> SemanticPositive
        delta < 0L -> SemanticNegative
        else -> TextMuted
    }
    val deltaLabel = when {
        delta == 0L -> "Önceki ölçüme göre değişim yok"
        else -> "${formatDeltaCompact(delta)} önceki ölçüme göre"
    }
    Text(
        text = deltaLabel,
        style = MakAppTextStyles.tabularMuted.copy(color = deltaColor),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PlatformBreakdownCard(channels: List<ChannelStats>) {
    val channelMap = channels.associateBy { it.platform }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Platformlar",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                modifier = Modifier.weight(1.3f),
            )
            Text(
                text = "Takipçi",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.75f),
            )
            Text(
                text = "İzlenme",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.75f),
            )
            Text(
                text = "Beğeni",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.75f),
            )
        }

        PlatformType.entries.forEach { platform ->
            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
            val channel = channelMap[platform]
            PlatformBreakdownRow(
                platform = platform,
                channel = channel,
            )
        }
    }
}

@Composable
private fun PlatformBreakdownRow(
    platform: PlatformType,
    channel: ChannelStats?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1.3f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(platform.accentColor()),
            )
            Column {
                Text(
                    text = platform.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = channel?.handle?.takeIf { it.isNotBlank() } ?: "Bağlı değil"
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = channel?.let { formatCompactCount(it.followers) } ?: "—",
            style = MakAppTextStyles.tabularCell,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.weight(0.75f),
        )
        Text(
            text = channel?.let { formatCompactCount(it.totalViews) } ?: "—",
            style = MakAppTextStyles.tabularCell,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.weight(0.75f),
        )
        Text(
            text = channel?.let { formatCompactCount(it.totalLikes) } ?: "—",
            style = MakAppTextStyles.tabularCell,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.weight(0.75f),
        )
    }
}

@Composable
private fun RecentVideosCard(videos: List<RecentVideo>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Son videolar",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            if (videos.isNotEmpty()) {
                Text(
                    text = "${videos.size} içerik",
                    style = MakAppTextStyles.tabularMuted,
                )
            }
        }

        if (videos.isEmpty()) {
            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Text(
                    text = "Henüz video veya reel kaydı bulunmuyor.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
        } else {
            videos.forEachIndexed { index, video ->
                HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                RecentVideoRow(
                    rank = index + 1,
                    video = video,
                )
            }
        }
    }
}

@Composable
private fun RecentVideoRow(
    rank: Int,
    video: RecentVideo,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "$rank.",
            style = MakAppTextStyles.monoAxis,
            modifier = Modifier.width(20.dp),
        )
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(video.platform.accentColor()),
        )
        Text(
            text = video.title,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Column(
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = formatCompactCount(video.views),
                style = MakAppTextStyles.tabularCell,
                maxLines = 1,
            )
            Text(
                text = "${formatCompactCount(video.likes)} beğeni",
                style = MakAppTextStyles.tabularMuted,
                maxLines = 1,
            )
        }
    }
}
