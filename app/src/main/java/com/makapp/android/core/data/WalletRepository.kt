package com.makapp.android.core.data

import com.makapp.android.core.model.SyncResult
import com.makapp.android.core.model.WalletDashboardState
import kotlinx.coroutines.flow.Flow

interface WalletRepository {
    fun observeWallet(): Flow<WalletDashboardState>
    suspend fun getWidgetSnapshot(): WalletDashboardState
    suspend fun selectMonth(monthKey: String)
    suspend fun refresh(): SyncResult
    suspend fun addMertExpense(monthKey: String, description: String, amount: Double): SyncResult
    suspend fun addMertIncome(monthKey: String, description: String, amount: Double): SyncResult
    suspend fun markInstallmentPaid(installmentId: String): SyncResult
}
