package com.makapp.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.glance.appwidget.updateAll
import com.makapp.android.data.worker.SocialSyncScheduler
import com.makapp.android.data.worker.WalletReminderScheduler
import com.makapp.android.ui.MakAppApp
import com.makapp.android.ui.theme.MakAppTheme
import com.makapp.android.widget.WalletWidget
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var startTabState by mutableStateOf<String?>(null)
    private var openPersonalSpendTrigger by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(STATUS_BAR_SCRIM),
            navigationBarStyle = SystemBarStyle.dark(NAV_BAR_SCRIM),
        )
        consumeLaunchIntent(intent)

        val appContainer = (application as MakAppApplication).container

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                appContainer.socialRepository.observeDashboard()
                    .filter { !it.isRefreshing }
                    .map { it.lastSyncedAtEpochMs to it.channels }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect {
                        runCatching { appContainer.widgetSyncHook.onSynced(applicationContext) }
                    }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                appContainer.walletRepository.observeWallet()
                    .filter { !it.isRefreshing && !it.isMutating }
                    .map { Triple(it.monthKey, it.lastSyncedAtEpochMs, it.mertNetBalance) }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect {
                        runCatching { WalletWidget().updateAll(applicationContext) }
                    }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                appContainer.personalBudgetRepository.observeBudget()
                    .distinctUntilChanged()
                    .collect {
                        runCatching { WalletWidget().updateAll(applicationContext) }
                    }
            }
        }

        setContent {
            MakAppTheme {
                MakAppApp(
                    socialRepository = appContainer.socialRepository,
                    walletRepository = appContainer.walletRepository,
                    personalBudgetRepository = appContainer.personalBudgetRepository,
                    settingsRepository = appContainer.settingsRepository,
                    initialStartTab = startTabState,
                    openPersonalSpendTrigger = openPersonalSpendTrigger,
                    onConsumeOpenPersonalSpend = { openPersonalSpendTrigger = 0 },
                    onScheduleSync = { hours ->
                        SocialSyncScheduler.schedule(applicationContext, hours)
                        lifecycleScope.launch {
                            runCatching { appContainer.widgetSyncHook.onSynced(applicationContext) }
                        }
                    },
                    onUpdateWalletReminder = { enabled, hour, minute ->
                        if (enabled) {
                            WalletReminderScheduler.schedule(applicationContext, hour, minute)
                        } else {
                            WalletReminderScheduler.cancel(applicationContext)
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeLaunchIntent(intent)
    }

    private fun consumeLaunchIntent(targetIntent: Intent?) {
        if (targetIntent == null) return
        val requestedTab = targetIntent.getStringExtra(WalletWidget.EXTRA_START_TAB)
        if (requestedTab != null) {
            startTabState = requestedTab
        }
        if (targetIntent.getBooleanExtra(WalletWidget.EXTRA_OPEN_PERSONAL_SPEND, false)) {
            openPersonalSpendTrigger++
            targetIntent.removeExtra(WalletWidget.EXTRA_OPEN_PERSONAL_SPEND)
        }
    }

    private companion object {
        const val STATUS_BAR_SCRIM = 0xFF141415.toInt()
        const val NAV_BAR_SCRIM = 0xFF0F0F10.toInt()
    }
}
