package com.makapp.android.ui.wallet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.makapp.android.core.data.PersonalBudgetRepository
import com.makapp.android.core.data.WalletRepository
import com.makapp.android.core.model.PersonalBudgetState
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
    private val personalBudgetRepository: PersonalBudgetRepository,
) : ViewModel() {

    val uiState: StateFlow<WalletDashboardState> = walletRepository.observeWallet()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = WalletDashboardState(),
        )

    val budgetState: StateFlow<PersonalBudgetState> = personalBudgetRepository.observeBudget()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = PersonalBudgetState(),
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

    fun savePersonalBudget(
        targetAmount: Double,
        currentSpent: Double,
        renewalDay: Int?,
        salaryDay: Int?,
    ) {
        if (!targetAmount.isFinite() || targetAmount < 0.0 || !currentSpent.isFinite() || currentSpent < 0.0) {
            _feedback.value = WalletFeedback(
                message = "Hedef ve harcama tutarı sıfırdan küçük olamaz.",
                isError = true,
            )
            return
        }
        if (renewalDay != null && renewalDay !in 1..31) {
            _feedback.value = WalletFeedback(
                message = "Yenilenme günü 1 ile 31 arasında olmalı.",
                isError = true,
            )
            return
        }
        if (salaryDay != null && salaryDay !in 1..31) {
            _feedback.value = WalletFeedback(
                message = "Maaş günü 1 ile 31 arasında olmalı.",
                isError = true,
            )
            return
        }
        viewModelScope.launch {
            runCatching {
                personalBudgetRepository.updateBudget(
                    targetAmount = targetAmount,
                    currentSpent = currentSpent,
                    renewalDayOfMonth = renewalDay,
                    salaryDayOfMonth = salaryDay,
                )
            }.onSuccess {
                _feedback.value = WalletFeedback(
                    message = "Bireysel harcama hedefi güncellendi.",
                    isError = false,
                )
            }.onFailure { throwable ->
                _feedback.value = WalletFeedback(
                    message = throwable.message ?: "Hedef kaydedilemedi.",
                    isError = true,
                )
            }
        }
    }

    fun addTodaySpend(amount: Double, note: String = "") {
        if (!amount.isFinite() || amount <= 0.0) {
            _feedback.value = WalletFeedback(
                message = "Sıfırdan büyük bir harcama tutarı girin.",
                isError = true,
            )
            return
        }
        viewModelScope.launch {
            runCatching { personalBudgetRepository.addTodaySpend(amount, note) }
                .onSuccess {
                    _feedback.value = WalletFeedback(
                        message = "Bugünkü harcama eklendi.",
                        isError = false,
                    )
                }
                .onFailure { throwable ->
                    _feedback.value = WalletFeedback(
                        message = throwable.message ?: "Harcama eklenemedi.",
                        isError = true,
                    )
                }
        }
    }

    fun resetPersonalSpent() {
        viewModelScope.launch {
            runCatching { personalBudgetRepository.resetSpent() }
                .onSuccess {
                    _feedback.value = WalletFeedback(
                        message = "Mevcut bireysel harcamalar sıfırlandı.",
                        isError = false,
                    )
                }
                .onFailure { throwable ->
                    _feedback.value = WalletFeedback(
                        message = throwable.message ?: "Harcamalar sıfırlanamadı.",
                        isError = true,
                    )
                }
        }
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
        fun factory(
            walletRepository: WalletRepository,
            personalBudgetRepository: PersonalBudgetRepository,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return WalletViewModel(walletRepository, personalBudgetRepository) as T
                }
            }
    }
}
