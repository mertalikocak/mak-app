package com.makapp.android.widget

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.makapp.android.R
import com.makapp.android.core.model.ChannelStats
import com.makapp.android.core.model.PlatformType
import com.makapp.android.core.model.SocialDashboardState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

class SocialStatsWidget : GlanceAppWidget() {

    companion object {
        private val COMPACT_SIZE = DpSize(180.dp, 110.dp)
        private val MEDIUM_SIZE = DpSize(250.dp, 110.dp)
        private val EXPANDED_SIZE = DpSize(310.dp, 165.dp)

        private val BgPage = Color(0xFF121214)
        private val SurfaceCard = Color(0xFF1A1A1D)
        private val SurfaceRaised = Color(0xFF252529)
        private val Hairline = Color(0xFF2B2B30)
        private val TextPrimary = Color(0xFFF2F2F4)
        private val TextSecondary = Color(0xFFA1A1AA)
        private val TextMuted = Color(0xFF7E7E86)
        private val SemanticPositive = Color(0xFF4CC38A)
        private val SemanticNegative = Color(0xFFE5484D)
        private val AccentAmber = Color(0xFFD97757)

        private val YouTubeDot = Color(0xFFE5484D)
        private val InstagramDot = Color(0xFFD97757)
        private val TikTokDot = Color(0xFF4CC38A)

        private val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, MEDIUM_SIZE, EXPANDED_SIZE),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = (context.applicationContext as? WidgetRepositoryProvider)?.socialRepository
        val snapshot = if (repository != null) {
            runCatching { repository.getWidgetSnapshot() }.getOrNull()
        } else {
            null
        }

        val openAppAction = actionStartActivity(
            ComponentName(context.packageName, "com.makapp.android.MainActivity"),
        )

