package com.makapp.android.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.makapp.android.core.data.PersonalBudgetRepository
import com.makapp.android.core.model.PersonalBudgetCalculator
import com.makapp.android.core.model.PersonalBudgetState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.Clock
import java.time.LocalDate

private val Context.personalBudgetDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "makapp_personal_budget",
)

class PersonalBudgetRepositoryImpl(
    private val context: Context,
    private val clock: Clock = Clock.systemDefaultZone(),
) : PersonalBudgetRepository {

    private val dataStore: DataStore<Preferences>
        get() = context.applicationContext.personalBudgetDataStore

    override fun observeBudget(): Flow<PersonalBudgetState> {
        return dataStore.data
            .catch { throwable ->
                if (throwable is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw throwable
                }
            }
            .map { prefs -> prefs.toPersonalBudgetState(LocalDate.now(clock)) }
    }

    override suspend fun getBudgetSnapshot(): PersonalBudgetState {
        return observeBudget().first()
    }

    override suspend fun updateBudget(
        targetAmount: Double,
        currentSpent: Double,
        renewalDayOfMonth: Int?,
        salaryDayOfMonth: Int?,
    ) {
        val safeTarget = targetAmount.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val safeSpent = currentSpent.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        dataStore.edit { prefs ->
            prefs[KEY_TARGET_AMOUNT] = safeTarget
            prefs[KEY_CURRENT_SPENT] = safeSpent
            if (renewalDayOfMonth != null) {
                prefs[KEY_RENEWAL_DAY] = renewalDayOfMonth.coerceIn(1, 31)
            } else {
                prefs.remove(KEY_RENEWAL_DAY)
            }
            if (salaryDayOfMonth != null) {
                prefs[KEY_SALARY_DAY] = salaryDayOfMonth.coerceIn(1, 31)
            } else {
                prefs.remove(KEY_SALARY_DAY)
            }
        }
    }

    override suspend fun addTodaySpend(amount: Double) {
        if (!amount.isFinite() || amount <= 0.0) return
        dataStore.edit { prefs ->
            val current = (prefs[KEY_CURRENT_SPENT] ?: 0.0).coerceAtLeast(0.0)
            prefs[KEY_CURRENT_SPENT] = current + amount
        }
    }

    override suspend fun resetSpent() {
        dataStore.edit { prefs ->
            prefs[KEY_CURRENT_SPENT] = 0.0
        }
    }

    private fun Preferences.toPersonalBudgetState(today: LocalDate): PersonalBudgetState {
        val target = (this[KEY_TARGET_AMOUNT] ?: 0.0).coerceAtLeast(0.0)
        val spent = (this[KEY_CURRENT_SPENT] ?: 0.0).coerceAtLeast(0.0)
        val renewalDay = this[KEY_RENEWAL_DAY]?.coerceIn(1, 31)
        val salaryDay = this[KEY_SALARY_DAY]?.coerceIn(1, 31)
        return PersonalBudgetState(
            targetAmount = target,
            currentSpent = spent,
            renewalDayOfMonth = renewalDay,
            salaryDayOfMonth = salaryDay,
            daysUntilRenewal = PersonalBudgetCalculator.daysUntilDayOfMonth(renewalDay, today),
            daysUntilSalary = PersonalBudgetCalculator.daysUntilDayOfMonth(salaryDay, today),
        )
    }

    private companion object {
        val KEY_TARGET_AMOUNT = doublePreferencesKey("target_amount")
        val KEY_CURRENT_SPENT = doublePreferencesKey("current_spent")
        val KEY_RENEWAL_DAY = intPreferencesKey("renewal_day")
        val KEY_SALARY_DAY = intPreferencesKey("salary_day")
    }
}
