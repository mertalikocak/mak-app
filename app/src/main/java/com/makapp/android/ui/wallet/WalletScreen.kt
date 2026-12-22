package com.makapp.android.ui.wallet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.makapp.android.core.model.PersonalBudgetState
import com.makapp.android.core.model.WalletCardSummary
import com.makapp.android.core.model.WalletDashboardState
import com.makapp.android.core.model.WalletEntryItem
import com.makapp.android.core.model.WalletInstallmentItem
import com.makapp.android.core.model.WalletSyncStatus
import com.makapp.android.ui.common.formatHourMinute
import com.makapp.android.ui.common.formatTry
import com.makapp.android.ui.theme.AccentAmber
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
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
fun WalletScreen(
    viewModel: WalletViewModel,
    openPersonalSpendTrigger: Int = 0,
    onConsumeOpenPersonalSpend: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val budgetState by viewModel.budgetState.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var lastFeedbackIsError by remember { mutableStateOf(false) }

    var showQuickEntrySheet by remember { mutableStateOf(false) }
    var showBudgetEditSheet by remember { mutableStateOf(false) }
    var showQuickPersonalSpendSheet by remember { mutableStateOf(false) }
    var selectedInstallment by remember { mutableStateOf<WalletInstallmentItem?>(null) }

    LaunchedEffect(openPersonalSpendTrigger) {
        if (openPersonalSpendTrigger > 0) {
            showQuickPersonalSpendSheet = true
            onConsumeOpenPersonalSpend()
        }
    }

    LaunchedEffect(feedback) {
        val current = feedback ?: return@LaunchedEffect
        lastFeedbackIsError = current.isError
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(current.message)
        viewModel.clearFeedback()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgPage),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "header") {
                WalletHeader(
                    state = state,
                    onPreviousMonth = viewModel::previousMonth,
                    onNextMonth = viewModel::nextMonth,
                    onRefresh = viewModel::refresh,
                    onOpenQuickEntry = { showQuickEntrySheet = true },
                )
            }

            val statusBanner = resolveStatusBanner(state)
            if (statusBanner != null) {
                item(key = "status_strip") {
                    WalletStatusStrip(
                        message = statusBanner.first,
                        isError = statusBanner.second,
                    )
                }
            }

            item(key = "personal_budget") {
                PersonalBudgetCard(
                    budget = budgetState,
                    onEditClick = { showBudgetEditSheet = true },
                    onAddTodaySpend = { amount -> viewModel.addTodaySpend(amount) },
                )
            }

            item(key = "monthly_summary") {
                MonthlySummaryCard(state = state)
            }

            item(key = "cards_statements") {
                CardsAndStatementsCard(
                    mertCardShare = state.mertCardShare,
                    cards = state.cards,
                )
            }

            item(key = "installments") {
                ActiveInstallmentsCard(
                    monthlyInstallmentLoad = state.monthlyInstallmentLoad,
                    totalRemainingInstallmentDebt = state.totalRemainingInstallmentDebt,
                    installments = state.installments,
                    enabled = !state.isMutating,
                    onInstallmentClick = { selectedInstallment = it },
                )
            }

            if (state.recentEntries.isNotEmpty()) {
                item(key = "recent_entries") {
                    RecentEntriesCard(entries = state.recentEntries)
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        ) { snackbarData ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceRaised)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (lastFeedbackIsError) SemanticNegative else SemanticPositive),
                )
                Text(
                    text = snackbarData.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            }
        }
    }

    if (showQuickEntrySheet) {
        QuickEntryBottomSheet(
            isMutating = state.isMutating,
            monthLabel = state.monthLabel.ifBlank { state.monthKey },
            onDismiss = { showQuickEntrySheet = false },
            onSubmitExpense = { description, amount ->
                viewModel.addExpense(description, amount)
                showQuickEntrySheet = false
            },
            onSubmitIncome = { description, amount ->
                viewModel.addIncome(description, amount)
                showQuickEntrySheet = false
            },
        )
    }

    selectedInstallment?.let { installment ->
        InstallmentConfirmationBottomSheet(
            item = installment,
            isMutating = state.isMutating,
            onDismiss = { selectedInstallment = null },
            onConfirmPaid = {
                viewModel.markInstallmentPaid(installment.id)
                selectedInstallment = null
            },
        )
    }

    if (showBudgetEditSheet) {
        PersonalBudgetEditBottomSheet(
            budget = budgetState,
            onDismiss = { showBudgetEditSheet = false },
            onSave = { target, spent, renewalDay, salaryDay ->
                viewModel.savePersonalBudget(
                    targetAmount = target,
                    currentSpent = spent,
                    renewalDay = renewalDay,
                    salaryDay = salaryDay,
                )
                showBudgetEditSheet = false
            },
            onResetSpent = {
                viewModel.resetPersonalSpent()
                showBudgetEditSheet = false
            },
        )
    }

    if (showQuickPersonalSpendSheet) {
        QuickPersonalSpendBottomSheet(
            budget = budgetState,
            onDismiss = { showQuickPersonalSpendSheet = false },
            onSubmit = { amount, note ->
                viewModel.addTodaySpend(amount, note)
                showQuickPersonalSpendSheet = false
            },
        )
    }
}

