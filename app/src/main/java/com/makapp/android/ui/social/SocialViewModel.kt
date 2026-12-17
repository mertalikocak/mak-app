package com.makapp.android.ui.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.makapp.android.core.data.SocialRepository
import com.makapp.android.core.model.SocialDashboardState
import com.makapp.android.core.model.SyncResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SocialUiState(
    val dashboard: SocialDashboardState = SocialDashboardState(),
    val isRefreshing: Boolean = false,
    val inlineMessage: String? = null,
)

class SocialViewModel(
    private val socialRepository: SocialRepository,
) : ViewModel() {

    private val localRefreshing = MutableStateFlow(false)
    private val inlineMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SocialUiState> = combine(
        socialRepository.observeDashboard(),
        localRefreshing,
        inlineMessage,
    ) { dashboard, refreshing, message ->
        SocialUiState(
            dashboard = dashboard,
            isRefreshing = dashboard.isRefreshing || refreshing,
            inlineMessage = message ?: dashboard.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SocialUiState(),
    )

    init {
        viewModelScope.launch {
            runCatching {
                socialRepository.refreshAll(force = false)
            }
        }
    }

    fun refresh() {
        if (localRefreshing.value) return
        viewModelScope.launch {
            localRefreshing.value = true
            inlineMessage.value = null
            try {
                when (val result = socialRepository.refreshAll(force = true)) {
                    is SyncResult.Success -> inlineMessage.value = null
                    is SyncResult.Partial -> inlineMessage.value = result.message
                    is SyncResult.Error -> inlineMessage.value = result.message
                }
            } catch (t: Throwable) {
                inlineMessage.value = t.message ?: "Veriler güncellenirken bir sorun oluştu."
            } finally {
                localRefreshing.value = false
            }
        }
    }

    companion object {
        fun factory(socialRepository: SocialRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SocialViewModel(socialRepository) as T
                }
            }
    }
}
