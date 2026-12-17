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

        private val BgPage = Color(0xFF141415)
        private val SurfaceCard = Color(0xFF19191B)
        private val SurfaceRaised = Color(0xFF232325)
        private val TextPrimary = Color(0xFFEDEDED)
        private val TextSecondary = Color(0xFFA1A1A6)
        private val TextMuted = Color(0xFF85858B)
        private val SemanticPositive = Color(0xFF4CC38A)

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
        val isTall = size.height >= 155.dp
        val showViews = size.width >= 235.dp
        val outerHorizontalPadding = if (isTall) 12.dp else 10.dp
        val outerVerticalPadding = if (isTall) 12.dp else 8.dp
        val rowVerticalPadding = if (isTall) 7.dp else 4.dp
        val rowSpacing = if (isTall) 6.dp else 3.dp

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(BgPage)
                .cornerRadius(16.dp)
                .clickable(openAppAction)
                .padding(horizontal = outerHorizontalPadding, vertical = outerVerticalPadding),
        ) {
            WidgetHeader(
                state = state,
                isProviderAvailable = isProviderAvailable,
                isTall = isTall,
            )

            Spacer(modifier = GlanceModifier.height(if (isTall) 8.dp else 6.dp))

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
                PlatformType.entries.forEachIndexed { index, platform ->
                    PlatformStatsRow(
                        platform = platform,
                        stats = channelsByPlatform[platform],
                        showViews = showViews,
                        verticalPadding = rowVerticalPadding,
                    )
                    if (index < PlatformType.entries.lastIndex) {
                        Spacer(modifier = GlanceModifier.height(rowSpacing))
                    }
                }

                if (isTall && state.channels.isNotEmpty()) {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Text(
                        text = "Toplam ${formatCompactCount(state.totalFollowers)} takipçi · ${formatCompactCount(state.totalViews)} izlenme",
                        style = TextStyle(
                            color = ColorProvider(TextMuted),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        maxLines = 1,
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

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "MakApp",
                style = TextStyle(
                    color = ColorProvider(TextPrimary),
                    fontSize = if (isTall) 14.sp else 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            if (statusLabel.isNotEmpty()) {
                Text(
                    text = statusLabel,
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
            }

            Box(
                modifier = GlanceModifier
                    .size(if (isTall) 26.dp else 22.dp)
                    .background(SurfaceRaised)
                    .cornerRadius(6.dp)
                    .clickable(actionRunCallback<RefreshWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Yenile",
                    colorFilter = ColorFilter.tint(ColorProvider(TextSecondary)),
                    modifier = GlanceModifier.size(if (isTall) 14.dp else 13.dp),
                )
            }
        }
    }

    @Composable
    private fun PlatformStatsRow(
        platform: PlatformType,
        stats: ChannelStats?,
        showViews: Boolean,
        verticalPadding: androidx.compose.ui.unit.Dp,
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(SurfaceCard)
                .cornerRadius(8.dp)
                .padding(horizontal = 10.dp, vertical = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(6.dp)
                    .cornerRadius(3.dp)
                    .background(platformDotColor(platform)),
            ) {}

            Spacer(modifier = GlanceModifier.width(8.dp))

            Text(
                text = platform.displayName,
                style = TextStyle(
                    color = ColorProvider(TextPrimary),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            if (stats == null) {
                Text(
                    text = "—",
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
            } else {
                Text(
                    text = formatCompactCount(stats.followers),
                    style = TextStyle(
                        color = ColorProvider(TextPrimary),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )

                if (showViews) {
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = "${formatCompactCount(stats.totalViews)} izl.",
                        style = TextStyle(
                            color = ColorProvider(TextSecondary),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        maxLines = 1,
                    )
                }

                val delta = if (stats.followerDelta > 0L) stats.followerDelta else stats.viewsDelta
                if (delta > 0L) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = "+${formatCompactCount(delta)}",
                        style = TextStyle(
                            color = ColorProvider(SemanticPositive),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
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