@Composable
private fun WalletHeader(
    state: WalletDashboardState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onRefresh: () -> Unit,
    onOpenQuickEntry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Cüzdan",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary,
                )
                val baseSubtitle = if (state.isDemoMode) {
                    "Demo verisi • Ayarlar'dan bağla"
                } else {
                    "Mert • Hane App senkronizasyonu"
                }
                val subtitle = when {
                    state.isRefreshing -> "$baseSubtitle · Yenileniyor"
                    !state.isDemoMode && state.lastSyncedAtEpochMs != null ->
                        "$baseSubtitle · ${formatHourMinute(state.lastSyncedAtEpochMs)}"
                    else -> baseSubtitle
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderIconButton(
                    icon = Icons.Outlined.Add,
                    contentDescription = "Yeni hareket ekle",
                    enabled = !state.isMutating,
                    onClick = onOpenQuickEntry,
                )
                HeaderIconButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Yenile",
                    enabled = !state.isRefreshing,
                    onClick = onRefresh,
                )
            }
        }

        MonthSwitcherBar(
            monthLabel = state.monthLabel.ifBlank { state.monthKey.ifBlank { "Bu Ay" } },
            onPreviousMonth = onPreviousMonth,
            onNextMonth = onNextMonth,
        )
    }
}

@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = TextSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun MonthSwitcherBar(
    monthLabel: String,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onPreviousMonth),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.ChevronLeft,
                contentDescription = "Önceki ay",
                tint = TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }

        Text(
            text = monthLabel,
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onNextMonth),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Sonraki ay",
                tint = TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun resolveStatusBanner(state: WalletDashboardState): Pair<String, Boolean>? {
    if (!state.errorMessage.isNullOrBlank()) {
        return state.errorMessage to true
    }
    if (state.syncStatus == WalletSyncStatus.ERROR) {
        return "Hane App senkronizasyonunda bir hata oluştu." to true
    }
    if (state.isDemoMode || state.syncStatus == WalletSyncStatus.DEMO) {
        return "Demo modu aktif • Gerçek veriler için Ayarlar'dan Hane App'i bağlayın." to false
    }
    return null
}

@Composable
private fun WalletStatusStrip(
    message: String,
    isError: Boolean,
) {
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
                .background(if (isError) SemanticNegative else AccentAmber),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
    }
}

