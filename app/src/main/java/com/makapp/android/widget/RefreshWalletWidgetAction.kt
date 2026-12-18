package com.makapp.android.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll

class RefreshWalletWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val repository = (context.applicationContext as? WidgetRepositoryProvider)?.walletRepository
        if (repository != null) {
            runCatching { repository.refresh() }
        }
        WalletWidget().updateAll(context)
    }
}
