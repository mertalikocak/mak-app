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
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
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
import com.makapp.android.core.model.PersonalBudgetState
import com.makapp.android.core.model.WalletDashboardState
import com.makapp.android.core.model.WalletSyncStatus
import com.makapp.android.ui.common.formatTry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

class WalletWidget : GlanceAppWidget() {

    companion object {
        const val EXTRA_START_TAB = "start_tab"
        const val START_TAB_WALLET = "wallet"

        private val COMPACT_SIZE = DpSize(180.dp, 110.dp)
        private val MEDIUM_SIZE = DpSize(250.dp, 110.dp)
        private val EXPANDED_SIZE = DpSize(310.dp, 175.dp)

        private val BgPage = Color(0xFF141415)
        private val SurfaceCard = Color(0xFF19191B)
        private val SurfaceRaised = Color(0xFF232325)
        private val TextPrimary = Color(0xFFEDEDED)
        private val TextSecondary = Color(0xFFA1A1A6)
        private val TextMuted = Color(0xFF85858B)
        private val AccentAmber = Color(0xFFE5A93B)
        private val SemanticPositive = Color(0xFF4CC38A)
        private val SemanticNegative = Color(0xFFE5484D)

        private val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, MEDIUM_SIZE, EXPANDED_SIZE),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val provider = context.applicationContext as? WidgetRepositoryProvider
        val walletSnapshot = provider?.walletRepository?.let { repo ->
            runCatching { repo.getWidgetSnapshot() }.getOrNull()
        }
        val budgetSnapshot = provider?.personalBudgetRepository?.let { repo ->
            runCatching { repo.getBudgetSnapshot() }.getOrNull()
        } ?: PersonalBudgetState()

        val openWalletAction = actionStartActivity(
            ComponentName(context.packageName, "com.makapp.android.MainActivity"),
            actionParametersOf(ActionParameters.Key<String>(EXTRA_START_TAB) to START_TAB_WALLET),
        )

