package com.makapp.android.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.makapp.android.BuildConfig
import com.makapp.android.core.data.SettingsRepository
import com.makapp.android.core.data.SocialRepository
import com.makapp.android.core.data.WalletRepository
import com.makapp.android.core.model.AppSettings
import com.makapp.android.core.model.SyncResult
import com.makapp.android.data.remote.AppReleaseInfo
import com.makapp.android.data.remote.AppUpdateManager
import com.makapp.android.data.remote.TikTokDisplayApiClient
import com.makapp.android.data.remote.TikTokTokenResult
import com.makapp.android.data.remote.UpdateCheckResult
import com.makapp.android.data.remote.UpdateDownloadResult
import com.makapp.android.data.worker.WalletReminderNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

enum class SyncFeedbackTone {
    SUCCESS,
    PARTIAL,
    ERROR,
}

data class SyncFeedback(
    val message: String,
    val tone: SyncFeedbackTone,
)

data class SettingsUiState(
    val youtubeApiKey: String = "",
    val youtubeChannelInput: String = "",
    val apifyToken: String = "",
    val instagramUsername: String = "",
    val instagramAccessToken: String = "",
    val instagramAccountId: String = "",
    val tiktokUsername: String = "",
    val tiktokClientKey: String = "",
    val tiktokClientSecret: String = "",
    val tiktokCallbackInput: String = "",
    val isTikTokConnected: Boolean = false,
    val isConnectingTikTok: Boolean = false,
    val tiktokConnectMessage: String? = null,
    val tiktokConnectTone: SyncFeedbackTone? = null,
    val syncIntervalHours: Int = 2,
    val firebaseProjectId: String = "",
    val firebaseApiKey: String = "",
    val walletReminderEnabled: Boolean = false,
    val walletReminderHour: Int = 21,
    val walletReminderMinute: Int = 0,
    val walletReminderStatusMessage: String? = null,
    val isSaving: Boolean = false,
    val syncFeedback: SyncFeedback? = null,
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val downloadProgress: Int? = null,
    val availableRelease: AppReleaseInfo? = null,
    val updateStatusMessage: String? = null,
    val updateStatusTone: SyncFeedbackTone? = null,
    val downloadedApkFile: File? = null,
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val socialRepository: SocialRepository,
    private val onScheduleSync: (Int) -> Unit,
    private val onUpdateWalletReminder: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    private val walletRepository: WalletRepository? = null,
    private val appUpdateManager: AppUpdateManager = AppUpdateManager(),
    private val tikTokDisplayApiClient: TikTokDisplayApiClient = TikTokDisplayApiClient(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { settingsRepository.getSettings() }.onSuccess { saved ->
                _uiState.update { current ->
                    current.copy(
                        youtubeApiKey = saved.youtubeApiKey,
                        youtubeChannelInput = saved.youtubeChannelInput,
                        apifyToken = saved.apifyToken,
                        instagramUsername = saved.instagramUsername,
                        instagramAccessToken = saved.instagramAccessToken,
                        instagramAccountId = saved.instagramAccountId,
                        tiktokUsername = saved.tiktokUsername,
                        tiktokClientKey = saved.tiktokClientKey,
                        tiktokClientSecret = saved.tiktokClientSecret,
                        isTikTokConnected = saved.tiktokRefreshToken.isNotBlank() || saved.tiktokAccessToken.isNotBlank(),
                        syncIntervalHours = saved.syncIntervalHours,
                        firebaseProjectId = saved.firebaseProjectId,
                        firebaseApiKey = saved.firebaseApiKey,
                        walletReminderEnabled = saved.walletReminderEnabled,
                        walletReminderHour = saved.walletReminderHour,
                        walletReminderMinute = saved.walletReminderMinute,
                    )
                }
            }
        }
    }

    fun onYoutubeApiKeyChange(value: String) {
        _uiState.update { it.copy(youtubeApiKey = value, syncFeedback = null) }
    }

    fun onYoutubeChannelInputChange(value: String) {
        _uiState.update { it.copy(youtubeChannelInput = value, syncFeedback = null) }
    }

    fun onApifyTokenChange(value: String) {
        _uiState.update { it.copy(apifyToken = value, syncFeedback = null) }
    }

    fun onInstagramUsernameChange(value: String) {
        _uiState.update { it.copy(instagramUsername = value, syncFeedback = null) }
    }

    fun onInstagramAccessTokenChange(value: String) {
        _uiState.update { it.copy(instagramAccessToken = value, syncFeedback = null) }
    }

    fun onInstagramAccountIdChange(value: String) {
        _uiState.update { it.copy(instagramAccountId = value, syncFeedback = null) }
    }

    fun onTiktokUsernameChange(value: String) {
        _uiState.update { it.copy(tiktokUsername = value, syncFeedback = null) }
    }

    fun onTiktokClientKeyChange(value: String) {
        _uiState.update { it.copy(tiktokClientKey = value, tiktokConnectMessage = null, syncFeedback = null) }
    }

    fun onTiktokClientSecretChange(value: String) {
        _uiState.update { it.copy(tiktokClientSecret = value, tiktokConnectMessage = null, syncFeedback = null) }
    }

    fun onTiktokCallbackInputChange(value: String) {
        _uiState.update { it.copy(tiktokCallbackInput = value, tiktokConnectMessage = null) }
    }

    fun buildTikTokAuthUrl(): String? {
        val key = _uiState.value.tiktokClientKey.trim()
        if (key.isBlank()) {
            _uiState.update {
                it.copy(
                    tiktokConnectMessage = "Önce TikTok Client Key girin.",
                    tiktokConnectTone = SyncFeedbackTone.ERROR,
                )
            }
            return null
        }
        return tikTokDisplayApiClient.buildAuthorizeUrl(key)
    }

    fun connectTikTokWithCode() {
        val current = _uiState.value
        if (current.isConnectingTikTok) return
        val clientKey = current.tiktokClientKey.trim()
        val clientSecret = current.tiktokClientSecret.trim()
        val rawInput = current.tiktokCallbackInput.trim()

        if (clientKey.isBlank() || clientSecret.isBlank() || rawInput.isBlank()) {
            _uiState.update {
                it.copy(
                    tiktokConnectMessage = "Client Key, Client Secret ve yönlendirme linki/kodunu girin.",
                    tiktokConnectTone = SyncFeedbackTone.ERROR,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isConnectingTikTok = true,
                    tiktokConnectMessage = null,
                    tiktokConnectTone = null,
                )
            }
            when (val result = tikTokDisplayApiClient.exchangeCodeForToken(clientKey, clientSecret, rawInput)) {
                is TikTokTokenResult.Success -> {
                    val existing = settingsRepository.getSettings()
                    val updated = existing.copy(
                        tiktokClientKey = clientKey,
                        tiktokClientSecret = clientSecret,
                        tiktokAccessToken = result.bundle.accessToken,
                        tiktokRefreshToken = result.bundle.refreshToken.ifBlank { existing.tiktokRefreshToken },
                        tiktokTokenExpiresAtEpochMs = result.bundle.expiresAtEpochMs,
                    )
                    settingsRepository.updateSettings(updated)
                    val refreshOutcome = runCatching { socialRepository.refreshAll(force = true) }.getOrNull()
                    _uiState.update {
                        it.copy(
                            tiktokClientKey = clientKey,
                            tiktokClientSecret = clientSecret,
                            tiktokCallbackInput = "",
                            isTikTokConnected = true,
                            isConnectingTikTok = false,
                            tiktokConnectMessage = if (refreshOutcome is SyncResult.Error) {
                                "TikTok bağlandı, ancak veri çekilemedi: ${refreshOutcome.message}"
                            } else {
                                "TikTok hesabı başarıyla bağlandı ve veriler çekildi."
                            },
                            tiktokConnectTone = if (refreshOutcome is SyncResult.Error) {
                                SyncFeedbackTone.PARTIAL
                            } else {
                                SyncFeedbackTone.SUCCESS
                            },
                        )
                    }
                }
                is TikTokTokenResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isConnectingTikTok = false,
                            tiktokConnectMessage = result.message,
                            tiktokConnectTone = SyncFeedbackTone.ERROR,
                        )
                    }
                }
            }
        }
    }

    fun disconnectTikTok() {
        viewModelScope.launch {
            val existing = settingsRepository.getSettings()
            settingsRepository.updateSettings(
                existing.copy(
                    tiktokAccessToken = "",
                    tiktokRefreshToken = "",
                    tiktokTokenExpiresAtEpochMs = 0L,
                )
            )
            _uiState.update {
                it.copy(
                    isTikTokConnected = false,
                    tiktokConnectMessage = "TikTok bağlantısı kaldırıldı.",
                    tiktokConnectTone = SyncFeedbackTone.PARTIAL,
                )
            }
        }
    }

    fun onSyncIntervalChange(hours: Int) {
        _uiState.update { it.copy(syncIntervalHours = hours, syncFeedback = null) }
    }

    fun onFirebaseProjectIdChanged(value: String) {
        _uiState.update { it.copy(firebaseProjectId = value, syncFeedback = null) }
    }

    fun onFirebaseApiKeyChanged(value: String) {
        _uiState.update { it.copy(firebaseApiKey = value, syncFeedback = null) }
    }

    fun onWalletReminderEnabledChange(enabled: Boolean) {
        val current = _uiState.value
        val safeHour = current.walletReminderHour.coerceIn(0, 23)
        val safeMinute = current.walletReminderMinute.coerceIn(0, 59)
        val formattedTime = String.format(Locale.US, "%02d:%02d", safeHour, safeMinute)
        val message = if (enabled) {
            "Her gün $formattedTime için hatırlatıcı açıldı."
        } else {
            "Harcama hatırlatıcısı kapatıldı."
        }
        _uiState.update {
            it.copy(
                walletReminderEnabled = enabled,
                walletReminderStatusMessage = message,
            )
        }
        viewModelScope.launch {
            runCatching {
                val existing = settingsRepository.getSettings()
                settingsRepository.updateSettings(
                    existing.copy(
                        walletReminderEnabled = enabled,
                        walletReminderHour = safeHour,
                        walletReminderMinute = safeMinute,
                    )
                )
            }
            onUpdateWalletReminder(enabled, safeHour, safeMinute)
        }
    }

    fun onWalletReminderTimeChange(hour: Int, minute: Int) {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val enabled = _uiState.value.walletReminderEnabled
        val formattedTime = String.format(Locale.US, "%02d:%02d", safeHour, safeMinute)
        _uiState.update {
            it.copy(
                walletReminderHour = safeHour,
                walletReminderMinute = safeMinute,
                walletReminderStatusMessage = "Bildirim saati $formattedTime olarak güncellendi.",
            )
        }
        viewModelScope.launch {
            runCatching {
                val existing = settingsRepository.getSettings()
                settingsRepository.updateSettings(
                    existing.copy(
                        walletReminderEnabled = enabled,
                        walletReminderHour = safeHour,
                        walletReminderMinute = safeMinute,
                    )
                )
            }
            if (enabled) {
                onUpdateWalletReminder(true, safeHour, safeMinute)
            }
        }
    }

    fun onWalletReminderPermissionDenied() {
        _uiState.update {
            it.copy(
                walletReminderEnabled = false,
                walletReminderStatusMessage = "Bildirim izni verilmedi. Ayarlardan izin verebilirsin.",
            )
        }
    }

    fun sendTestWalletReminder(context: Context) {
        val sent = WalletReminderNotifier.showReminderNotification(context.applicationContext)
        _uiState.update {
            it.copy(
                walletReminderStatusMessage = if (sent) {
                    "Test bildirimi gönderildi."
                } else {
                    "Bildirim izni gerekli."
                },
            )
        }
    }

    fun saveAndSync() {
        val current = _uiState.value
        if (current.isSaving) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, syncFeedback = null) }
            try {
                val existing = settingsRepository.getSettings()
                val updated = existing.copy(
                    youtubeApiKey = current.youtubeApiKey.trim(),
                    youtubeChannelInput = current.youtubeChannelInput.trim(),
                    apifyToken = current.apifyToken.trim(),
                    instagramUsername = current.instagramUsername.trim().removePrefix("@"),
                    instagramAccessToken = current.instagramAccessToken.trim(),
                    instagramAccountId = current.instagramAccountId.trim(),
                    tiktokUsername = current.tiktokUsername.trim().removePrefix("@"),
                    tiktokClientKey = current.tiktokClientKey.trim(),
                    tiktokClientSecret = current.tiktokClientSecret.trim(),
                    syncIntervalHours = current.syncIntervalHours,
                    firebaseProjectId = current.firebaseProjectId.trim(),
                    firebaseApiKey = current.firebaseApiKey.trim(),
                    walletReminderEnabled = current.walletReminderEnabled,
                    walletReminderHour = current.walletReminderHour.coerceIn(0, 23),
                    walletReminderMinute = current.walletReminderMinute.coerceIn(0, 59),
                )
                settingsRepository.updateSettings(updated)
                onScheduleSync(updated.syncIntervalHours)
                onUpdateWalletReminder(
                    updated.walletReminderEnabled,
                    updated.walletReminderHour,
                    updated.walletReminderMinute,
                )

                val socialResult = socialRepository.refreshAll(force = true)
                val walletResult = if (
                    walletRepository != null &&
                    updated.firebaseProjectId.isNotBlank() &&
                    updated.firebaseApiKey.isNotBlank()
                ) {
                    walletRepository.refresh()
                } else {
                    null
                }
                val feedback = buildSyncFeedback(
                    socialResult = socialResult,
                    walletResult = walletResult,
                )

                _uiState.update {
                    it.copy(
                        youtubeApiKey = updated.youtubeApiKey,
                        youtubeChannelInput = updated.youtubeChannelInput,
                        apifyToken = updated.apifyToken,
                        instagramUsername = updated.instagramUsername,
                        instagramAccessToken = updated.instagramAccessToken,
                        instagramAccountId = updated.instagramAccountId,
                        tiktokUsername = updated.tiktokUsername,
                        tiktokClientKey = updated.tiktokClientKey,
                        tiktokClientSecret = updated.tiktokClientSecret,
                        firebaseProjectId = updated.firebaseProjectId,
                        firebaseApiKey = updated.firebaseApiKey,
                        isSaving = false,
                        syncFeedback = feedback,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        syncFeedback = SyncFeedback(
                            message = t.message ?: "Ayarlar kaydedilirken bir hata oluştu.",
                            tone = SyncFeedbackTone.ERROR,
                        ),
                    )
                }
            }
        }
    }

    fun checkForUpdates() {
        val current = _uiState.value
        if (current.isCheckingUpdate || current.isDownloadingUpdate) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCheckingUpdate = true,
                    updateStatusMessage = null,
                    updateStatusTone = null,
                )
            }
            try {
                when (
                    val result = appUpdateManager.checkForUpdate(
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME,
                    )
                ) {
                    is UpdateCheckResult.Available -> {
                        val cachedFile = _uiState.value.downloadedApkFile
                            ?.takeIf { it.exists() && it.name.contains(result.release.versionName) }
                        _uiState.update {
                            it.copy(
                                isCheckingUpdate = false,
                                availableRelease = result.release,
                                downloadedApkFile = cachedFile,
                                updateStatusMessage = "Yeni sürüm mevcut: v${result.release.versionName}",
                                updateStatusTone = SyncFeedbackTone.SUCCESS,
                            )
                        }
                    }
                    is UpdateCheckResult.UpToDate -> {
                        _uiState.update {
                            it.copy(
                                isCheckingUpdate = false,
                                availableRelease = null,
                                downloadedApkFile = null,
                                updateStatusMessage = "Uygulama güncel (v${result.currentVersionName})",
                                updateStatusTone = SyncFeedbackTone.SUCCESS,
                            )
                        }
                    }
                    is UpdateCheckResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isCheckingUpdate = false,
                                updateStatusMessage = result.message.ifBlank { "Güncelleme denetlenemedi." },
                                updateStatusTone = SyncFeedbackTone.ERROR,
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isCheckingUpdate = false,
                        updateStatusMessage = t.message ?: "Güncelleme denetlenirken bir hata oluştu.",
                        updateStatusTone = SyncFeedbackTone.ERROR,
                    )
                }
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context) {
        val current = _uiState.value
        val release = current.availableRelease ?: return
        if (current.isDownloadingUpdate || current.isCheckingUpdate) return

        val appContext = context.applicationContext
        if (!appUpdateManager.canRequestPackageInstalls(appContext)) {
            runCatching {
                appContext.startActivity(appUpdateManager.buildUnknownSourcesIntent(appContext))
            }
            _uiState.update {
                it.copy(
                    updateStatusMessage = "Bilinmeyen kaynaklardan yüklemeye izin verdikten sonra tekrar dokunun.",
                    updateStatusTone = SyncFeedbackTone.PARTIAL,
                )
            }
            return
        }

        val existingFile = current.downloadedApkFile
        if (existingFile != null && existingFile.exists()) {
            launchInstallIntent(appContext, existingFile)
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDownloadingUpdate = true,
                    downloadProgress = 0,
                    updateStatusMessage = null,
                    updateStatusTone = null,
                )
            }
            try {
                when (
                    val result = appUpdateManager.downloadApk(appContext, release) { progress ->
                        _uiState.update { it.copy(downloadProgress = progress.coerceIn(0, 100)) }
                    }
                ) {
                    is UpdateDownloadResult.Downloaded -> {
                        _uiState.update {
                            it.copy(
                                isDownloadingUpdate = false,
                                downloadProgress = 100,
                                downloadedApkFile = result.apkFile,
                                updateStatusMessage = "Güncelleme indirildi. Kurulum başlatılıyor...",
                                updateStatusTone = SyncFeedbackTone.SUCCESS,
                            )
                        }
                        launchInstallIntent(appContext, result.apkFile)
                    }
                    is UpdateDownloadResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isDownloadingUpdate = false,
                                downloadProgress = null,
                                updateStatusMessage = result.message.ifBlank { "Güncelleme indirilemedi." },
                                updateStatusTone = SyncFeedbackTone.ERROR,
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        downloadProgress = null,
                        updateStatusMessage = t.message ?: "Güncelleme indirilirken bir hata oluştu.",
                        updateStatusTone = SyncFeedbackTone.ERROR,
                    )
                }
            }
        }
    }

    private fun launchInstallIntent(context: Context, apkFile: File) {
        runCatching {
            context.startActivity(appUpdateManager.buildInstallIntent(context, apkFile))
        }.onFailure { throwable ->
            _uiState.update {
                it.copy(
                    updateStatusMessage = throwable.message ?: "Kurulum başlatılamadı.",
                    updateStatusTone = SyncFeedbackTone.ERROR,
                )
            }
        }
    }

    private fun buildSyncFeedback(
        socialResult: SyncResult,
        walletResult: SyncResult?,
    ): SyncFeedback {
        if (walletResult == null) {
            return when (socialResult) {
                is SyncResult.Success -> SyncFeedback(
                    message = "Ayarlar kaydedildi ve veriler senkronize edildi.",
                    tone = SyncFeedbackTone.SUCCESS,
                )
                is SyncResult.Partial -> SyncFeedback(
                    message = socialResult.message.ifBlank { "Ayarlar kaydedildi, kısmi senkronizasyon tamamlandı." },
                    tone = SyncFeedbackTone.PARTIAL,
                )
                is SyncResult.Error -> SyncFeedback(
                    message = socialResult.message.ifBlank { "Ayarlar kaydedildi ancak senkronizasyon tamamlanamadı." },
                    tone = SyncFeedbackTone.ERROR,
                )
            }
        }

        if (socialResult is SyncResult.Success && walletResult is SyncResult.Success) {
            return SyncFeedback(
                message = "Ayarlar kaydedildi ve veriler senkronize edildi.",
                tone = SyncFeedbackTone.SUCCESS,
            )
        }

        val issues = buildList {
            when (socialResult) {
                is SyncResult.Partial -> add(socialResult.message.ifBlank { "Sosyal: kısmi senkronizasyon" })
                is SyncResult.Error -> add(socialResult.message.ifBlank { "Sosyal: senkronizasyon hatası" })
                is SyncResult.Success -> Unit
            }
            when (walletResult) {
                is SyncResult.Partial -> add("Cüzdan: ${walletResult.message.ifBlank { "kısmi senkronizasyon" }}")
                is SyncResult.Error -> add("Cüzdan: ${walletResult.message.ifBlank { "senkronizasyon hatası" }}")
                is SyncResult.Success -> Unit
            }
        }

        val tone = if (socialResult is SyncResult.Error && walletResult is SyncResult.Error) {
            SyncFeedbackTone.ERROR
        } else {
            SyncFeedbackTone.PARTIAL
        }

        return SyncFeedback(
            message = issues.joinToString(" | ").ifBlank { "Ayarlar kaydedildi, kısmi senkronizasyon tamamlandı." },
            tone = tone,
        )
    }

    companion object {
        fun factory(
            settingsRepository: SettingsRepository,
            socialRepository: SocialRepository,
            onScheduleSync: (Int) -> Unit,
            onUpdateWalletReminder: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
            walletRepository: WalletRepository? = null,
            appUpdateManager: AppUpdateManager = AppUpdateManager(),
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SettingsViewModel(
                    settingsRepository = settingsRepository,
                    socialRepository = socialRepository,
                    onScheduleSync = onScheduleSync,
                    onUpdateWalletReminder = onUpdateWalletReminder,
                    walletRepository = walletRepository,
                    appUpdateManager = appUpdateManager,
                ) as T
            }
        }
    }
}
