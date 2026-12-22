package com.makapp.android.core.model

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Serializable
data class PersonalSpendEntry(
    val id: String,
    val dateIso: String,
    val amount: Double,
    val note: String = "",
)

data class PersonalBudgetState(
    val targetAmount: Double = 0.0,
    val currentSpent: Double = 0.0,
    val renewalDayOfMonth: Int? = null,
    val salaryDayOfMonth: Int? = null,
    val daysUntilRenewal: Int? = null,
    val daysUntilSalary: Int? = null,
    val recentSpends: List<PersonalSpendEntry> = emptyList(),
) {
    val isConfigured: Boolean
        get() = targetAmount > 0.0 ||
            currentSpent > 0.0 ||
            renewalDayOfMonth != null ||
            salaryDayOfMonth != null ||
            recentSpends.isNotEmpty()

    val remainingAmount: Double
        get() = targetAmount - currentSpent

    val progressFraction: Float
        get() = if (targetAmount <= 0.0) {
            0f
        } else {
            (currentSpent / targetAmount).toFloat().coerceIn(0f, 1f)
        }
}

object PersonalBudgetCalculator {
    fun daysUntilDayOfMonth(dayOfMonth: Int?, today: LocalDate): Int? {
        if (dayOfMonth == null) return null
        val clampedDay = dayOfMonth.coerceIn(1, 31)
        val thisMonthTarget = LocalDate.of(
            today.year,
            today.month,
            minOf(clampedDay, today.lengthOfMonth()),
        )
        val targetDate = if (!thisMonthTarget.isBefore(today)) {
            thisMonthTarget
        } else {
            val nextMonth = today.plusMonths(1)
            LocalDate.of(
                nextMonth.year,
                nextMonth.month,
                minOf(clampedDay, nextMonth.lengthOfMonth()),
            )
        }
        return ChronoUnit.DAYS.between(today, targetDate).toInt()
    }

    fun currentRenewalPeriodKey(dayOfMonth: Int?, today: LocalDate): String? {
        if (dayOfMonth == null) return null
        val clampedDay = dayOfMonth.coerceIn(1, 31)
        val effectiveDay = minOf(clampedDay, today.lengthOfMonth())
        val periodMonth = if (today.dayOfMonth >= effectiveDay) today else today.minusMonths(1)
        val monthStr = periodMonth.monthValue.toString().padStart(2, '0')
        return "${periodMonth.year}-$monthStr"
    }

    fun shouldAutoReset(lastPeriodKey: String?, dayOfMonth: Int?, today: LocalDate): Boolean {
        val current = currentRenewalPeriodKey(dayOfMonth, today) ?: return false
        return !lastPeriodKey.isNullOrBlank() && lastPeriodKey != current
    }
}
