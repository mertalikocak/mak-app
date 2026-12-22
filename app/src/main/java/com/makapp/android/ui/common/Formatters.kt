package com.makapp.android.ui.common

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private val TurkishLocale = Locale("tr", "TR")
private val TurkishDecimalSymbols = DecimalFormatSymbols(TurkishLocale)
private val IntegerFormatter = NumberFormat.getIntegerInstance(TurkishLocale)
private val TryDecimalFormatter = DecimalFormat("#,##0.00", TurkishDecimalSymbols)
private val CompactDecimalSymbols = DecimalFormatSymbols(Locale.US)
private val OneDecimalFormatter = DecimalFormat("0.#", CompactDecimalSymbols)
private val TimeFormatter = DateTimeFormatter.ofPattern("HH:mm", TurkishLocale)
private val DayMonthFormatter = DateTimeFormatter.ofPattern("d MMM", TurkishLocale)
private val AxisDateFormatter = DateTimeFormatter.ofPattern("dd.MM", TurkishLocale)
private val FullDateFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", TurkishLocale)

fun formatCompactCount(value: Long): String {
    val sign = if (value < 0L) "-" else ""
    val absValue = abs(value)
    return when {
        absValue >= 1_000_000_000L -> {
            val scaled = absValue / 1_000_000_000.0
            "$sign${OneDecimalFormatter.format(scaled)}Mr"
        }
        absValue >= 1_000_000L -> {
            val scaled = absValue / 1_000_000.0
            "$sign${OneDecimalFormatter.format(scaled)}M"
        }
        absValue >= 1_000L -> {
            val scaled = absValue / 1_000.0
            "$sign${OneDecimalFormatter.format(scaled)}B"
        }
        else -> "$sign$absValue"
    }
}

fun formatGroupedInteger(value: Long): String = synchronized(IntegerFormatter) {
    IntegerFormatter.format(value)
}

fun formatDeltaCompact(delta: Long): String = when {
    delta > 0L -> "+${formatCompactCount(delta)}"
    delta < 0L -> formatCompactCount(delta)
    else -> "0"
}

fun formatHourMinute(epochMs: Long): String {
    val zoned = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
    return TimeFormatter.format(zoned)
}

fun formatDayMonth(epochMs: Long): String {
    val zoned = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
    return DayMonthFormatter.format(zoned)
}

fun formatAxisDate(dateIso: String): String = runCatching {
    AxisDateFormatter.format(LocalDate.parse(dateIso))
}.getOrDefault(dateIso.takeLast(5))

fun formatFullDate(dateIso: String): String = runCatching {
    FullDateFormatter.format(LocalDate.parse(dateIso))
}.getOrDefault(dateIso)

fun formatTry(amount: Double): String {
    if (!amount.isFinite()) return "0 ₺"
    val roundedCents = (amount * 100.0).roundToLong()
    if (roundedCents == 0L) return "0 ₺"
    val formatted = if (roundedCents % 100L == 0L) {
        synchronized(IntegerFormatter) {
            IntegerFormatter.format(roundedCents / 100L)
        }
    } else {
        synchronized(TryDecimalFormatter) {
            TryDecimalFormatter.format(roundedCents / 100.0)
        }
    }
    return "$formatted ₺"
}