@Composable
private fun MonthlySummaryCard(state: WalletDashboardState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Kalan Net Bakiye",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Text(
                text = formatTry(state.mertNetBalance),
                style = MakAppTextStyles.primaryMetric.copy(
                    color = if (state.mertNetBalance < 0.0) SemanticNegative else TextPrimary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        HorizontalDivider(thickness = 1.dp, color = HairlineBorder)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            SummaryMetricCell(
                label = "Aylık Gelir",
                value = formatTry(state.mertIncome),
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(
                thickness = 1.dp,
                color = HairlineBorder,
                modifier = Modifier.fillMaxHeight(),
            )
            SummaryMetricCell(
                label = "Toplam Gider",
                value = formatTry(state.mertExpense),
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(
                thickness = 1.dp,
                color = HairlineBorder,
                modifier = Modifier.fillMaxHeight(),
            )
            SummaryMetricCell(
                label = "Kart Payın",
                value = formatTry(state.mertCardShare),
                modifier = Modifier.weight(1f),
            )
        }

        val settlement = state.settlementSummary?.takeIf { it.isNotBlank() }
        if (settlement != null) {
            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(AccentAmber),
                )
                Text(
                    text = settlement,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SummaryMetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MakAppTextStyles.tabularCell.copy(fontSize = 14.sp),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CardsAndStatementsCard(
    mertCardShare: Double,
    cards: List<WalletCardSummary>,
) {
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
                text = "Kartlar & Ekstreler",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Text(
                text = "Payın: ${formatTry(mertCardShare)}",
                style = MakAppTextStyles.tabularMuted.copy(color = TextSecondary),
                maxLines = 1,
            )
        }

        if (cards.isEmpty()) {
            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Text(
                    text = "Bu ay için kart ekstresi bulunmuyor.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
        } else {
            cards.forEach { card ->
                HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                WalletCardRow(card = card)
            }
        }
    }
}

@Composable
private fun WalletCardRow(card: WalletCardSummary) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                ScopeBadge(label = card.scopeLabel)
            }

            val dueHint = buildCardDueHint(card)
            if (dueHint != null) {
                val isUrgent = card.daysUntilDue != null && card.daysUntilDue in 0..3
                Text(
                    text = dueHint,
                    style = MakAppTextStyles.tabularMuted.copy(
                        color = if (isUrgent) AccentAmber else TextMuted,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = formatTry(card.mertShare),
                style = MakAppTextStyles.tabularCell,
                color = TextPrimary,
                maxLines = 1,
            )
            if (card.totalStatement > 0.0 && abs(card.totalStatement - card.mertShare) > 0.01) {
                Text(
                    text = "Ekstre: ${formatTry(card.totalStatement)}",
                    style = MakAppTextStyles.tabularMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun buildCardDueHint(card: WalletCardSummary): String? {
    val base = when {
        card.dueDay != null -> "Son ödeme: Ayın ${card.dueDay}'i"
        card.statementDay != null -> "Ekstre: Ayın ${card.statementDay}'i"
        else -> null
    }
    val countdown = card.daysUntilDue?.let { days ->
        when {
            days == 0 -> "Bugün son gün"
            days > 0 -> "$days gün kaldı"
            else -> "${-days} gün geçti"
        }
    }
    return when {
        base != null && countdown != null -> "$base • $countdown"
        base != null -> base
        countdown != null -> countdown
        else -> null
    }
}

@Composable
private fun ActiveInstallmentsCard(
    monthlyInstallmentLoad: Double,
    totalRemainingInstallmentDebt: Double,
    installments: List<WalletInstallmentItem>,
    enabled: Boolean,
    onInstallmentClick: (WalletInstallmentItem) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Aktif Taksitler",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Aylık Taksit Yükü",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    Text(
                        text = formatTry(monthlyInstallmentLoad),
                        style = MakAppTextStyles.tabularCell,
                        color = TextPrimary,
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Kalan Toplam Borç",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    Text(
                        text = formatTry(totalRemainingInstallmentDebt),
                        style = MakAppTextStyles.tabularCell,
                        color = TextSecondary,
                    )
                }
            }
        }

        if (installments.isEmpty()) {
            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Text(
                    text = "Aktif taksit bulunmuyor.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
        } else {
            installments.forEach { item ->
                HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                InstallmentRow(
                    item = item,
                    enabled = enabled,
                    onClick = { onInstallmentClick(item) },
                )
            }
        }
    }
}

@Composable
private fun InstallmentRow(
    item: WalletInstallmentItem,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.productName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                ScopeBadge(label = item.ownerLabel)
            }
            Text(
                text = "${item.cardName} • ${item.paidInstallments}/${item.totalInstallments} taksit",
                style = MakAppTextStyles.tabularMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "${formatTry(item.monthlyMertShare)} / ay",
                style = MakAppTextStyles.tabularCell,
                color = TextPrimary,
                maxLines = 1,
            )
            Text(
                text = "${formatTry(item.remainingMertShare)} kalan",
                style = MakAppTextStyles.tabularMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RecentEntriesCard(entries: List<WalletEntryItem>) {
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
                text = "Son Mert Hareketleri",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Text(
                text = "${entries.size} kayıt",
                style = MakAppTextStyles.tabularMuted,
            )
        }

        entries.forEach { entry ->
            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (entry.isIncome) SemanticPositive else TextMuted),
                )
                Text(
                    text = entry.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val prefix = if (entry.isIncome) "+" else "-"
                Text(
                    text = "$prefix${formatTry(abs(entry.amount))}",
                    style = MakAppTextStyles.tabularCell.copy(
                        color = if (entry.isIncome) SemanticPositive else TextPrimary,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ScopeBadge(label: String) {
    val isShared = label.startsWith("Ortak", ignoreCase = true)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(SurfaceRaised)
            .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isShared) AccentAmber else TextSecondary,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickEntryBottomSheet(
    isMutating: Boolean,
    monthLabel: String,
    onDismiss: () -> Unit,
    onSubmitExpense: (String, Double) -> Unit,
    onSubmitIncome: (String, Double) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isIncome by remember { mutableStateOf(false) }
    var description by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }

    val parsedAmount = amountText.trim().replace(',', '.').toDoubleOrNull()
    val canSubmit = !isMutating &&
        description.trim().isNotEmpty() &&
        parsedAmount != null &&
        parsedAmount.isFinite() &&
        parsedAmount > 0.0

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCard,
        contentColor = TextPrimary,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = TextMuted.copy(alpha = 0.4f))
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Yeni Hareket",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                if (monthLabel.isNotBlank()) {
                    Text(
                        text = "$monthLabel • Mert şahsi kaydı",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EntryTypeChip(
                    label = "Gider",
                    selected = !isIncome,
                    onClick = { isIncome = false },
                    modifier = Modifier.weight(1f),
                )
                EntryTypeChip(
                    label = "Gelir",
                    selected = isIncome,
                    onClick = { isIncome = true },
                    modifier = Modifier.weight(1f),
                )
            }

            WalletInputField(
                label = "Açıklama",
                value = description,
                onValueChange = { description = it },
                placeholder = if (isIncome) "Örn. Danışmanlık ödemesi" else "Örn. Market alışverişi",
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Next,
                capitalization = KeyboardCapitalization.Sentences,
            )

            WalletInputField(
                label = "Tutar (₺)",
                value = amountText,
                onValueChange = { input ->
                    val filtered = input.filter { it.isDigit() || it == ',' || it == '.' }
                    amountText = filtered
                },
                placeholder = "0",
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Done,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TextPrimary)
                    .clickable(
                        enabled = canSubmit,
                        role = Role.Button,
                    ) {
                        val validAmount = parsedAmount ?: return@clickable
                        if (isIncome) {
                            onSubmitIncome(description.trim(), validAmount)
                        } else {
                            onSubmitExpense(description.trim(), validAmount)
                        }
                    }
                    .alpha(if (canSubmit) 1f else 0.45f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isMutating) "Kaydediliyor..." else "Kaydet",
                    style = MaterialTheme.typography.titleSmall,
                    color = BgPage,
                )
            }
        }
    }
}

