package com.makapp.android.ui.wallet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.makapp.android.core.data.WalletRepository
import com.makapp.android.core.model.SyncResult
import com.makapp.android.core.model.WalletDashboardState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

data class WalletFeedback(
    val message: String,
    val isError: Boolean,
)

class WalletViewModel(
    private val walletRepository: WalletRepository,
) : ViewModel() {

    val uiState: StateFlow<WalletDashboardState> = walletRepository.observeWallet()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = WalletDashboardState(),
        )

    private val _feedback = MutableStateFlow<WalletFeedback?>(null)
    val feedback: StateFlow<WalletFeedback?> = _feedback.asStateFlow()

    private var refreshInFlight = false
    private var mutationInFlight = false

    init {
        viewModelScope.launch {
            if (uiState.value.lastSyncedAtEpochMs == null && !uiState.value.isRefreshing) {
                runCatching { walletRepository.refresh() }
            }
        }
    }

    fun previousMonth() {
        val target = parseYearMonthOrNow(uiState.value.monthKey).minusMonths(1).toString()
        viewModelScope.launch {
            runCatching { walletRepository.selectMonth(target) }
                .onFailure { throwable ->
                    _feedback.value = WalletFeedback(
                        message = throwable.message ?: "Ay değiştirilemedi.",
                        isError = true,
                    )
                }
        }
    }

    fun nextMonth() {
        val target = parseYearMonthOrNow(uiState.value.monthKey).plusMonths(1).toString()
        viewModelScope.launch {
            runCatching { walletRepository.selectMonth(target) }
                .onFailure { throwable ->
                    _feedback.value = WalletFeedback(
                        message = throwable.message ?: "Ay değiştirilemedi.",
                        isError = true,
                    )
                }
        }
    }

    fun refresh() {
        if (refreshInFlight || uiState.value.isRefreshing) return
        viewModelScope.launch {
            refreshInFlight = true
            try {
                when (val result = walletRepository.refresh()) {
                    is SyncResult.Success -> Unit
                    is SyncResult.Partial -> _feedback.value = WalletFeedback(
                        message = result.message,
                        isError = false,
                    )
                    is SyncResult.Error -> _feedback.value = WalletFeedback(
                        message = result.message,
                        isError = true,
                    )
                }
            } catch (t: Throwable) {
                _feedback.value = WalletFeedback(
                    message = t.message ?: "Cüzdan verileri yenilenirken bir sorun oluştu.",
                    isError = true,
                )
            } finally {
                refreshInFlight = false
            }
        }
    }

    fun addExpense(description: String, amount: Double) {
        val trimmed = description.trim()
        if (trimmed.isEmpty() || !amount.isFinite() || amount <= 0.0) {
            _feedback.value = WalletFeedback(
                message = "Açıklama ve sıfırdan büyük bir tutar girin.",
                isError = true,
            )
            return
        }
        val monthKey = resolveActiveMonthKey()
        launchMutation(successMessage = "Gider kaydedildi.") {
            walletRepository.addMertExpense(
                monthKey = monthKey,
                description = trimmed,
                amount = amount,
            )
        }
    }

    fun addIncome(description: String, amount: Double) {
        val trimmed = description.trim()
        if (trimmed.isEmpty() || !amount.isFinite() || amount <= 0.0) {
            _feedback.value = WalletFeedback(
                message = "Açıklama ve sıfırdan büyük bir tutar girin.",
                isError = true,
            )
            return
        }
        val monthKey = resolveActiveMonthKey()
        launchMutation(successMessage = "Gelir kaydedildi.") {
            walletRepository.addMertIncome(
                monthKey = monthKey,
                description = trimmed,
                amount = amount,
            )
        }
    }

    fun markInstallmentPaid(installmentId: String) {
        if (installmentId.isBlank()) return
        launchMutation(successMessage = "Taksit ödendi olarak işaretlendi.") {
            walletRepository.markInstallmentPaid(installmentId)
        }
    }

    fun clearFeedback() {
        _feedback.value = null
    }

    private fun launchMutation(
        successMessage: String,
        action: suspend () -> SyncResult,
    ) {
        if (mutationInFlight || uiState.value.isMutating) return
        viewModelScope.launch {
            mutationInFlight = true
            try {
                when (val result = action()) {
                    is SyncResult.Success -> _feedback.value = WalletFeedback(
                        message = successMessage,
                        isError = false,
                    )
                    is SyncResult.Partial -> _feedback.value = WalletFeedback(
                        message = result.message,
                        isError = false,
                    )
                    is SyncResult.Error -> _feedback.value = WalletFeedback(
                        message = result.message,
                        isError = true,
                    )
                }
            } catch (t: Throwable) {
                _feedback.value = WalletFeedback(
                    message = t.message ?: "İşlem kaydedilirken bir sorun oluştu.",
                    isError = true,
                )
            } finally {
                mutationInFlight = false
            }
        }
    }

    private fun resolveActiveMonthKey(): String =
        uiState.value.monthKey.takeIf { it.isNotBlank() } ?: YearMonth.now().toString()

    private fun parseYearMonthOrNow(monthKey: String): YearMonth =
        runCatching { YearMonth.parse(monthKey) }.getOrElse { YearMonth.now() }

    companion object {
        fun factory(walletRepository: WalletRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return WalletViewModel(walletRepository) as T
                }
            }
    }
}
