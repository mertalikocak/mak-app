package com.makapp.android.data.repository

import com.makapp.android.core.model.WalletCardSummary
import com.makapp.android.core.model.WalletDashboardState
import com.makapp.android.core.model.WalletEntryItem
import com.makapp.android.core.model.WalletInstallmentItem
import com.makapp.android.core.model.WalletSyncStatus
import com.makapp.android.data.remote.HaneFirestoreClient
import com.makapp.android.data.remote.HaneVaultSnapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

object WalletCalculator {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val turkishMonthNames = arrayOf(
        "Ocak",
        "Şubat",
        "Mart",
        "Nisan",
        "Mayıs",
        "Haziran",
        "Temmuz",
        "Ağustos",
        "Eylül",
        "Ekim",
        "Kasım",
        "Aralık",
    )

    private val turkishDecimalSymbols = DecimalFormatSymbols(Locale("tr", "TR"))

    @Serializable
    data class HaneIndividualLine(
        val id: String = "",
        val kullaniciId: String = "",
        val aciklama: String = "",
        val tutar: Double = 0.0,
    )

    @Serializable
    data class HaneCreditCard(
        val id: String = "",
        val ad: String = "",
        val toplamEkstre: Double = 0.0,
        val bireyselKalemler: List<HaneIndividualLine> = emptyList(),
        val tumGiderToplamlarindaHaric: Boolean? = null,
        val odenenKisi: String? = null,
        val kayitTipi: String? = null,
        val kimeAit: String? = null,
    )

    @Serializable
    data class HaneTransfer(
        val id: String = "",
        val gonderen: String = "",
        val alan: String = "",
        val tutar: Double = 0.0,
        val tarih: String? = null,
        val aciklama: String? = null,
    )

    @Serializable
    data class HaneMonthData(
        val krediKartlari: List<HaneCreditCard> = emptyList(),
        val bireyselAyriHarcamalar: List<HaneIndividualLine> = emptyList(),
        val direktBireyselHarcamalar: List<HaneIndividualLine>? = null,
        val bireyselGelirKalemleri: List<HaneIndividualLine> = emptyList(),
        val transferler: List<HaneTransfer> = emptyList(),
    ) {
        fun effectiveIndividualExpenses(): List<HaneIndividualLine> =
            bireyselAyriHarcamalar.ifEmpty { direktBireyselHarcamalar.orEmpty() }
    }

    @Serializable
    data class HaneTaksitCard(
        val id: String = "",
        val ad: String = "",
        val banka: String? = null,
        val ekstreGunu: Int = 1,
        val sonOdemeGunu: Int? = null,
        val kartSahibi: String = "ortak",
        val kartLimiti: Double? = null,
        val aktif: Boolean? = null,
    )

    @Serializable
    data class HaneTaksitItem(
        val id: String = "",
        val kartId: String = "",
        val urunAdi: String = "",
        val toplamTutar: Double = 0.0,
        val toplamTaksit: Int = 1,
        val odenenTaksit: Int = 0,
        val aylikTutar: Double = 0.0,
        val sahip: String = "ortak",
    )

    data class CardShareResult(
        val mertShare: Double,
        val totalStatement: Double,
        val scopeLabel: String,
        val includedForMert: Boolean,
    )

    data class DueSchedule(
        val statementDay: Int,
        val dueDay: Int,
        val daysUntilDue: Int,
    )

    fun currentMonthKey(clock: Clock = Clock.systemDefaultZone()): String {
        val ym = YearMonth.now(clock)
        return "%04d-%02d".format(Locale.US, ym.year, ym.monthValue)
    }

    fun shiftMonthKey(monthKey: String, deltaMonths: Long, clock: Clock = Clock.systemDefaultZone()): String {
        val ym = parseYearMonth(monthKey) ?: YearMonth.now(clock)
        val shifted = ym.plusMonths(deltaMonths)
        return "%04d-%02d".format(Locale.US, shifted.year, shifted.monthValue)
    }

