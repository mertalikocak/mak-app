package com.makapp.android.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.makapp.android.core.data.SocialRepository
import com.makapp.android.core.model.SyncResult

fun interface WidgetSyncHook {
    suspend fun onSynced(context: Context)
}

interface SocialSyncWorkerProvider {
    val socialRepository: SocialRepository
    val widgetSyncHook: WidgetSyncHook?
}

class SocialSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val provider = applicationContext as? SocialSyncWorkerProvider
            ?: return Result.failure()

        val result = provider.socialRepository.refreshAll(force = true)
        runCatching {
            provider.widgetSyncHook?.onSynced(applicationContext)
        }

        return when (result) {
            is SyncResult.Success,
            is SyncResult.Partial -> Result.success()
            is SyncResult.Error -> if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
