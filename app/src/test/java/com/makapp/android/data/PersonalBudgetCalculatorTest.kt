package com.makapp.android.data

import com.makapp.android.core.model.PersonalBudgetCalculator
import com.makapp.android.core.model.PersonalBudgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PersonalBudgetCalculatorTest {

    @Test
    fun `daysUntilDayOfMonth returns 0 when today matches target day`() {
        val today = LocalDate.of(2026, 12, 18)
        assertEquals(0, PersonalBudgetCalculator.daysUntilDayOfMonth(18, today))
    }

    @Test
    fun `daysUntilDayOfMonth computes remaining days in same month`() {
        val today = LocalDate.of(2026, 12, 18)
        assertEquals(7, PersonalBudgetCalculator.daysUntilDayOfMonth(25, today))
    }

    @Test
    fun `daysUntilDayOfMonth rolls over to next month when day has passed`() {
        val today = LocalDate.of(2026, 12, 18)
        assertEquals(18, PersonalBudgetCalculator.daysUntilDayOfMonth(5, today))
    }

    @Test
    fun `daysUntilDayOfMonth clamps day 31 in shorter months`() {
        val feb = LocalDate.of(2026, 2, 10)
        assertEquals(18, PersonalBudgetCalculator.daysUntilDayOfMonth(31, feb))
        assertNull(PersonalBudgetCalculator.daysUntilDayOfMonth(null, feb))
    }

    @Test
    fun `PersonalBudgetState calculates remaining budget and progress accurately`() {
        val state = PersonalBudgetState(
            targetAmount = 30_000.0,
            currentSpent = 26_000.0,
            renewalDayOfMonth = 1,
            salaryDayOfMonth = 15,
            daysUntilRenewal = 14,
            daysUntilSalary = 28,
        )
        assertTrue(state.isConfigured)
        assertEquals(4_000.0, state.remainingAmount, 0.001)
        assertEquals(26f / 30f, state.progressFraction, 0.001f)

        val overspent = state.copy(currentSpent = 32_500.0)
        assertEquals(-2_500.0, overspent.remainingAmount, 0.001)
        assertEquals(1f, overspent.progressFraction, 0.001f)

        assertFalse(PersonalBudgetState().isConfigured)
    }

    @Test
    fun `currentRenewalPeriodKey computes period across month and year boundaries`() {
        assertNull(PersonalBudgetCalculator.currentRenewalPeriodKey(null, LocalDate.of(2026, 12, 18)))
        assertEquals(
            "2026-12",
            PersonalBudgetCalculator.currentRenewalPeriodKey(15, LocalDate.of(2026, 12, 15)),
        )
        assertEquals(
            "2026-12",
            PersonalBudgetCalculator.currentRenewalPeriodKey(15, LocalDate.of(2026, 12, 18)),
        )
        assertEquals(
            "2025-12",
            PersonalBudgetCalculator.currentRenewalPeriodKey(15, LocalDate.of(2026, 1, 5)),
        )
        assertEquals(
            "2026-02",
            PersonalBudgetCalculator.currentRenewalPeriodKey(31, LocalDate.of(2026, 2, 28)),
        )
    }

    @Test
    fun `shouldAutoReset triggers only when stored period differs from current period`() {
        val dec15 = LocalDate.of(2026, 12, 15)
        assertFalse(PersonalBudgetCalculator.shouldAutoReset(null, 15, dec15))
        assertFalse(PersonalBudgetCalculator.shouldAutoReset("", 15, dec15))
        assertFalse(PersonalBudgetCalculator.shouldAutoReset("2026-12", 15, dec15))
        assertTrue(PersonalBudgetCalculator.shouldAutoReset("2026-11", 15, dec15))
        assertFalse(PersonalBudgetCalculator.shouldAutoReset("2026-11", null, dec15))
    }
}