        provideContent {
            SocialStatsWidgetContent(
                state = snapshot,
                isProviderAvailable = repository != null,
                openAppAction = openAppAction,
            )
        }
    }

    @Composable
    private fun SocialStatsWidgetContent(
        state: SocialDashboardState?,
        isProviderAvailable: Boolean,
        openAppAction: Action,
    ) {
        val size = LocalSize.current
        val isTall = size.height >= 150.dp
        val isWide = size.width >= 235.dp

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(BgPage)
                .cornerRadius(20.dp)
                .clickable(openAppAction)
                .padding(horizontal = 12.dp, vertical = if (isTall) 11.dp else 9.dp),
        ) {
            WidgetHeader(
                state = state,
                isProviderAvailable = isProviderAvailable,
                isTall = isTall,
            )

            Spacer(modifier = GlanceModifier.height(if (isTall) 7.dp else 6.dp))

            if (state == null) {
                EmptyFallbackRow(
                    message = if (isProviderAvailable) {
                        "Veriler henüz yüklenmedi"
                    } else {
                        "Uygulama bağlantısı bekleniyor"
                    },
                )
            } else {
                val channelsByPlatform = state.channels.associateBy { it.platform }

                if (isTall && state.channels.isNotEmpty()) {
                    SummaryStrip(state = state)
                    Spacer(modifier = GlanceModifier.height(7.dp))
                }

                if (isWide) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlatformType.entries.forEachIndexed { index, platform ->
                            PlatformTile(
                                platform = platform,
                                stats = channelsByPlatform[platform],
                                isTall = isTall,
                                modifier = GlanceModifier.defaultWeight(),
                            )
                            if (index < PlatformType.entries.lastIndex) {
                                Spacer(modifier = GlanceModifier.width(6.dp))
                            }
                        }
                    }
                } else {
                    CompactPlatformList(
                        channelsByPlatform = channelsByPlatform,
                    )
                }
            }
        }
    }

    @Composable
    private fun WidgetHeader(
        state: SocialDashboardState?,
        isProviderAvailable: Boolean,
        isTall: Boolean,
    ) {
        val statusLabel = buildStatusLabel(state, isProviderAvailable)
        val isDemo = state?.isDemoMode == true

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(6.dp)
                    .cornerRadius(3.dp)
                    .background(if (isDemo) AccentAmber else SemanticPositive),
            ) {}

            Spacer(modifier = GlanceModifier.width(6.dp))

            Text(
                text = "Sosyal Medya",
                style = TextStyle(
                    color = ColorProvider(TextPrimary),
                    fontSize = if (isTall) 13.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            if (statusLabel.isNotEmpty()) {
                Text(
                    text = statusLabel,
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.width(7.dp))
            }

            Box(
                modifier = GlanceModifier
                    .size(if (isTall) 24.dp else 22.dp)
                    .background(SurfaceRaised)
                    .cornerRadius(7.dp)
                    .clickable(actionRunCallback<RefreshWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Yenile",
                    colorFilter = ColorFilter.tint(ColorProvider(TextSecondary)),
                    modifier = GlanceModifier.size(13.dp),
                )
            }
        }
    }

    @Composable
    private fun SummaryStrip(state: SocialDashboardState) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(SurfaceCard)
                .cornerRadius(12.dp)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SummaryMetric(
                label = "TOPLAM TAKİPÇİ",
                value = formatCompactCount(state.totalFollowers),
                delta = state.totalFollowersDelta,
                modifier = GlanceModifier.defaultWeight(),
            )
            Box(
                modifier = GlanceModifier
                    .width(1.dp)
                    .height(26.dp)
                    .background(Hairline),
            ) {}
            Spacer(modifier = GlanceModifier.width(10.dp))
            SummaryMetric(
                label = "TOPLAM İZLENME",
                value = formatCompactCount(state.totalViews),
                delta = state.totalViewsDelta,
                modifier = GlanceModifier.defaultWeight(),
            )
        }
    }

    @Composable
    private fun SummaryMetric(
        label: String,
        value: String,
        delta: Long,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Column(modifier = modifier) {
            Text(
                text = label,
                style = TextStyle(
                    color = ColorProvider(TextMuted),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(1.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    style = TextStyle(
                        color = ColorProvider(TextPrimary),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                if (delta != 0L) {
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    val isPos = delta > 0L
                    Text(
                        text = "${if (isPos) "+" else ""}${formatCompactCount(delta)}",
                        style = TextStyle(
                            color = ColorProvider(if (isPos) SemanticPositive else SemanticNegative),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    @Composable
    private fun PlatformTile(
        platform: PlatformType,
        stats: ChannelStats?,
        isTall: Boolean,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        val accent = platformDotColor(platform)

        Column(
            modifier = modifier
                .background(SurfaceCard)
                .cornerRadius(12.dp)
                .padding(horizontal = 9.dp, vertical = if (isTall) 8.dp else 7.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .cornerRadius(1.dp)
                    .background(accent),
            ) {}

            Spacer(modifier = GlanceModifier.height(5.dp))

            Text(
                text = platform.displayName,
                style = TextStyle(
                    color = ColorProvider(TextSecondary),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )

            Spacer(modifier = GlanceModifier.height(3.dp))

            if (stats == null) {
                Text(
                    text = "—",
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = "Bağlı değil",
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 9.sp,
                    ),
                    maxLines = 1,
                )
            } else {
                Text(
                    text = formatCompactCount(stats.followers),
                    style = TextStyle(
                        color = ColorProvider(TextPrimary),
                        fontSize = if (isTall) 15.sp else 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = "Takipçi",
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 9.sp,
                    ),
                    maxLines = 1,
                )

                Spacer(modifier = GlanceModifier.height(5.dp))
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Hairline),
                ) {}
                Spacer(modifier = GlanceModifier.height(4.dp))

                Text(
                    text = "${formatCompactCount(stats.totalViews)} izl.",
                    style = TextStyle(
                        color = ColorProvider(TextSecondary),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )

                val delta = if (stats.followerDelta != 0L) stats.followerDelta else stats.viewsDelta
                if (delta != 0L) {
                    val isPos = delta > 0L
                    val deltaUnit = if (stats.followerDelta != 0L) "tak." else "izl."
                    Text(
                        text = "${if (isPos) "+" else ""}${formatCompactCount(delta)} $deltaUnit",
                        style = TextStyle(
                            color = ColorProvider(if (isPos) SemanticPositive else SemanticNegative),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    @Composable
    private fun CompactPlatformList(
        channelsByPlatform: Map<PlatformType, ChannelStats>,
    ) {
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "Platform",
                    style = TextStyle(color = ColorProvider(TextMuted), fontSize = 9.sp),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.defaultWeight())
                Text(
                    text = "Takipçi",
                    style = TextStyle(color = ColorProvider(TextMuted), fontSize = 9.sp),
                    maxLines = 1,
                )
            }
            Spacer(modifier = GlanceModifier.height(2.dp))
            PlatformType.entries.forEachIndexed { index, platform ->
                val stats = channelsByPlatform[platform]
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(SurfaceCard)
                        .cornerRadius(8.dp)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(6.dp)
                            .cornerRadius(3.dp)
                            .background(platformDotColor(platform)),
                    ) {}
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = platform.displayName,
                        style = TextStyle(
                            color = ColorProvider(TextPrimary),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Text(
                        text = stats?.let { formatCompactCount(it.followers) } ?: "—",
                        style = TextStyle(
                            color = ColorProvider(TextPrimary),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
                if (index < PlatformType.entries.lastIndex) {
                    Spacer(modifier = GlanceModifier.height(3.dp))
                }
            }
        }
    }

    @Composable
    private fun EmptyFallbackRow(message: String) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(SurfaceCard)
                .cornerRadius(8.dp)
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = TextStyle(
                    color = ColorProvider(TextSecondary),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                ),
                maxLines = 2,
            )
        }
    }

    private fun buildStatusLabel(
        state: SocialDashboardState?,
        isProviderAvailable: Boolean,
    ): String {
        if (!isProviderAvailable) return "Bağlı değil"
        if (state == null) return "Bekleniyor"

        val timeText = state.lastSyncedAtEpochMs?.let { epochMs ->
            runCatching {
                Instant.ofEpochMilli(epochMs)
                    .atZone(ZoneId.systemDefault())
                    .format(TimeFormatter)
            }.getOrNull()
        }

        return when {
            state.isDemoMode && timeText != null -> "Demo · $timeText"
            state.isDemoMode -> "Demo"
            timeText != null -> timeText
            else -> "Hazır"
        }
    }

    private fun platformDotColor(platform: PlatformType): Color = when (platform) {
        PlatformType.YOUTUBE -> YouTubeDot
        PlatformType.INSTAGRAM -> InstagramDot
        PlatformType.TIKTOK -> TikTokDot
    }
}

internal fun formatCompactCount(value: Long): String {
    val absValue = abs(value)
    val sign = if (value < 0L) "-" else ""
    val formatted = when {
        absValue >= 1_000_000_000L -> formatDecimal(absValue / 1_000_000_000.0, "Mr")
        absValue >= 1_000_000L -> formatDecimal(absValue / 1_000_000.0, "M")
        absValue >= 1_000L -> formatDecimal(absValue / 1_000.0, "B")
        else -> absValue.toString()
    }
    return "$sign$formatted"
}

private fun formatDecimal(number: Double, suffix: String): String {
    val rounded = round(number * 10.0) / 10.0
    return if (rounded % 1.0 == 0.0) {
        "${rounded.toLong()}$suffix"
    } else {
        String.format(Locale.US, "%.1f%s", rounded, suffix)
    }
}
