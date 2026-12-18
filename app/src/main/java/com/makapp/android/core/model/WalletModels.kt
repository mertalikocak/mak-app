package com.makapp.android.core.model

enum class WalletSyncStatus { DEMO, SYNCED, SYNCING, ERROR }

data class WalletCardSummary(
    val id: String,
    val name: String,
    val scopeLabel: String, // "Ortak (%50)" | "Şahsi"
    val mertShare: Double,
    val totalStatement: Double,
    val statementDay: Int? = null,
    val dueDay: Int? = null,
    val daysUntilDue: Int? = null,
)

data class WalletInstallmentItem(
    val id: String,
    val cardId: String,
    val cardName: String,
    val productName: String,
    val totalAmount: Double,
    val totalInstallments: Int,
    val paidInstallments: Int,
    val monthlyMertShare: Double,
    val remainingMertShare: Double,
    val ownerLabel: String, // "Şahsi" | "Ortak (%50)"
)

data class WalletEntryItem(
    val id: String,
    val description: String,
    val amount: Double,
    val isIncome: Boolean,
)

data class WalletDashboardState(
    val monthKey: String = "", // YYYY-MM
    val monthLabel: String = "", // e.g. "Aralık 2026"
    val mertIncome: Double = 0.0,
    val mertExpense: Double = 0.0,
    val mertNetBalance: Double = 0.0,
    val mertCardShare: Double = 0.0,
    val mertIndividualExpense: Double = 0.0,
    val monthlyInstallmentLoad: Double = 0.0,
    val totalRemainingInstallmentDebt: Double = 0.0,
    val settlementSummary: String? = null,
    val cards: List<WalletCardSummary> = emptyList(),
    val installments: List<WalletInstallmentItem> = emptyList(),
    val recentEntries: List<WalletEntryItem> = emptyList(),
    val syncStatus: WalletSyncStatus = WalletSyncStatus.DEMO,
    val isDemoMode: Boolean = true,
    val isRefreshing: Boolean = false,
    val isMutating: Boolean = false,
    val lastSyncedAtEpochMs: Long? = null,
    val errorMessage: String? = null,
)
