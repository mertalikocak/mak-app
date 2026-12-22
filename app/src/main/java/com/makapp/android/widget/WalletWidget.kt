package com.makapp.android.widget

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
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
import com.makapp.android.core.model.PersonalBudgetState
import com.makapp.android.core.model.PersonalSpendEntry
import com.makapp.android.ui.common.formatTry
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class WalletWidget : GlanceAppWidget() {

    companion object {
        const val EXTRA_START_TAB = "start_tab"
        const val START_TAB_WALLET = "wallet"
        const val EXTRA_OPEN_PERSONAL_SPEND = "open_personal_spend"

        private val BgPage = Color(0xFF121214)
        private val SurfaceCard = Color(0xFF1A1A1D)
        private val SurfaceRaised = Color(0xFF252529)
        private val Hairline = Color(0xFF2B2B30)
        private val TextPrimary = Color(0xFFF2F2F4)
        private val TextSecondary = Color(0xFFA1A1AA)
        private val TextMuted = Color(0xFF7E7E86)
        private val AccentAmber = Color(0xFFE5A93B)
        private val SemanticPositive = Color(0xFF4CC38A)
        private val SemanticNegative = Color(0xFFE5484D)

        private val SpendDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale("tr", "TR"))
    }

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val provider = context.applicationContext as? WidgetRepositoryProvider
        val budgetSnapshot = provider?.personalBudgetRepository?.let { repo ->
            runCatching { repo.getBudgetSnapshot() }.getOrNull()
        } ?: PersonalBudgetState()

        val openWalletAction = actionStartActivity(
            ComponentName(context.packageName, "com.makapp.android.MainActivity"),
            actionParametersOf(
                ActionParameters.Key<String>(EXTRA_START_TAB) to START_TAB_WALLET,
            ),
        )
        val quickAddSpendAction = actionStartActivity(
            ComponentName(context.packageName, "com.makapp.android.MainActivity"),
            actionParametersOf(
                ActionParameters.Key<String>(EXTRA_START_TAB) to START_TAB_WALLET,
                ActionParameters.Key<Boolean>(EXTRA_OPEN_PERSONAL_SPEND) to true,
            ),
        )

        provideContent {
            WalletWidgetContent(
                budget = budgetSnapshot,
                isProviderAvailable = provider != null,
                openWalletAction = openWalletAction,
                quickAddSpendAction = quickAddSpendAction,
            )
        }
    }

    @Composable
    private fun WalletWidgetContent(
        budget: PersonalBudgetState,
        isProviderAvailable: Boolean,
        openWalletAction: Action,
        quickAddSpendAction: Action,
    ) {
        val size = LocalSize.current
        val isTall = size.height >= 240.dp
        val isMedium = size.height >= 140.dp
        val isCompact = size.width < 230.dp

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(ColorProvider(BgPage))
                .cornerRadius(20.dp)
                .clickable(openWalletAction)
                .padding(horizontal = 12.dp, vertical = if (isTall) 11.dp else 7.dp),
        ) {
            WidgetHeader(
                isCompact = isCompact,
                quickAddSpendAction = quickAddSpendAction,
            )

            Spacer(modifier = GlanceModifier.height(if (isTall) 8.dp else 5.dp))

            if (!isProviderAvailable) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .background(ColorProvider(SurfaceCard))
                        .cornerRadius(12.dp)
                        .padding(12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "Bağlantı bekleniyor",
                        style = TextStyle(
                            color = ColorProvider(TextMuted),
                            fontSize = 12.sp,
                        ),
                    )
                }
            } else {
                PersonalBudgetCard(
                    budget = budget,
                    isCompact = isCompact,
                    isExpanded = isTall,
                    modifier = GlanceModifier.fillMaxWidth(),
                )

                if (isTall) {
                    Spacer(modifier = GlanceModifier.height(6.dp))
                    RecentSpendsCard(
                        spends = budget.recentSpends,
                        maxItems = 4,
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    )
                } else if (!isCompact) {
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    CompactRecentSpendsCard(
                        spends = budget.recentSpends,
                        maxItems = 3,
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    )
                }

                if (isMedium && (budget.daysUntilSalary != null || budget.daysUntilRenewal != null)) {
                    Spacer(modifier = GlanceModifier.height(if (isTall) 6.dp else 4.dp))
                    CountdownStrip(budget = budget, isCompact = isCompact)
                }
            }
        }
    }

    @Composable
    private fun WidgetHeader(
        isCompact: Boolean,
        quickAddSpendAction: Action,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(6.dp)
                    .background(ColorProvider(AccentAmber))
                    .cornerRadius(3.dp),
            ) {}
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = if (isCompact) "Bireysel" else "Bireysel Harcama",
                style = TextStyle(
                    color = ColorProvider(TextPrimary),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .background(ColorProvider(AccentAmber))
                    .cornerRadius(8.dp)
                    .clickable(quickAddSpendAction)
                    .padding(horizontal = if (isCompact) 8.dp else 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isCompact) "+ Ekle" else "+ Hızlı Ekle",
                    style = TextStyle(
                        color = ColorProvider(BgPage),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }
    }

    @Composable
    private fun PersonalBudgetCard(
        budget: PersonalBudgetState,
        isCompact: Boolean,
        isExpanded: Boolean,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Column(
            modifier = modifier
                .background(ColorProvider(SurfaceCard))
                .cornerRadius(12.dp)
                .padding(horizontal = 11.dp, vertical = if (isExpanded) 10.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (budget.targetAmount <= 0.0) {
                Text(
                    text = "HEDEF BELİRLENMEDİ",
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
                Spacer(modifier = GlanceModifier.height(3.dp))
                Text(
                    text = if (budget.currentSpent > 0.0) {
                        "Harcanan: ${formatTry(budget.currentSpent)}"
                    } else {
                        "Henüz bireysel harcama yok"
                    },
                    style = TextStyle(
                        color = ColorProvider(TextPrimary),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                if (!isCompact) {
                    Spacer(modifier = GlanceModifier.height(3.dp))
                    Text(
                        text = "+ Hızlı Ekle ile bugüne harcama gir veya Cüzdan'dan hedef koy.",
                        style = TextStyle(
                            color = ColorProvider(TextMuted),
                            fontSize = 10.sp,
                        ),
                        maxLines = 2,
                    )
                }
            } else {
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
                val usedPercent = ((budget.currentSpent / budget.targetAmount) * 100.0)
                    .roundToInt()
                    .coerceAtLeast(0)

                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isOverspent) "HEDEF AŞILDI" else "KALAN BÜTÇE",
                        style = TextStyle(
                            color = ColorProvider(TextMuted),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Text(
                        text = "%$usedPercent kullanıldı",
                        style = TextStyle(
                            color = ColorProvider(TextSecondary),
                            fontSize = 10.sp,
                        ),
                        maxLines = 1,
                    )
                }

                Spacer(modifier = GlanceModifier.height(2.dp))

                Text(
                    text = mainAmountText,
                    style = TextStyle(
                        color = ColorProvider(remainingColor),
                        fontSize = if (isCompact || !isExpanded) 18.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )

                Spacer(modifier = GlanceModifier.height(if (isExpanded) 6.dp else 4.dp))

                GlanceProgressBar(
                    fraction = budget.progressFraction,
                    fillColor = fillColor,
                )

                Spacer(modifier = GlanceModifier.height(if (isExpanded) 7.dp else 5.dp))
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(ColorProvider(Hairline)),
                ) {}
                Spacer(modifier = GlanceModifier.height(if (isExpanded) 6.dp else 4.dp))

                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LabeledBudgetStat(
                        label = "Harcanan",
                        value = formatTry(budget.currentSpent),
                        valueColor = TextPrimary,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    LabeledBudgetStat(
                        label = "Hedef",
                        value = formatTry(budget.targetAmount),
                        valueColor = TextSecondary,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                }
            }
        }
    }

    @Composable
    private fun LabeledBudgetStat(
        label: String,
        value: String,
        valueColor: Color,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$label:",
                style = TextStyle(
                    color = ColorProvider(TextMuted),
                    fontSize = 10.sp,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.width(4.dp))
            Text(
                text = value,
                style = TextStyle(
                    color = ColorProvider(valueColor),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }

    @Composable
    private fun GlanceProgressBar(
        fraction: Float,
        fillColor: Color,
    ) {
        val percent = (fraction.coerceIn(0f, 1f) * 100f).roundToInt()
        val filledSlots = when {
            percent <= 0 -> 0
            percent >= 100 -> 10
            else -> (percent / 10).coerceIn(1, 9)
        }
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(5.dp)
                .background(ColorProvider(SurfaceRaised))
                .cornerRadius(3.dp),
        ) {
            if (filledSlots >= 10) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(ColorProvider(fillColor))
                        .cornerRadius(3.dp),
                ) {}
            } else if (filledSlots > 0) {
                repeat(filledSlots) {
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .height(5.dp)
                            .background(ColorProvider(fillColor)),
                    ) {}
                }
                repeat(10 - filledSlots) {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                }
            }
        }
    }

    @Composable
    private fun RecentSpendsCard(
        spends: List<PersonalSpendEntry>,
        maxItems: Int = 4,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Column(
            modifier = modifier
                .background(ColorProvider(SurfaceCard))
                .cornerRadius(12.dp)
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = "SON HARCAMALAR",
                style = TextStyle(
                    color = ColorProvider(TextMuted),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(4.dp))
            if (spends.isEmpty()) {
                Text(
                    text = "Henüz kayıtlı harcama yok",
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 10.sp,
                    ),
                    maxLines = 1,
                )
            } else {
                val visible = spends.take(maxItems)
                visible.forEachIndexed { index, entry ->
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatSpendDate(entry.dateIso),
                            style = TextStyle(
                                color = ColorProvider(TextMuted),
                                fontSize = 10.sp,
                            ),
                            maxLines = 1,
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            text = entry.note.ifBlank { "Harcama" },
                            style = TextStyle(
                                color = ColorProvider(TextSecondary),
                                fontSize = 10.sp,
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight(),
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            text = formatTry(entry.amount),
                            style = TextStyle(
                                color = ColorProvider(TextPrimary),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }
                    if (index < visible.lastIndex) {
                        Spacer(modifier = GlanceModifier.height(3.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun CompactRecentSpendsCard(
        spends: List<PersonalSpendEntry>,
        maxItems: Int = 3,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Column(
            modifier = modifier
                .background(ColorProvider(SurfaceCard))
                .cornerRadius(10.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (spends.isEmpty()) {
                Text(
                    text = "Son harcama: Henüz kayıt yok",
                    style = TextStyle(
                        color = ColorProvider(TextMuted),
                        fontSize = 10.sp,
                    ),
                    maxLines = 1,
                )
            } else {
                val visible = spends.take(maxItems)
                visible.forEachIndexed { index, entry ->
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatSpendDate(entry.dateIso),
                            style = TextStyle(
                                color = ColorProvider(TextMuted),
                                fontSize = 10.sp,
                            ),
                            maxLines = 1,
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            text = entry.note.ifBlank { "Harcama" },
                            style = TextStyle(
                                color = ColorProvider(TextSecondary),
                                fontSize = 10.sp,
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight(),
                        )
                        Spacer(modifier = GlanceModifier.width(6.dp))
                        Text(
                            text = formatTry(entry.amount),
                            style = TextStyle(
                                color = ColorProvider(TextPrimary),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }
                    if (index < visible.lastIndex) {
                        Spacer(modifier = GlanceModifier.height(3.dp))
                    }
                }
            }
        }
    }

    private fun formatSpendDate(dateIso: String): String {
        return runCatching {
            SpendDateFormatter.format(LocalDate.parse(dateIso))
        }.getOrDefault(dateIso)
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
                val text = if (days == 0) "Yenileme: Bugün" else if (isCompact) "Yenile: ${days}g" else "Yenileme: $days gün"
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
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = TextStyle(
                    color = ColorProvider(TextSecondary),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }
}
