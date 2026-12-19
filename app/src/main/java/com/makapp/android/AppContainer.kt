package com.makapp.android

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.makapp.android.core.data.PersonalBudgetRepository
import com.makapp.android.core.data.SettingsRepository
import com.makapp.android.core.data.SocialRepository
import com.makapp.android.core.data.WalletRepository
import com.makapp.android.data.local.MakAppDatabase
import com.makapp.android.data.local.PersonalBudgetRepositoryImpl
import com.makapp.android.data.local.SettingsRepositoryImpl
import com.makapp.android.data.remote.ApifyApiClient
import com.makapp.android.data.remote.AppUpdateManager
import com.makapp.android.data.remote.HaneFirestoreClient
import com.makapp.android.data.remote.InstagramGraphApiClient
import com.makapp.android.data.remote.SocialWebProfileClient
import com.makapp.android.data.remote.TikTokDisplayApiClient
import com.makapp.android.data.remote.YouTubeApiClient
import com.makapp.android.data.repository.SocialRepositoryImpl
import com.makapp.android.data.repository.WalletRepositoryImpl
import com.makapp.android.data.worker.WidgetSyncHook
import com.makapp.android.widget.SocialStatsWidget

class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext

    val database: MakAppDatabase by lazy {
        MakAppDatabase.getInstance(appContext)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepositoryImpl(appContext)
    }

    private val youTubeApiClient: YouTubeApiClient by lazy {
        YouTubeApiClient()
    }

    private val apifyApiClient: ApifyApiClient by lazy {
        ApifyApiClient()
    }

    private val socialWebProfileClient: SocialWebProfileClient by lazy {
        SocialWebProfileClient()
    }

    private val instagramGraphApiClient: InstagramGraphApiClient by lazy {
        InstagramGraphApiClient()
    }

    val tikTokDisplayApiClient: TikTokDisplayApiClient by lazy {
        TikTokDisplayApiClient()
    }

    private val haneFirestoreClient: HaneFirestoreClient by lazy {
        HaneFirestoreClient()
    }

    val appUpdateManager: AppUpdateManager by lazy {
        AppUpdateManager()
    }

    val socialRepository: SocialRepository by lazy {
        SocialRepositoryImpl(
            database = database,
            settingsRepository = settingsRepository,
            youTubeApiClient = youTubeApiClient,
            apifyApiClient = apifyApiClient,
            socialWebProfileClient = socialWebProfileClient,
            instagramGraphApiClient = instagramGraphApiClient,
            tikTokDisplayApiClient = tikTokDisplayApiClient,
        )
    }

    val walletRepository: WalletRepository by lazy {
        WalletRepositoryImpl(
            settingsRepository = settingsRepository,
            firestoreClient = haneFirestoreClient,
        )
    }

    val personalBudgetRepository: PersonalBudgetRepository by lazy {
        PersonalBudgetRepositoryImpl(appContext)
    }

    val widgetSyncHook: WidgetSyncHook by lazy {
        WidgetSyncHook { syncContext ->
            SocialStatsWidget().updateAll(syncContext)
        }
    }
}
