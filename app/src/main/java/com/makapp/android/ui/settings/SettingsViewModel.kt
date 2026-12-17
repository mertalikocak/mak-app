package com.makapp.android.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.makapp.android.core.data.SettingsRepository
import com.makapp.android.core.data.SocialRepository
import com.makapp.android.core.model.AppSettings
import com.makapp.android.core.model.SyncResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    val tiktokUsername: String = "",
    val syncIntervalHours: Int = 2,
    val isSaving: Boolean = false,
    val syncFeedback: SyncFeedback? = null,
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val socialRepository: SocialRepository,
    private val onScheduleSync: (Int) -> Unit,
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
                        tiktokUsername = saved.tiktokUsername,
                        syncIntervalHours = saved.syncIntervalHours,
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

    fun onTiktokUsernameChange(value: String) {
        _uiState.update { it.copy(tiktokUsername = value, syncFeedback = null) }
    }

    fun onSyncIntervalChange(hours: Int) {
        _uiState.update { it.copy(syncIntervalHours = hours, syncFeedback = null) }
    }

    fun saveAndSync() {
        val current = _uiState.value
        if (current.isSaving) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, syncFeedback = null) }
            try {
                val updated = AppSettings(
                    youtubeApiKey = current.youtubeApiKey.trim(),
                    youtubeChannelInput = current.youtubeChannelInput.trim(),
                    apifyToken = current.apifyToken.trim(),
                    instagramUsername = current.instagramUsername.trim().removePrefix("@"),
                    tiktokUsername = current.tiktokUsername.trim().removePrefix("@"),
                    syncIntervalHours = current.syncIntervalHours,
                )
                settingsRepository.updateSettings(updated)
                onScheduleSync(updated.syncIntervalHours)

                val feedback = when (val result = socialRepository.refreshAll(force = true)) {
                    is SyncResult.Success -> SyncFeedback(
                        message = "Ayarlar kaydedildi ve veriler senkronize edildi.",
                        tone = SyncFeedbackTone.SUCCESS,
                    )
                    is SyncResult.Partial -> SyncFeedback(
                        message = result.message.ifBlank { "Ayarlar kaydedildi, kısmi senkronizasyon tamamlandı." },
                        tone = SyncFeedbackTone.PARTIAL,
                    )
                    is SyncResult.Error -> SyncFeedback(
                        message = result.message.ifBlank { "Ayarlar kaydedildi ancak senkronizasyon tamamlanamadı." },
                        tone = SyncFeedbackTone.ERROR,
                    )
                }

                _uiState.update {
                    it.copy(
                        youtubeApiKey = updated.youtubeApiKey,
                        youtubeChannelInput = updated.youtubeChannelInput,
                        apifyToken = updated.apifyToken,
                        instagramUsername = updated.instagramUsername,
                        tiktokUsername = updated.tiktokUsername,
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

    companion object {
        fun factory(
            settingsRepository: SettingsRepository,
            socialRepository: SocialRepository,
            onScheduleSync: (Int) -> Unit,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SettingsViewModel(
                    settingsRepository = settingsRepository,
                    socialRepository = socialRepository,
                    onScheduleSync = onScheduleSync,
                ) as T
            }
        }
    }
}
