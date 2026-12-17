package com.makapp.android.ui.social

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.makapp.android.core.model.DailySnapshot
import com.makapp.android.core.model.PlatformType
import com.makapp.android.ui.common.formatAxisDate
import com.makapp.android.ui.common.formatCompactCount
import com.makapp.android.ui.common.formatFullDate
import com.makapp.android.ui.theme.HairlineBorder
import com.makapp.android.ui.theme.MakAppTextStyles
import com.makapp.android.ui.theme.SurfaceCard
import com.makapp.android.ui.theme.SurfaceRaised
import com.makapp.android.ui.theme.TextMuted
import com.makapp.android.ui.theme.TextPrimary
import com.makapp.android.ui.theme.TextSecondary
import com.makapp.android.ui.theme.accentColor
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SocialTrendChart(
    snapshots: List<DailySnapshot>,
    modifier: Modifier = Modifier,
) {
    val dates = remember(snapshots) {
        snapshots.map { it.dateIso }.distinct().sorted()
    }
    val valueByDateAndPlatform = remember(snapshots) {
        snapshots.associate { (it.dateIso to it.platform) to it.views }
    }

    var selectedIndex by remember(dates) {
        mutableIntStateOf((dates.size - 1).coerceAtLeast(0))
    }
    LaunchedEffect(dates.size) {
        if (dates.isNotEmpty() && selectedIndex !in dates.indices) {
            selectedIndex = dates.lastIndex
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Günlük izlenme",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            if (dates.isNotEmpty()) {
                Text(
                    text = "Son ${dates.size} gün",
                    style = MakAppTextStyles.tabularMuted,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PlatformType.entries.forEach { platform ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(platform.accentColor()),
                    )
                    Text(
                        text = platform.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (dates.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SurfaceRaised)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Henüz günlük trend verisi yok",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
            return@Column
        }

        val activeIndex = selectedIndex.coerceIn(0, dates.lastIndex)
        val activeDate = dates[activeIndex]

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceRaised)
                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatFullDate(activeDate),
                style = MakAppTextStyles.tabularMuted.copy(color = TextSecondary),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlatformType.entries.forEach { platform ->
                    val views = valueByDateAndPlatform[activeDate to platform]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(platform.accentColor()),
                        )
                        Text(
                            text = views?.let { formatCompactCount(it) } ?: "—",
                            style = MakAppTextStyles.tabularCell.copy(
                                fontSize = MaterialTheme.typography.bodySmall.fontSize,
                            ),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        val maxViews = remember(snapshots) {
            niceAxisMax(snapshots.maxOfOrNull { it.views } ?: 0L)
        }
        val textMeasurer = rememberTextMeasurer()
        val density = LocalDensity.current

        val yTicks = remember(maxViews) {
            listOf(maxViews, (maxViews * 2L) / 3L, maxViews / 3L, 0L)
        }
        val yLabelMaxWidthPx = remember(yTicks, density) {
            yTicks.maxOf { tick ->
                textMeasurer.measure(
                    text = formatCompactCount(tick),
                    style = MakAppTextStyles.monoAxis,
                ).size.width
            }
        }

        val leftPaddingPx = with(density) { yLabelMaxWidthPx.toFloat() + 12.dp.toPx() }
        val rightPaddingPx = with(density) { 8.dp.toPx() }
        val topPaddingPx = with(density) { 8.dp.toPx() }
        val bottomAxisHeightPx = with(density) { 24.dp.toPx() }

        val labelIndices = remember(dates.size) {
            computeAxisLabelIndices(dates.size)
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .pointerInput(dates, leftPaddingPx, rightPaddingPx) {
                    fun selectForX(touchX: Float) {
                        val plotWidth = (size.width - leftPaddingPx - rightPaddingPx).coerceAtLeast(1f)
                        if (dates.size <= 1) {
                            selectedIndex = 0
                            return
                        }
                        val fraction = ((touchX - leftPaddingPx) / plotWidth).coerceIn(0f, 1f)
                        selectedIndex = (fraction * (dates.size - 1)).roundToInt().coerceIn(0, dates.lastIndex)
                    }

                    detectTapGestures { offset ->
                        selectForX(offset.x)
                    }
                }
                .pointerInput(dates, leftPaddingPx, rightPaddingPx) {
                    fun selectForX(touchX: Float) {
                        val plotWidth = (size.width - leftPaddingPx - rightPaddingPx).coerceAtLeast(1f)
                        if (dates.size <= 1) {
                            selectedIndex = 0
                            return
                        }
                        val fraction = ((touchX - leftPaddingPx) / plotWidth).coerceIn(0f, 1f)
                        selectedIndex = (fraction * (dates.size - 1)).roundToInt().coerceIn(0, dates.lastIndex)
                    }

                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        selectForX(change.position.x)
                    }
                },
        ) {
            val plotLeft = leftPaddingPx
            val plotRight = (size.width - rightPaddingPx).coerceAtLeast(plotLeft + 1f)
            val plotTop = topPaddingPx
            val plotBottom = (size.height - bottomAxisHeightPx).coerceAtLeast(plotTop + 1f)
            val plotWidth = plotRight - plotLeft
            val plotHeight = plotBottom - plotTop

            // Horizontal hairline grid & Y-axis labels
            yTicks.forEach { tick ->
                val ratio = 1f - (tick.toFloat() / maxViews.toFloat())
                val y = plotTop + ratio * plotHeight
                drawLine(
                    color = HairlineBorder,
                    start = Offset(plotLeft, y),
                    end = Offset(plotRight, y),
                    strokeWidth = 1.dp.toPx(),
                )
                val label = formatCompactCount(tick)
                val measured = textMeasurer.measure(label, style = MakAppTextStyles.monoAxis)
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(
                        x = (plotLeft - measured.size.width - 8.dp.toPx()).coerceAtLeast(0f),
                        y = (y - measured.size.height / 2f).coerceIn(0f, plotBottom - measured.size.height),
                    ),
                )
            }

            fun xForIndex(index: Int): Float = if (dates.size <= 1) {
                plotLeft + plotWidth / 2f
            } else {
                plotLeft + (index.toFloat() / (dates.size - 1).toFloat()) * plotWidth
            }

            fun yForViews(views: Long): Float {
                val normalized = (views.toFloat() / maxViews.toFloat()).coerceIn(0f, 1f)
                return plotBottom - normalized * plotHeight
            }

            // Vertical crosshair at selected day
            val selectedX = xForIndex(activeIndex)
            drawLine(
                color = Color(0x33EDEDED),
                start = Offset(selectedX, plotTop),
                end = Offset(selectedX, plotBottom),
                strokeWidth = 1.dp.toPx(),
            )

            // Multi-series lines (crisp flat strokes, no gradient fills)
            PlatformType.entries.forEach { platform ->
                val path = Path()
                var hasStarted = false
                var singlePoint: Offset? = null
                dates.forEachIndexed { index, dateIso ->
                    val views = valueByDateAndPlatform[dateIso to platform]
                    if (views != null) {
                        val point = Offset(xForIndex(index), yForViews(views))
                        if (!hasStarted) {
                            path.moveTo(point.x, point.y)
                            hasStarted = true
                            singlePoint = point
                        } else {
                            path.lineTo(point.x, point.y)
                            singlePoint = null
                        }
                    }
                }
                if (hasStarted) {
                    if (singlePoint != null) {
                        drawCircle(
                            color = platform.accentColor(),
                            radius = 3.dp.toPx(),
                            center = singlePoint!!,
                        )
                    } else {
                        drawPath(
                            path = path,
                            color = platform.accentColor(),
                            style = Stroke(
                                width = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }
                }
            }

            // Selected day markers
            PlatformType.entries.forEach { platform ->
                val views = valueByDateAndPlatform[activeDate to platform]
                if (views != null) {
                    val center = Offset(selectedX, yForViews(views))
                    drawCircle(
                        color = SurfaceCard,
                        radius = 4.5.dp.toPx(),
                        center = center,
                    )
                    drawCircle(
                        color = platform.accentColor(),
                        radius = 3.dp.toPx(),
                        center = center,
                    )
                }
            }

            // X-axis mono day labels
            labelIndices.forEach { index ->
                val labelText = formatAxisDate(dates[index])
                val isSelectedTick = index == activeIndex
                val style = MakAppTextStyles.monoAxis.copy(
                    color = if (isSelectedTick) TextPrimary else TextMuted,
                )
                val measured = textMeasurer.measure(labelText, style = style)
                val rawX = xForIndex(index) - measured.size.width / 2f
                val clampedX = rawX.coerceIn(plotLeft, (plotRight - measured.size.width).coerceAtLeast(plotLeft))
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(
                        x = clampedX,
                        y = plotBottom + 8.dp.toPx(),
                    ),
                )
            }
        }
    }
}

private fun computeAxisLabelIndices(count: Int): List<Int> {
    if (count <= 0) return emptyList()
    if (count <= 5) return (0 until count).toList()
    val maxLabels = 5
    return (0 until maxLabels).map { step ->
        ((step.toFloat() / (maxLabels - 1).toFloat()) * (count - 1)).roundToInt()
    }.distinct()
}

private fun niceAxisMax(rawMax: Long): Long {
    if (rawMax <= 0L) return 100L
    val exponent = log10(rawMax.toDouble()).toInt()
    val magnitude = 10.0.pow(exponent.toDouble())
    val fraction = rawMax / magnitude
    val niceFraction = when {
        fraction <= 1.0 -> 1.0
        fraction <= 2.0 -> 2.0
        fraction <= 3.0 -> 3.0
        fraction <= 5.0 -> 5.0
        else -> 10.0
    }
    return ceil(niceFraction * magnitude).toLong().coerceAtLeast(1L)
}
