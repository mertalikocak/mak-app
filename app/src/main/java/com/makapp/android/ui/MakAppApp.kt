package com.makapp.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.makapp.android.core.data.PersonalBudgetRepository
import com.makapp.android.core.data.SettingsRepository
import com.makapp.android.core.data.SocialRepository
import com.makapp.android.core.data.WalletRepository
import com.makapp.android.ui.settings.SettingsScreen
import com.makapp.android.ui.settings.SettingsViewModel
import com.makapp.android.ui.social.SocialDashboardScreen
import com.makapp.android.ui.social.SocialViewModel
import com.makapp.android.ui.theme.AccentAmber
import com.makapp.android.ui.theme.BgDeepest
import com.makapp.android.ui.theme.BgPage
import com.makapp.android.ui.theme.HairlineBorder
import com.makapp.android.ui.theme.MakAppTheme
import com.makapp.android.ui.theme.TextMuted
import com.makapp.android.ui.theme.TextPrimary
import com.makapp.android.ui.wallet.WalletScreen
import com.makapp.android.ui.wallet.WalletViewModel

private enum class MakAppTab(
    val label: String,
    val icon: ImageVector,
) {
    SOCIAL("Sosyal", Icons.Outlined.BarChart),
    WALLET("Cüzdan", Icons.Outlined.AccountBalanceWallet),
    SETTINGS("Ayarlar", Icons.Outlined.Tune),
}

@Composable
fun MakAppApp(
    socialRepository: SocialRepository,
    walletRepository: WalletRepository,
    personalBudgetRepository: PersonalBudgetRepository,
    settingsRepository: SettingsRepository,
    onScheduleSync: (Int) -> Unit,
    onUpdateWalletReminder: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    initialStartTab: String? = null,
    openPersonalSpendTrigger: Int = 0,
    onConsumeOpenPersonalSpend: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    MakAppTheme {
        var selectedTab by rememberSaveable {
            mutableStateOf(
                if (initialStartTab == "wallet" || openPersonalSpendTrigger > 0) {
                    MakAppTab.WALLET
                } else {
                    MakAppTab.SOCIAL
                },
            )
        }

        LaunchedEffect(initialStartTab, openPersonalSpendTrigger) {
            if (initialStartTab == "wallet" || openPersonalSpendTrigger > 0) {
                selectedTab = MakAppTab.WALLET
            }
        }

        val socialViewModel: SocialViewModel = viewModel(
            factory = SocialViewModel.factory(socialRepository),
        )
        val walletViewModel: WalletViewModel = viewModel(
            factory = WalletViewModel.factory(
                walletRepository = walletRepository,
                personalBudgetRepository = personalBudgetRepository,
            ),
        )
        val settingsViewModel: SettingsViewModel = viewModel(
            factory = SettingsViewModel.factory(
                settingsRepository = settingsRepository,
                socialRepository = socialRepository,
                onScheduleSync = onScheduleSync,
                onUpdateWalletReminder = onUpdateWalletReminder,
                walletRepository = walletRepository,
            ),
        )

        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = BgPage,
            contentWindowInsets = WindowInsets.statusBars,
            bottomBar = {
                MakAppBottomBar(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (selectedTab) {
                    MakAppTab.SOCIAL -> SocialDashboardScreen(viewModel = socialViewModel)
                    MakAppTab.WALLET -> WalletScreen(
                        viewModel = walletViewModel,
                        openPersonalSpendTrigger = openPersonalSpendTrigger,
                        onConsumeOpenPersonalSpend = onConsumeOpenPersonalSpend,
                    )
                    MakAppTab.SETTINGS -> SettingsScreen(viewModel = settingsViewModel)
                }
            }
        }
    }
}

@Composable
private fun MakAppBottomBar(
    selectedTab: MakAppTab,
    onSelectTab: (MakAppTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgDeepest)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MakAppTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val interactionSource = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (selected) AccentAmber else Color.Transparent),
                    )
                    Column(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (selected) TextPrimary else TextMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) TextPrimary else TextMuted,
                        )
                    }
                }
            }
        }
    }
}
