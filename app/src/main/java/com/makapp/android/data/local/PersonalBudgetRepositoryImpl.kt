package com.makapp.android.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.makapp.android.core.data.PersonalBudgetRepository
import com.makapp.android.core.model.PersonalBudgetCalculator
import com.makapp.android.core.model.PersonalBudgetState
import com.makapp.android.core.model.PersonalSpendEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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

    private val json = Json { ignoreUnknownKeys = true }

    override fun observeBudget(): Flow<PersonalBudgetState> {
        return dataStore.data
            .onStart { syncRenewalPeriod() }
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
        syncRenewalPeriod()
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
        val today = LocalDate.now(clock)
        dataStore.edit { prefs ->
            prefs[KEY_TARGET_AMOUNT] = safeTarget
            prefs[KEY_CURRENT_SPENT] = safeSpent
            if (renewalDayOfMonth != null) {
                val clampedRenewal = renewalDayOfMonth.coerceIn(1, 31)
                prefs[KEY_RENEWAL_DAY] = clampedRenewal
                val periodKey = PersonalBudgetCalculator.currentRenewalPeriodKey(clampedRenewal, today)
                if (periodKey != null) {
                    prefs[KEY_LAST_PERIOD_KEY] = periodKey
                }
            } else {
                prefs.remove(KEY_RENEWAL_DAY)
                prefs.remove(KEY_LAST_PERIOD_KEY)
            }
            if (salaryDayOfMonth != null) {
                prefs[KEY_SALARY_DAY] = salaryDayOfMonth.coerceIn(1, 31)
            } else {
                prefs.remove(KEY_SALARY_DAY)
            }
        }
    }

    override suspend fun addTodaySpend(amount: Double, note: String) {
        if (!amount.isFinite() || amount <= 0.0) return
        val today = LocalDate.now(clock)
        val cleanNote = note.trim()
        dataStore.edit { prefs ->
            syncRenewalPeriodInPrefs(prefs, today)
            val current = (prefs[KEY_CURRENT_SPENT] ?: 0.0).coerceAtLeast(0.0)
            prefs[KEY_CURRENT_SPENT] = current + amount

            val existing = decodeHistory(prefs[KEY_SPEND_HISTORY_JSON])
            val entry = PersonalSpendEntry(
                id = "${clock.millis()}_${existing.size}",
                dateIso = today.toString(),
                amount = amount,
                note = cleanNote,
            )
            val updated = (listOf(entry) + existing).take(MAX_HISTORY_ENTRIES)
            prefs[KEY_SPEND_HISTORY_JSON] = json.encodeToString(updated)
        }
    }

    override suspend fun resetSpent() {
        val today = LocalDate.now(clock)
        dataStore.edit { prefs ->
            prefs[KEY_CURRENT_SPENT] = 0.0
            prefs.remove(KEY_SPEND_HISTORY_JSON)
            val renewalDay = prefs[KEY_RENEWAL_DAY]?.coerceIn(1, 31)
            val periodKey = PersonalBudgetCalculator.currentRenewalPeriodKey(renewalDay, today)
            if (periodKey != null) {
                prefs[KEY_LAST_PERIOD_KEY] = periodKey
            } else {
                prefs.remove(KEY_LAST_PERIOD_KEY)
            }
        }
    }

    private suspend fun syncRenewalPeriod() {
        val today = LocalDate.now(clock)
        dataStore.edit { prefs ->
            syncRenewalPeriodInPrefs(prefs, today)
        }
    }

    private fun syncRenewalPeriodInPrefs(prefs: MutablePreferences, today: LocalDate) {
        val renewalDay = prefs[KEY_RENEWAL_DAY]?.coerceIn(1, 31)
        val currentPeriod = PersonalBudgetCalculator.currentRenewalPeriodKey(renewalDay, today)
        if (currentPeriod == null) {
            prefs.remove(KEY_LAST_PERIOD_KEY)
            return
        }
        val lastPeriod = prefs[KEY_LAST_PERIOD_KEY]
        if (PersonalBudgetCalculator.shouldAutoReset(lastPeriod, renewalDay, today)) {
            prefs[KEY_CURRENT_SPENT] = 0.0
            prefs.remove(KEY_SPEND_HISTORY_JSON)
        }
        if (lastPeriod != currentPeriod) {
            prefs[KEY_LAST_PERIOD_KEY] = currentPeriod
        }
    }

    private fun Preferences.toPersonalBudgetState(today: LocalDate): PersonalBudgetState {
        val target = (this[KEY_TARGET_AMOUNT] ?: 0.0).coerceAtLeast(0.0)
        val renewalDay = this[KEY_RENEWAL_DAY]?.coerceIn(1, 31)
        val salaryDay = this[KEY_SALARY_DAY]?.coerceIn(1, 31)
        val autoResetDue = PersonalBudgetCalculator.shouldAutoReset(
            lastPeriodKey = this[KEY_LAST_PERIOD_KEY],
            dayOfMonth = renewalDay,
            today = today,
        )
        val spent = if (autoResetDue) 0.0 else (this[KEY_CURRENT_SPENT] ?: 0.0).coerceAtLeast(0.0)
        val recentSpends = if (autoResetDue) emptyList() else decodeHistory(this[KEY_SPEND_HISTORY_JSON])
        return PersonalBudgetState(
            targetAmount = target,
            currentSpent = spent,
            renewalDayOfMonth = renewalDay,
            salaryDayOfMonth = salaryDay,
            daysUntilRenewal = PersonalBudgetCalculator.daysUntilDayOfMonth(renewalDay, today),
            daysUntilSalary = PersonalBudgetCalculator.daysUntilDayOfMonth(salaryDay, today),
            recentSpends = recentSpends,
        )
    }

    private fun decodeHistory(raw: String?): List<PersonalSpendEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<PersonalSpendEntry>>(raw) }.getOrDefault(emptyList())
    }

    private companion object {
        const val MAX_HISTORY_ENTRIES = 30
        val KEY_TARGET_AMOUNT = doublePreferencesKey("target_amount")
        val KEY_CURRENT_SPENT = doublePreferencesKey("current_spent")
        val KEY_RENEWAL_DAY = intPreferencesKey("renewal_day")
        val KEY_SALARY_DAY = intPreferencesKey("salary_day")
        val KEY_LAST_PERIOD_KEY = stringPreferencesKey("last_renewal_period_key")
        val KEY_SPEND_HISTORY_JSON = stringPreferencesKey("spend_history_json")
    }
}