    fun formatMonthLabel(monthKey: String, clock: Clock = Clock.systemDefaultZone()): String {
        val ym = parseYearMonth(monthKey) ?: YearMonth.now(clock)
        val name = turkishMonthNames[ym.monthValue - 1]
        return "$name ${ym.year}"
    }

    fun parseMonthData(rawJson: String?): HaneMonthData {
        if (rawJson.isNullOrBlank()) return HaneMonthData()
        return runCatching {
            json.decodeFromString<HaneMonthData>(rawJson)
        }.getOrDefault(HaneMonthData())
    }

    fun parseTaksitCards(rawJson: String?): List<HaneTaksitCard> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<HaneTaksitCard>>(rawJson)
        }.getOrDefault(emptyList())
    }

    fun parseTaksitItems(rawJson: String?): List<HaneTaksitItem> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<HaneTaksitItem>>(rawJson)
        }.getOrDefault(emptyList())
    }

    fun calculateDashboardState(
        vault: HaneVaultSnapshot,
        monthKey: String,
        syncStatus: WalletSyncStatus,
        isDemoMode: Boolean,
        isRefreshing: Boolean = false,
        isMutating: Boolean = false,
        lastSyncedAtEpochMs: Long? = null,
        errorMessage: String? = null,
        today: LocalDate = LocalDate.now(),
    ): WalletDashboardState {
        val monthData = parseMonthData(vault.veriler["${HaneFirestoreClient.MONTH_KEY_PREFIX}$monthKey"])
        val taksitCards = parseTaksitCards(vault.veriler[HaneFirestoreClient.KEY_INSTALLMENT_CARDS])
        val taksitItems = parseTaksitItems(vault.veriler[HaneFirestoreClient.KEY_INSTALLMENTS])

        return calculateFromParsed(
            monthKey = monthKey,
            monthData = monthData,
            taksitCards = taksitCards,
            taksitItems = taksitItems,
            syncStatus = syncStatus,
            isDemoMode = isDemoMode,
            isRefreshing = isRefreshing,
            isMutating = isMutating,
            lastSyncedAtEpochMs = lastSyncedAtEpochMs,
            errorMessage = errorMessage,
            today = today,
        )
    }

    fun calculateFromParsed(
        monthKey: String,
        monthData: HaneMonthData,
        taksitCards: List<HaneTaksitCard>,
        taksitItems: List<HaneTaksitItem>,
        syncStatus: WalletSyncStatus = WalletSyncStatus.SYNCED,
        isDemoMode: Boolean = false,
        isRefreshing: Boolean = false,
        isMutating: Boolean = false,
        lastSyncedAtEpochMs: Long? = null,
        errorMessage: String? = null,
        today: LocalDate = LocalDate.now(),
    ): WalletDashboardState {
        val includedCards = monthData.krediKartlari.filter { it.tumGiderToplamlarindaHaric != true }
        val activeTaksitCards = taksitCards.filter { it.aktif != false }

        val matchedTaksitCardIds = HashSet<String>()
        val cardSummaries = mutableListOf<WalletCardSummary>()
        var mertCardShare = 0.0

        for (card in includedCards) {
            val share = calculateCardShareForMert(card)
            val matchedTaksitCard = findMatchingTaksitCard(card, activeTaksitCards)
            if (matchedTaksitCard != null) {
                matchedTaksitCardIds += matchedTaksitCard.id
            }
            if (!share.includedForMert) continue

            mertCardShare += share.mertShare
            val schedule = matchedTaksitCard?.let { calculateDueSchedule(it, today) }
            cardSummaries += WalletCardSummary(
                id = card.id,
                name = card.ad.ifBlank { matchedTaksitCard?.ad ?: "Kart" },
                scopeLabel = share.scopeLabel,
                mertShare = share.mertShare,
                totalStatement = share.totalStatement,
                statementDay = schedule?.statementDay,
                dueDay = schedule?.dueDay,
                daysUntilDue = schedule?.daysUntilDue,
            )
        }

        // Include active Mert/Ortak cards from hane_taksit_kartlari that have no statement entry yet this month
        for (taksitCard in activeTaksitCards) {
            if (taksitCard.id in matchedTaksitCardIds) continue
            val owner = taksitCard.kartSahibi.lowercase(Locale.ROOT).trim()
            if (owner == "havsa") continue
            val scopeLabel = if (owner == "mert") "Şahsi" else "Ortak (%50)"
            val schedule = calculateDueSchedule(taksitCard, today)
            cardSummaries += WalletCardSummary(
                id = taksitCard.id,
                name = taksitCard.ad.ifBlank { "Kart" },
                scopeLabel = scopeLabel,
                mertShare = 0.0,
                totalStatement = 0.0,
                statementDay = schedule.statementDay,
                dueDay = schedule.dueDay,
                daysUntilDue = schedule.daysUntilDue,
            )
        }

        val mertIncome = monthData.bireyselGelirKalemleri
            .filter { it.kullaniciId.equals("mert", ignoreCase = true) }
            .sumOf { max(0.0, it.tutar) }

        val mertIndividualExpensesList = monthData.effectiveIndividualExpenses()
            .filter { it.kullaniciId.equals("mert", ignoreCase = true) }
        val mertIndividualExpense = mertIndividualExpensesList.sumOf { max(0.0, it.tutar) }

        val mertExpense = mertCardShare + mertIndividualExpense
        val mertNetBalance = mertIncome - mertExpense

        val settlementSummary = calculateSettlementSummary(
            includedCards = includedCards,
            transfers = monthData.transferler,
        )

        val installments = calculateInstallmentsForMert(
            taksitCards = taksitCards,
            taksitItems = taksitItems,
        )
        val monthlyInstallmentLoad = installments.sumOf { it.monthlyMertShare }
        val totalRemainingInstallmentDebt = installments.sumOf { it.remainingMertShare }

        val recentEntries = buildRecentMertEntries(monthData)

        return WalletDashboardState(
            monthKey = monthKey,
            monthLabel = formatMonthLabel(monthKey),
            mertIncome = mertIncome,
            mertExpense = mertExpense,
            mertNetBalance = mertNetBalance,
            mertCardShare = mertCardShare,
            mertIndividualExpense = mertIndividualExpense,
            monthlyInstallmentLoad = monthlyInstallmentLoad,
            totalRemainingInstallmentDebt = totalRemainingInstallmentDebt,
            settlementSummary = settlementSummary,
            cards = cardSummaries,
            installments = installments,
            recentEntries = recentEntries,
            syncStatus = syncStatus,
            isDemoMode = isDemoMode,
            isRefreshing = isRefreshing,
            isMutating = isMutating,
            lastSyncedAtEpochMs = lastSyncedAtEpochMs,
            errorMessage = errorMessage,
        )
    }

    fun calculateCardShareForMert(card: HaneCreditCard): CardShareResult {
        val total = max(0.0, card.toplamEkstre)
        val owner = card.kimeAit?.lowercase(Locale.ROOT)?.trim().orEmpty().ifBlank { "ortak" }

        return when (owner) {
            "havsa" -> CardShareResult(
                mertShare = 0.0,
                totalStatement = total,
                scopeLabel = "Havsa",
                includedForMert = false,
            )
            "mert" -> CardShareResult(
                mertShare = total,
                totalStatement = total,
                scopeLabel = "Şahsi",
                includedForMert = true,
            )
            else -> {
                val mertBireysel = card.bireyselKalemler
                    .filter { it.kullaniciId.equals("mert", ignoreCase = true) }
                    .sumOf { max(0.0, it.tutar) }
                val havsaBireysel = card.bireyselKalemler
                    .filter { it.kullaniciId.equals("havsa", ignoreCase = true) }
                    .sumOf { max(0.0, it.tutar) }
                val ortakTaban = max(0.0, total - mertBireysel - havsaBireysel)
                CardShareResult(
                    mertShare = mertBireysel + ortakTaban / 2.0,
                    totalStatement = total,
                    scopeLabel = "Ortak (%50)",
                    includedForMert = true,
                )
            }
        }
    }

    fun calculateInstallmentsForMert(
        taksitCards: List<HaneTaksitCard>,
        taksitItems: List<HaneTaksitItem>,
    ): List<WalletInstallmentItem> {
        val cardsById = taksitCards.associateBy { it.id }
        return taksitItems.mapNotNull { item ->
            val card = cardsById[item.kartId]
            if (card != null && card.aktif == false) return@mapNotNull null

            val owner = item.sahip.lowercase(Locale.ROOT).trim()
            if (owner == "havsa") return@mapNotNull null

            val totalCount = max(0, item.toplamTaksit)
            val paidCount = max(0, item.odenenTaksit)
            if (paidCount >= totalCount) return@mapNotNull null

            val (factor, ownerLabel) = if (owner == "ortak") {
                0.5 to "Ortak (%50)"
            } else {
                1.0 to "Şahsi"
            }

            val monthlyBase = when {
                item.aylikTutar > 0.0 -> item.aylikTutar
                totalCount > 0 -> max(0.0, item.toplamTutar) / totalCount
                else -> 0.0
            }
            val remainingCount = max(0, totalCount - paidCount)

            WalletInstallmentItem(
                id = item.id,
                cardId = item.kartId,
                cardName = card?.ad?.ifBlank { null } ?: "Kart",
                productName = item.urunAdi.ifBlank { "Taksit" },
                totalAmount = max(0.0, item.toplamTutar),
                totalInstallments = totalCount,
                paidInstallments = paidCount,
                monthlyMertShare = monthlyBase * factor,
                remainingMertShare = remainingCount * monthlyBase * factor,
                ownerLabel = ownerLabel,
            )
        }
    }

    fun calculateSettlementSummary(
        includedCards: List<HaneCreditCard>,
        transfers: List<HaneTransfer>,
    ): String? {
        if (includedCards.isEmpty() && transfers.isEmpty()) return null

        var mertPaid = 0.0
        var mertShouldPay = 0.0

        for (card in includedCards) {
            val share = calculateCardShareForMert(card)
            mertShouldPay += share.mertShare

            val payer = card.odenenKisi?.lowercase(Locale.ROOT)?.trim()?.takeIf { it.isNotEmpty() }
                ?: when {
                    card.ad.lowercase(Locale.ROOT).contains("havsa") -> "havsa"
                    card.ad.lowercase(Locale.ROOT).contains("mert") -> "mert"
                    else -> "mert"
                }

            if (payer == "mert") {
                mertPaid += share.totalStatement
            }
        }

        val mertNet = mertPaid - mertShouldPay

        var havsaToMert = 0.0
        var mertToHavsa = 0.0
        for (transfer in transfers) {
            val amt = max(0.0, transfer.tutar)
            val from = transfer.gonderen.lowercase(Locale.ROOT).trim()
            val to = transfer.alan.lowercase(Locale.ROOT).trim()
            if (from == "havsa" && to == "mert") {
                havsaToMert += amt
            } else if (from == "mert" && to == "havsa") {
                mertToHavsa += amt
            }
        }

        val remainingMertNet = mertNet - havsaToMert + mertToHavsa
        val roundedAmount = kotlin.math.round(abs(remainingMertNet) * 100.0) / 100.0
        if (roundedAmount < 0.5) return null

        val formatted = formatCompactTl(roundedAmount)
        return if (remainingMertNet > 0) {
            "Havsa'dan $formatted TL alacak"
        } else {
            "Havsa'ya $formatted TL borç"
        }
    }

    fun calculateDueSchedule(card: HaneTaksitCard, today: LocalDate = LocalDate.now()): DueSchedule {
        val statementDay = card.ekstreGunu.coerceIn(1, 31)
        val explicitDue = card.sonOdemeGunu?.coerceIn(1, 31)

        val currentYm = YearMonth.from(today)
        val dueDate: LocalDate
        val resolvedDueDay: Int

        if (explicitDue != null) {
            val monthOffset = if (explicitDue < statementDay) 1L else 0L
            val candidateYm = currentYm.plusMonths(monthOffset)
            val candidateDate = candidateYm.atDay(explicitDue.coerceAtMost(candidateYm.lengthOfMonth()))
            dueDate = if (!today.isAfter(candidateDate)) {
                candidateDate
            } else {
                val nextYm = candidateYm.plusMonths(1)
                nextYm.atDay(explicitDue.coerceAtMost(nextYm.lengthOfMonth()))
            }
            resolvedDueDay = explicitDue
        } else {
            val thisStatement = currentYm.atDay(statementDay.coerceAtMost(currentYm.lengthOfMonth()))
            val thisDue = thisStatement.plusDays(10)
            dueDate = if (!today.isAfter(thisDue)) {
                thisDue
            } else {
                val nextYm = currentYm.plusMonths(1)
                val nextStatement = nextYm.atDay(statementDay.coerceAtMost(nextYm.lengthOfMonth()))
                nextStatement.plusDays(10)
            }
            resolvedDueDay = dueDate.dayOfMonth
        }

        val daysUntil = ChronoUnit.DAYS.between(today, dueDate).toInt().coerceAtLeast(0)
        return DueSchedule(
            statementDay = statementDay,
            dueDay = resolvedDueDay,
            daysUntilDue = daysUntil,
        )
    }

    private fun buildRecentMertEntries(monthData: HaneMonthData): List<WalletEntryItem> {
        val incomes = monthData.bireyselGelirKalemleri
            .filter { it.kullaniciId.equals("mert", ignoreCase = true) }
            .reversed()
            .map {
                WalletEntryItem(
                    id = it.id,
                    description = it.aciklama.ifBlank { "Gelir" },
                    amount = max(0.0, it.tutar),
                    isIncome = true,
                )
            }

        val expenses = monthData.effectiveIndividualExpenses()
            .filter { it.kullaniciId.equals("mert", ignoreCase = true) }
            .reversed()
            .map {
                WalletEntryItem(
                    id = it.id,
                    description = it.aciklama.ifBlank { "Harcama" },
                    amount = max(0.0, it.tutar),
                    isIncome = false,
                )
            }

        // Interleave with newest entries first; incomes followed by expenses when equal order
        return expenses + incomes
    }

    private fun findMatchingTaksitCard(
        monthCard: HaneCreditCard,
        activeTaksitCards: List<HaneTaksitCard>,
    ): HaneTaksitCard? {
        val normalizedName = monthCard.ad.trim().lowercase(Locale.ROOT)
        return activeTaksitCards.firstOrNull { tc ->
            tc.id == monthCard.id || monthCard.id == "kart-sync-${tc.id}"
        } ?: activeTaksitCards.firstOrNull { tc ->
            val tcName = tc.ad.trim().lowercase(Locale.ROOT)
            tcName.isNotEmpty() && (
                normalizedName == tcName ||
                    normalizedName == "$tcName (taksitler)"
                )
        }
    }

    private fun parseYearMonth(monthKey: String): YearMonth? {
        val parts = monthKey.trim().split("-")
        if (parts.size != 2) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        if (month !in 1..12) return null
        return runCatching { YearMonth.of(year, month) }.getOrNull()
    }

    private fun formatCompactTl(amount: Double): String {
        val rounded = amount.roundToLong()
        return if (abs(amount - rounded) < 0.01) {
            DecimalFormat("#,##0", turkishDecimalSymbols).format(rounded)
        } else {
            DecimalFormat("#,##0.##", turkishDecimalSymbols).format(amount)
        }
    }
}