@Composable
private fun EntryTypeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceRaised)
            .border(
                width = 1.dp,
                color = if (selected) AccentAmber else HairlineBorder,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) TextPrimary else TextSecondary,
        )
    }
}

@Composable
private fun WalletInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
) {
    var isFocused by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceRaised)
                .border(
                    width = 1.dp,
                    color = if (isFocused) AccentAmber else HairlineBorder,
                    shape = RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = TextPrimary,
                    fontFeatureSettings = if (keyboardType == KeyboardType.Decimal) "tnum" else null,
                ),
                cursorBrush = SolidColor(AccentAmber),
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = imeAction,
                    capitalization = capitalization,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focusState ->
                        isFocused = focusState.isFocused
                    },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstallmentConfirmationBottomSheet(
    item: WalletInstallmentItem,
    isMutating: Boolean,
    onDismiss: () -> Unit,
    onConfirmPaid: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCard,
        contentColor = TextPrimary,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = TextMuted.copy(alpha = 0.4f))
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.productName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    ScopeBadge(label = item.ownerLabel)
                }
                Text(
                    text = "${item.cardName} • ${item.paidInstallments}/${item.totalInstallments} taksit ödendi",
                    style = MakAppTextStyles.tabularMuted,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceRaised)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SheetDetailRow(
                    label = "Aylık payın",
                    value = formatTry(item.monthlyMertShare),
                )
                HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                SheetDetailRow(
                    label = "Kalan payın",
                    value = formatTry(item.remainingMertShare),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TextPrimary)
                        .clickable(
                            enabled = !isMutating,
                            role = Role.Button,
                            onClick = onConfirmPaid,
                        )
                        .alpha(if (isMutating) 0.55f else 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Bu ay ödendi (+1 taksit)",
                        style = MaterialTheme.typography.titleSmall,
                        color = BgPage,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceRaised)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable(
                            enabled = !isMutating,
                            role = Role.Button,
                            onClick = onDismiss,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Vazgeç",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetDetailRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Text(
            text = value,
            style = MakAppTextStyles.tabularCell,
            color = TextPrimary,
        )
    }
}

