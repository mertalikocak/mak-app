package com.makapp.android

import android.app.Application
import com.makapp.android.core.data.PersonalBudgetRepository
import com.makapp.android.core.data.SocialRepository
import com.makapp.android.core.data.WalletRepository
import com.makapp.android.core.model.AppSettings
import com.makapp.android.data.worker.SocialSyncScheduler
import com.makapp.android.data.worker.SocialSyncWorkerProvider
import com.makapp.android.data.worker.WalletReminderScheduler
import com.makapp.android.data.worker.WidgetSyncHook
import com.makapp.android.widget.WidgetRepositoryProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MakAppApplication : Application(), WidgetRepositoryProvider, SocialSyncWorkerProvider {

    lateinit var container: AppContainer
        private set

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val socialRepository: SocialRepository
        get() = container.socialRepository

    override val walletRepository: WalletRepository
        get() = container.walletRepository

    override val personalBudgetRepository: PersonalBudgetRepository
        get() = container.personalBudgetRepository

    override val widgetSyncHook: WidgetSyncHook
        get() = container.widgetSyncHook

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        applicationScope.launch {
            val settings = runCatching {
                container.settingsRepository.getSettings()
            }.getOrDefault(AppSettings())
            SocialSyncScheduler.schedule(this@MakAppApplication, settings.syncIntervalHours)
            if (settings.walletReminderEnabled) {
                WalletReminderScheduler.schedule(
                    context = this@MakAppApplication,
                    hour = settings.walletReminderHour,
                    minute = settings.walletReminderMinute,
                )
            }
        }
    }
}
