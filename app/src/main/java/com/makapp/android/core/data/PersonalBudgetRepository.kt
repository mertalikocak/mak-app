package com.makapp.android.core.data

import com.makapp.android.core.model.PersonalBudgetState
import kotlinx.coroutines.flow.Flow

interface PersonalBudgetRepository {
    fun observeBudget(): Flow<PersonalBudgetState>
    suspend fun getBudgetSnapshot(): PersonalBudgetState
    suspend fun updateBudget(
        targetAmount: Double,
        currentSpent: Double,
        renewalDayOfMonth: Int?,
        salaryDayOfMonth: Int?,
    )
    suspend fun addTodaySpend(amount: Double, note: String = "")
    suspend fun resetSpent()
}