@Composable
private fun PersonalBudgetCard(
    budget: PersonalBudgetState,
    onEditClick: () -> Unit,
    onAddTodaySpend: (Double) -> Unit,
) {
    var todaySpendInput by remember { mutableStateOf("") }
    var isSpendFocused by remember { mutableStateOf(false) }
    val parsedSpend = todaySpendInput.trim().replace(',', '.').toDoubleOrNull()
    val canAddSpend = parsedSpend != null && parsedSpend > 0.0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Bireysel harcama hedefi",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(SurfaceRaised)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onEditClick)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (budget.isConfigured) "Düzenle" else "Hedef belirle",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentAmber,
                )
            }
        }

        if (!budget.isConfigured) {
            Text(
                text = "Aylık bireysel harcama limitini, mevcut harcamalarını, hedef yenilenme ve maaş gününü belirleyerek günlük kalan bütçeni takip et.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        } else {
            val remaining = budget.remainingAmount
            val isOverspent = remaining < 0.0
            val headlineText = if (isOverspent) {
                "-${formatTry(abs(remaining))}"
            } else {
                formatTry(remaining)
            }
            val helperCopy = if (isOverspent) {
                "Bireysel hedef ${formatTry(abs(remaining))} aşıldı"
            } else {
                "Kalan ${formatTry(remaining)} bireysel harcayabilirsiniz"
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = headlineText,
                    style = MakAppTextStyles.primaryMetric,
                    color = if (isOverspent) SemanticNegative else SemanticPositive,
                )
                Text(
                    text = helperCopy,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }

            if (budget.targetAmount > 0.0) {
                val fillColor = when {
                    isOverspent -> SemanticNegative
                    budget.progressFraction >= 0.85f -> AccentAmber
                    else -> SemanticPositive
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(SurfaceRaised),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(budget.progressFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(fillColor),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Harcanan: ${formatTry(budget.currentSpent)}",
                            style = MakAppTextStyles.tabularMuted,
                        )
                        Text(
                            text = "Hedef: ${formatTry(budget.targetAmount)}",
                            style = MakAppTextStyles.tabularMuted,
                        )
                    }
                }
            }

            if (budget.daysUntilRenewal != null || budget.daysUntilSalary != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    budget.daysUntilRenewal?.let { days ->
                        BudgetCountdownPill(
                            label = "Hedef yenilenme",
                            dayNumber = budget.renewalDayOfMonth,
                            daysRemaining = days,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    budget.daysUntilSalary?.let { days ->
                        BudgetCountdownPill(
                            label = "Maaş günü",
                            dayNumber = budget.salaryDayOfMonth,
                            daysRemaining = days,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Bugün ne harcadım?",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceRaised)
                            .border(
                                width = 1.dp,
                                color = if (isSpendFocused) AccentAmber else HairlineBorder,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (todaySpendInput.isEmpty()) {
                            Text(
                                text = "Örn. 1000",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                            )
                        }
                        BasicTextField(
                            value = todaySpendInput,
                            onValueChange = { input ->
                                todaySpendInput = input.filter { it.isDigit() || it == ',' || it == '.' }
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = TextPrimary,
                                fontFeatureSettings = "tnum",
                            ),
                            cursorBrush = SolidColor(AccentAmber),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isSpendFocused = it.isFocused },
                        )
                    }

                    Box(
                        modifier = Modifier
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (canAddSpend) AccentAmber else SurfaceRaised)
                            .border(
                                width = 1.dp,
                                color = if (canAddSpend) AccentAmber else HairlineBorder,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable(enabled = canAddSpend, role = Role.Button) {
                                val valid = parsedSpend ?: return@clickable
                                onAddTodaySpend(valid)
                                todaySpendInput = ""
                            }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Ekle",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (canAddSpend) BgPage else TextMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetCountdownPill(
    label: String,
    dayNumber: Int?,
    daysRemaining: Int,
    modifier: Modifier = Modifier,
) {
    val countdownText = if (daysRemaining == 0) "Bugün" else "$daysRemaining gün kaldı"
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceRaised)
            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = if (dayNumber != null) "$label (${dayNumber}. gün)" else label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = countdownText,
            style = MakAppTextStyles.tabularCell,
            color = TextPrimary,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PersonalBudgetEditBottomSheet(
    budget: PersonalBudgetState,
    onDismiss: () -> Unit,
    onSave: (targetAmount: Double, currentSpent: Double, renewalDay: Int?, salaryDay: Int?) -> Unit,
    onResetSpent: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun formatInitialAmount(amount: Double): String =
        if (amount <= 0.0) "" else if (amount % 1.0 == 0.0) amount.toLong().toString() else amount.toString()

    var targetText by remember { mutableStateOf(formatInitialAmount(budget.targetAmount)) }
    var spentText by remember { mutableStateOf(formatInitialAmount(budget.currentSpent)) }
    var renewalDayText by remember { mutableStateOf(budget.renewalDayOfMonth?.toString().orEmpty()) }
    var salaryDayText by remember { mutableStateOf(budget.salaryDayOfMonth?.toString().orEmpty()) }

    val parsedTarget = targetText.trim().replace(',', '.').toDoubleOrNull() ?: 0.0
    val parsedSpent = spentText.trim().replace(',', '.').toDoubleOrNull() ?: 0.0
    val parsedRenewal = renewalDayText.trim().toIntOrNull()?.takeIf { renewalDayText.isNotBlank() }
    val parsedSalary = salaryDayText.trim().toIntOrNull()?.takeIf { salaryDayText.isNotBlank() }
    val validDays = (renewalDayText.isBlank() || (parsedRenewal != null && parsedRenewal in 1..31)) &&
        (salaryDayText.isBlank() || (parsedSalary != null && parsedSalary in 1..31))
    val canSave = parsedTarget >= 0.0 && parsedSpent >= 0.0 && validDays

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCard,
        contentColor = TextPrimary,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = TextMuted.copy(alpha = 0.4f))
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Bireysel harcama hedefi",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                Text(
                    text = "Cihazda yerel saklanır. Yenilenme gününde mevcut harcama otomatik sıfırlanır, hedef sabit kalır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }

            WalletInputField(
                label = "Bireysel harcama hedefi (₺)",
                value = targetText,
                onValueChange = { input -> targetText = input.filter { it.isDigit() || it == ',' || it == '.' } },
                placeholder = "30000",
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Next,
            )

            WalletInputField(
                label = "Mevcut bireysel harcamalar (₺)",
                value = spentText,
                onValueChange = { input -> spentText = input.filter { it.isDigit() || it == ',' || it == '.' } },
                placeholder = "25000",
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Next,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    WalletInputField(
                        label = "Yenilenme günü (1-31)",
                        value = renewalDayText,
                        onValueChange = { input -> renewalDayText = input.filter { it.isDigit() }.take(2) },
                        placeholder = "Örn. 1",
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    WalletInputField(
                        label = "Maaş günü (1-31)",
                        value = salaryDayText,
                        onValueChange = { input -> salaryDayText = input.filter { it.isDigit() }.take(2) },
                        placeholder = "Örn. 15",
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TextPrimary)
                    .clickable(enabled = canSave, role = Role.Button) {
                        onSave(parsedTarget, parsedSpent, parsedRenewal, parsedSalary)
                    }
                    .alpha(if (canSave) 1f else 0.45f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Kaydet",
                    style = MaterialTheme.typography.titleSmall,
                    color = BgPage,
                )
            }

            if (budget.currentSpent > 0.0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceRaised)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onResetSpent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Mevcut harcamayı sıfırla",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickPersonalSpendBottomSheet(
    budget: PersonalBudgetState,
    onDismiss: () -> Unit,
    onSubmit: (Double, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusRequester = remember { FocusRequester() }
    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val parsedAmount = amountText.trim().replace(',', '.').toDoubleOrNull()
    val canSubmit = parsedAmount != null && parsedAmount.isFinite() && parsedAmount > 0.0

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCard,
        contentColor = TextPrimary,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = TextMuted.copy(alpha = 0.4f))
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Bugün ne harcadın?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                val subtitle = if (budget.targetAmount > 0.0) {
                    "Kalan bireysel bütçe: ${formatTry(budget.remainingAmount)}"
                } else {
                    "Tutarı girip doğrudan bugünkü harcamana ekle."
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceRaised)
                    .border(
                        width = 1.dp,
                        color = if (isFocused) AccentAmber else HairlineBorder,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (amountText.isEmpty()) {
                        Text(
                            text = "0 ₺",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextMuted,
                        )
                    }
                    BasicTextField(
                        value = amountText,
                        onValueChange = { input ->
                            amountText = input.filter { it.isDigit() || it == ',' || it == '.' }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(
                            color = TextPrimary,
                            fontFeatureSettings = "tnum",
                        ),
                        cursorBrush = SolidColor(AccentAmber),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { isFocused = it.isFocused },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(50, 100, 250, 500).forEach { preset ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceRaised)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                val base = parsedAmount ?: 0.0
                                val updated = base + preset
                                amountText = if (updated % 1.0 == 0.0) {
                                    updated.roundToLong().toString()
                                } else {
                                    updated.toString()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "+$preset ₺",
                            style = MakAppTextStyles.tabularCell,
                            color = TextSecondary,
                        )
                    }
                }
            }

            WalletInputField(
                label = "Açıklama (opsiyonel)",
                value = noteText,
                onValueChange = { noteText = it.take(40) },
                placeholder = "Örn. Kahve, Market, Yemek",
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Done,
                capitalization = KeyboardCapitalization.Sentences,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (canSubmit) AccentAmber else SurfaceRaised)
                    .border(
                        width = 1.dp,
                        color = if (canSubmit) AccentAmber else HairlineBorder,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable(enabled = canSubmit, role = Role.Button) {
                        parsedAmount?.let { onSubmit(it, noteText.trim()) }
                    }
                    .alpha(if (canSubmit) 1f else 0.55f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Bugüne ekle",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (canSubmit) BgPage else TextMuted,
                )
            }
        }
    }
}