        provideContent {
            WalletWidgetContent(
                state = walletSnapshot,
                budget = budgetSnapshot,
                isProviderAvailable = provider != null,
                openWalletAction = openWalletAction,
            )
        }
    }

    @Composable
    private fun WalletWidgetContent(
        state: WalletDashboardState?,
        budget: PersonalBudgetState,
        isProviderAvailable: Boolean,
        openWalletAction: Action,
    ) {
        val size = LocalSize.current
        val isExpanded = size.height >= 155.dp
        val isCompact = size.width < 230.dp

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(ColorProvider(BgPage))
                .cornerRadius(16.dp)
                .clickable(openWalletAction)
                .padding(12.dp),
        ) {
            if (!isProviderAvailable || (state == null && !budget.isConfigured)) {
                Column(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = "Cüzdan",
                        style = TextStyle(
                            color = ColorProvider(TextPrimary),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        text = "Henüz veri yok",
                        style = TextStyle(
                            color = ColorProvider(TextMuted),
                            fontSize = 12.sp,
                        ),
                    )
                }
            } else {
                val safeState = state ?: WalletDashboardState()
                Column(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.Top,
                ) {
                    WidgetHeader(state = safeState, isCompact = isCompact)
                    Spacer(modifier = GlanceModifier.height(6.dp))

                    if (budget.targetAmount > 0.0) {
                        PersonalBudgetBlock(budget = budget, isCompact = isCompact)
                    } else {
                        FallbackNetBlock(state = safeState, isCompact = isCompact)
                    }

                    if (budget.daysUntilRenewal != null || budget.daysUntilSalary != null) {
                        Spacer(modifier = GlanceModifier.height(5.dp))
                        CountdownStrip(budget = budget, isCompact = isCompact)
                    }

                    if (!isCompact && state != null && (isExpanded || !budget.isConfigured)) {
                        Spacer(modifier = GlanceModifier.height(6.dp))
                        MonthlyMetricsCard(state = safeState)
                    }

                    if (isExpanded && state != null) {
                        Spacer(modifier = GlanceModifier.height(5.dp))
                        ExpandedDetailsRow(state = safeState)
                    }
                }
            }
        }
    }

    @Composable
    private fun PersonalBudgetBlock(
        budget: PersonalBudgetState,
        isCompact: Boolean,
    ) {
        val remaining = budget.remainingAmount
        val isOverspent = remaining < 0.0
        val remainingColor = if (isOverspent) SemanticNegative else SemanticPositive
        val fillColor = when {
            isOverspent -> SemanticNegative
            budget.progressFraction >= 0.85f -> AccentAmber
            else -> SemanticPositive
        }
        val mainAmountText = if (isOverspent) {
            "-${formatTry(abs(remaining))}"
        } else {
            formatTry(remaining)
        }
        val subtitleText = if (isOverspent) {
            "Hedef ${formatTry(abs(remaining))} aşıldı"
        } else if (isCompact) {
            "Kalan harcama"
        } else {
            "Kalan ${formatTry(remaining)} harcayabilirsiniz"
        }

        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ColorProvider(SurfaceCard))
                .cornerRadius(10.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isCompact) "Kalan Hedef" else "Bireysel Kalan",
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 10.sp,
                    ),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.defaultWeight())
                Text(
                    text = "${formatTry(budget.currentSpent)} / ${formatTry(budget.targetAmount)}",
                    style = TextStyle(
                        color = ColorProvider(TextSecondary),
                        fontSize = 10.sp,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(modifier = GlanceModifier.height(2.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = mainAmountText,
                    style = TextStyle(
                        color = ColorProvider(remainingColor),
                        fontSize = if (isCompact) 17.sp else 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                if (!isCompact) {
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = subtitleText,
                        style = TextStyle(
                            color = ColorProvider(TextSecondary),
                            fontSize = 10.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = GlanceModifier.height(5.dp))
            GlanceProgressBar(
                fraction = budget.progressFraction,
                fillColor = fillColor,
            )
        }
    }

    @Composable
    private fun GlanceProgressBar(
        fraction: Float,
        fillColor: Color,
    ) {
        val percent = (fraction.coerceIn(0f, 1f) * 100f).roundToInt()
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(4.dp)
                .background(ColorProvider(SurfaceRaised))
                .cornerRadius(2.dp),
        ) {
            if (percent >= 100) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(ColorProvider(fillColor))
                        .cornerRadius(2.dp),
                ) {}
            } else if (percent > 0) {
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(4.dp)
                        .background(ColorProvider(fillColor))
                        .cornerRadius(2.dp),
                ) {}
                val remainingSlots = ((100 - percent).toFloat() / percent.toFloat()).roundToInt().coerceAtLeast(1)
                repeat(remainingSlots.coerceAtMost(8)) {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                }
            }
        }
    }

    @Composable
    private fun CountdownStrip(
        budget: PersonalBudgetState,
        isCompact: Boolean,
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            budget.daysUntilSalary?.let { days ->
                val text = if (days == 0) "Maaş: Bugün" else if (isCompact) "Maaş: ${days}g" else "Maaş: $days gün"
                CountdownChip(
                    text = text,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
            if (budget.daysUntilSalary != null && budget.daysUntilRenewal != null) {
                Spacer(modifier = GlanceModifier.width(6.dp))
            }
            budget.daysUntilRenewal?.let { days ->
                val text = if (days == 0) "Yenilenme: Bugün" else if (isCompact) "Yenile: ${days}g" else "Yenilenme: $days gün"
                CountdownChip(
                    text = text,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
        }
    }

    @Composable
    private fun CountdownChip(
        text: String,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Box(
            modifier = modifier
                .background(ColorProvider(SurfaceRaised))
                .cornerRadius(8.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = text,
                style = TextStyle(
                    color = ColorProvider(TextPrimary),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }

    @Composable
    private fun FallbackNetBlock(
        state: WalletDashboardState,
        isCompact: Boolean,
    ) {
        val netColor = if (state.mertNetBalance >= 0.0) SemanticPositive else SemanticNegative
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ColorProvider(SurfaceCard))
                .cornerRadius(10.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = "Net Bakiye",
                style = TextStyle(
                    color = ColorProvider(TextMuted),
                    fontSize = 10.sp,
                ),
            )
            Text(
                text = formatTry(state.mertNetBalance),
                style = TextStyle(
                    color = ColorProvider(netColor),
                    fontSize = if (isCompact) 18.sp else 16.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            if (isCompact) {
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = "Gider ${formatTry(state.mertExpense)}",
                    style = TextStyle(
                        color = ColorProvider(TextSecondary),
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }

    @Composable
    private fun MonthlyMetricsCard(state: WalletDashboardState) {
        val netColor = if (state.mertNetBalance >= 0.0) SemanticPositive else SemanticNegative
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ColorProvider(SurfaceCard))
                .cornerRadius(10.dp)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            MetricCell(
                label = "Net Bakiye",
                value = formatTry(state.mertNetBalance),
                valueColor = netColor,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
            MetricCell(
                label = "Gider",
                value = formatTry(state.mertExpense),
                valueColor = TextPrimary,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
            MetricCell(
                label = "Taksit",
                value = formatTry(state.monthlyInstallmentLoad),
                valueColor = TextSecondary,
                modifier = GlanceModifier.defaultWeight(),
            )
        }
    }

    @Composable
    private fun WidgetHeader(
        state: WalletDashboardState,
        isCompact: Boolean,
    ) {
        val statusDotColor = when {
            state.isDemoMode || state.syncStatus == WalletSyncStatus.DEMO -> AccentAmber
            state.syncStatus == WalletSyncStatus.ERROR -> SemanticNegative
            else -> SemanticPositive
        }
        val titleText = if (isCompact || state.monthLabel.isBlank()) {
            "Cüzdan"
        } else {
            "Cüzdan · ${state.monthLabel}"
        }
        val metaText = when {
            state.isDemoMode -> "Demo"
            state.lastSyncedAtEpochMs != null -> formatEpochTime(state.lastSyncedAtEpochMs)
            else -> "Mert"
        }

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(6.dp)
                    .background(ColorProvider(statusDotColor))
                    .cornerRadius(3.dp),
            ) {}
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = titleText,
                style = TextStyle(
                    color = ColorProvider(TextPrimary),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Text(
                text = metaText,
                style = TextStyle(
                    color = ColorProvider(TextMuted),
                    fontSize = 10.sp,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .size(22.dp)
                    .background(ColorProvider(SurfaceRaised))
                    .cornerRadius(6.dp)
                    .clickable(actionRunCallback<RefreshWalletWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Cüzdanı yenile",
                    colorFilter = ColorFilter.tint(ColorProvider(TextSecondary)),
                    modifier = GlanceModifier.size(13.dp),
                )
            }
        }
    }

    @Composable
    private fun MetricCell(
        label: String,
        value: String,
        valueColor: Color,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Column(modifier = modifier) {
            Text(
                text = label,
                style = TextStyle(
                    color = ColorProvider(TextMuted),
                    fontSize = 10.sp,
                ),
                maxLines = 1,
            )
            Text(
                text = value,
                style = TextStyle(
                    color = ColorProvider(valueColor),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }

    @Composable
    private fun ExpandedDetailsRow(state: WalletDashboardState) {
        val nextDueCard = state.cards
            .filter { it.daysUntilDue != null }
            .minByOrNull { it.daysUntilDue ?: Int.MAX_VALUE }
            ?: state.cards.firstOrNull()

        val leftLabel = nextDueCard?.let { card ->
            val dueText = card.daysUntilDue?.let { "$it gün" } ?: card.scopeLabel
            "${card.name} · $dueText"
        } ?: "${state.cards.size} kart"

        val rightLabel = "Kalan taksit: ${formatTry(state.totalRemainingInstallmentDebt)}"

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(ColorProvider(SurfaceCard))
                .cornerRadius(10.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = leftLabel,
                style = TextStyle(
                    color = ColorProvider(TextSecondary),
                    fontSize = 10.sp,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
            Text(
                text = rightLabel,
                style = TextStyle(
                    color = ColorProvider(TextMuted),
                    fontSize = 10.sp,
                ),
                maxLines = 1,
            )
        }
    }

    private fun formatEpochTime(epochMs: Long): String {
        return runCatching {
            TimeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
        }.getOrDefault("")
    }
}
