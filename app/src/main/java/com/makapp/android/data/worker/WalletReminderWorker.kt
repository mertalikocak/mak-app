package com.makapp.android.data.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.makapp.android.MainActivity
import com.makapp.android.MakAppApplication
import com.makapp.android.R
import com.makapp.android.widget.WalletWidget
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object WalletReminderNotifier {
    const val CHANNEL_ID = "wallet_daily_reminder"
    const val NOTIFICATION_ID = 2001

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Cüzdan Harcama Hatırlatıcısı",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Günlük harcama girişi hatırlatmaları"
        }
        manager.createNotificationChannel(channel)
    }

    fun showReminderNotification(context: Context): Boolean {
        val appContext = context.applicationContext
        ensureChannel(appContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            putExtra(WalletWidget.EXTRA_START_TAB, WalletWidget.START_TAB_WALLET)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Bugün harcama yaptın mı?")
            .setContentText("Hemen giriş yap.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        return true
    }
}

object WalletReminderScheduler {
    private const val WORK_NAME = "makapp_wallet_daily_reminder"
    internal const val KEY_HOUR = "reminder_hour"
    internal const val KEY_MINUTE = "reminder_minute"

    internal fun computeNextReminderDelayMs(
        hour: Int,
        minute: Int,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): Long {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        var candidate = now.withHour(safeHour).withMinute(safeMinute).withSecond(0).withNano(0)
        if (!candidate.isAfter(now)) {
            candidate = candidate.plusDays(1)
        }
        return Duration.between(now, candidate).toMillis().coerceAtLeast(1_000L)
    }

    fun schedule(context: Context, hour: Int, minute: Int) {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val delayMs = computeNextReminderDelayMs(safeHour, safeMinute)

        val request = OneTimeWorkRequestBuilder<WalletReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    KEY_HOUR to safeHour,
                    KEY_MINUTE to safeMinute,
                ),
            )
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(WORK_NAME)
    }
}

class WalletReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val savedSettings = runCatching {
            (applicationContext as? MakAppApplication)?.container?.settingsRepository?.getSettings()
        }.getOrNull()

        if (savedSettings != null && !savedSettings.walletReminderEnabled) {
            return Result.success()
        }

        val hour = savedSettings?.walletReminderHour
            ?: inputData.getInt(WalletReminderScheduler.KEY_HOUR, 21)
        val minute = savedSettings?.walletReminderMinute
            ?: inputData.getInt(WalletReminderScheduler.KEY_MINUTE, 0)

        WalletReminderNotifier.showReminderNotification(applicationContext)
        WalletReminderScheduler.schedule(applicationContext, hour, minute)
        return Result.success()
    }
}
