package com.makapp.android.data

import com.makapp.android.data.worker.WalletReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class WalletReminderSchedulerTest {

    private val zone = ZoneId.of("Europe/Istanbul")

    @Test
    fun `computeNextReminderDelayMs targets same day when scheduled time is in the future`() {
        val now = ZonedDateTime.of(2026, 12, 22, 18, 30, 0, 0, zone)
        val delayMs = WalletReminderScheduler.computeNextReminderDelayMs(
            hour = 21,
            minute = 0,
            now = now,
        )
        assertEquals(2L * 60 * 60 * 1000 + 30L * 60 * 1000, delayMs)
    }

    @Test
    fun `computeNextReminderDelayMs rolls to next day when scheduled time has passed`() {
        val now = ZonedDateTime.of(2026, 12, 22, 22, 15, 0, 0, zone)
        val delayMs = WalletReminderScheduler.computeNextReminderDelayMs(
            hour = 21,
            minute = 0,
            now = now,
        )
        assertEquals(22L * 60 * 60 * 1000 + 45L * 60 * 1000, delayMs)
    }

    @Test
    fun `computeNextReminderDelayMs rolls to next day when scheduled time matches exact minute`() {
        val now = ZonedDateTime.of(2026, 12, 22, 21, 0, 0, 0, zone)
        val delayMs = WalletReminderScheduler.computeNextReminderDelayMs(
            hour = 21,
            minute = 0,
            now = now,
        )
        assertEquals(24L * 60 * 60 * 1000, delayMs)
    }
}
