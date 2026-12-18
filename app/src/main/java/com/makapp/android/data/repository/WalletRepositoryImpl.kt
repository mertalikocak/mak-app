package com.makapp.android.data.repository

import com.makapp.android.core.data.SettingsRepository
import com.makapp.android.core.data.WalletRepository
import com.makapp.android.core.model.AppSettings
import com.makapp.android.core.model.SyncResult
import com.makapp.android.core.model.WalletDashboardState
import com.makapp.android.core.model.WalletSyncStatus
import com.makapp.android.data.remote.HaneFirestoreClient
import com.makapp.android.data.remote.HaneVaultSnapshot
import com.makapp.android.data.remote.VaultFetchResult
import com.makapp.android.data.remote.VaultWriteResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

class WalletRepositoryImpl(
    private val settingsRepository: SettingsRepository,
    private val firestoreClient: HaneFirestoreClient,
    private val clock: Clock = Clock.systemDefaultZone(),
) : WalletRepository {

    private val syncMutex = Mutex()
    private val selectedMonthFlow = MutableStateFlow(WalletCalculator.currentMonthKey(clock))
    private val cachedVaultFlow = MutableStateFlow<HaneVaultSnapshot?>(null)
    private val demoVaultFlow = MutableStateFlow(createInitialDemoVault())
    private val isRefreshingFlow = MutableStateFlow(false)
    private val isMutatingFlow = MutableStateFlow(false)
    private val lastSyncedAtFlow = MutableStateFlow<Long?>(null)
    private val errorMessageFlow = MutableStateFlow<String?>(null)

    @Volatile
    private var lastAutoSyncKey: String? = null

    override fun observeWallet(): Flow<WalletDashboardState> {
        val statusFlow = combine(
            isRefreshingFlow,
            isMutatingFlow,
            lastSyncedAtFlow,
            errorMessageFlow,
        ) { isRefreshing, isMutating, lastSyncedAt, errorMessage ->
            StatusSnapshot(
                isRefreshing = isRefreshing,
                isMutating = isMutating,
                lastSyncedAt = lastSyncedAt,
                errorMessage = errorMessage,
            )
        }

        return combine(
            settingsRepository.observeSettings(),
            selectedMonthFlow,
            cachedVaultFlow,
            demoVaultFlow,
            statusFlow,
        ) { settings, monthKey, cachedVault, demoVault, status ->
            val configured = isFirebaseConfigured(settings)
            val vault = if (configured) cachedVault ?: EMPTY_VAULT else demoVault
            val syncStatus = when {
                !configured -> WalletSyncStatus.DEMO
                status.isRefreshing -> WalletSyncStatus.SYNCING
                status.errorMessage != null -> WalletSyncStatus.ERROR
                else -> WalletSyncStatus.SYNCED
            }

            WalletCalculator.calculateDashboardState(
                vault = vault,
                monthKey = monthKey,
                syncStatus = syncStatus,
                isDemoMode = !configured,
                isRefreshing = status.isRefreshing,
                isMutating = status.isMutating,
                lastSyncedAtEpochMs = if (configured) status.lastSyncedAt else null,
                errorMessage = if (configured) status.errorMessage else null,
                today = LocalDate.now(clock),
            )
        }.onStart {
            val settings = settingsRepository.getSettings()
            if (isFirebaseConfigured(settings)) {
                val credKey = "${settings.firebaseProjectId.trim()}|${settings.firebaseApiKey.trim()}"
                if (cachedVaultFlow.value == null && lastAutoSyncKey != credKey) {
                    lastAutoSyncKey = credKey
                    refresh()
                }
            } else {
                lastAutoSyncKey = null
            }
        }
    }

    override suspend fun getWidgetSnapshot(): WalletDashboardState {
        val settings = settingsRepository.getSettings()
        if (isFirebaseConfigured(settings) && cachedVaultFlow.value == null) {
            refresh()
        }
        return observeWallet().first()
    }

    override suspend fun selectMonth(monthKey: String) {
        val clean = monthKey.trim()
        if (clean.isNotEmpty()) {
            selectedMonthFlow.value = clean
        }
    }

    override suspend fun refresh(): SyncResult = syncMutex.withLock {
        val settings = settingsRepository.getSettings()
        if (!isFirebaseConfigured(settings)) {
            cachedVaultFlow.value = null
            errorMessageFlow.value = null
            lastAutoSyncKey = null
            return@withLock SyncResult.Success
        }

        val credKey = "${settings.firebaseProjectId.trim()}|${settings.firebaseApiKey.trim()}"
        lastAutoSyncKey = credKey
        isRefreshingFlow.value = true
        try {
            when (val result = firestoreClient.fetchVault(settings.firebaseProjectId, settings.firebaseApiKey)) {
                is VaultFetchResult.Success -> {
                    cachedVaultFlow.value = result.vault
                    lastSyncedAtFlow.value = clock.millis()
                    errorMessageFlow.value = null
                    SyncResult.Success
                }
                is VaultFetchResult.Error -> {
                    errorMessageFlow.value = result.message
                    SyncResult.Error(result.message)
                }
            }
        } finally {
            isRefreshingFlow.value = false
        }
    }

    override suspend fun addMertExpense(
        monthKey: String,
        description: String,
        amount: Double,
    ): SyncResult = mutateMonthEntry(
        monthKey = monthKey,
        description = description,
        amount = amount,
        isIncome = false,
    )

    override suspend fun addMertIncome(
        monthKey: String,
        description: String,
        amount: Double,
    ): SyncResult = mutateMonthEntry(
        monthKey = monthKey,
        description = description,
        amount = amount,
        isIncome = true,
    )

    override suspend fun markInstallmentPaid(installmentId: String): SyncResult {
        val cleanId = installmentId.trim()
        if (cleanId.isBlank()) {
            return SyncResult.Error("Taksit seçimi geçersiz.")
        }

        return syncMutex.withLock {
            isMutatingFlow.value = true
            try {
                val settings = settingsRepository.getSettings()
                if (!isFirebaseConfigured(settings)) {
                    val currentDemo = demoVaultFlow.value
                    val rawInstallments = currentDemo.veriler[HaneFirestoreClient.KEY_INSTALLMENTS]
                        ?: return@withLock SyncResult.Error("Demo taksit listesi bulunamadı.")
                    return@withLock when (
                        val mutated = firestoreClient.applyInstallmentPaidMutation(
                            existingInstallmentsJson = rawInstallments,
                            installmentId = cleanId,
                            timestampIso = clock.instant().toString(),
                        )
                    ) {
                        is HaneFirestoreClient.MutationResult.Success -> {
                            val updatedVeriler = currentDemo.veriler.toMutableMap().apply {
                                put(HaneFirestoreClient.KEY_INSTALLMENTS, mutated.serializedJson)
                            }
                            demoVaultFlow.value = currentDemo.copy(veriler = updatedVeriler)
                            SyncResult.Success
                        }
                        is HaneFirestoreClient.MutationResult.Error -> SyncResult.Error(mutated.message)
                    }
                }

                when (
                    val result = firestoreClient.markInstallmentPaid(
                        projectId = settings.firebaseProjectId,
                        apiKey = settings.firebaseApiKey,
                        installmentId = cleanId,
                    )
                ) {
                    is VaultWriteResult.Success -> {
                        cachedVaultFlow.value = result.updatedVault
                        lastSyncedAtFlow.value = clock.millis()
                        errorMessageFlow.value = null
                        SyncResult.Success
                    }
                    is VaultWriteResult.Error -> {
                        errorMessageFlow.value = result.message
                        SyncResult.Error(result.message)
                    }
                }
            } finally {
                isMutatingFlow.value = false
            }
        }
    }

    private suspend fun mutateMonthEntry(
        monthKey: String,
        description: String,
        amount: Double,
        isIncome: Boolean,
    ): SyncResult {
        val cleanMonth = monthKey.trim()
        val cleanDesc = description.trim()
        if (cleanDesc.isBlank()) {
            return SyncResult.Error("Açıklama boş olamaz.")
        }
        if (!amount.isFinite() || amount <= 0.0) {
            return SyncResult.Error("Tutar sıfırdan büyük olmalıdır.")
        }

        return syncMutex.withLock {
            isMutatingFlow.value = true
            try {
                val settings = settingsRepository.getSettings()
                if (!isFirebaseConfigured(settings)) {
                    val currentDemo = demoVaultFlow.value
                    val verilerKey = "${HaneFirestoreClient.MONTH_KEY_PREFIX}$cleanMonth"
                    val entryId = "demo_${if (isIncome) "inc" else "exp"}_${UUID.randomUUID().toString().take(8)}"
                    return@withLock when (
                        val mutated = firestoreClient.applyMertEntryMutation(
                            existingMonthJson = currentDemo.veriler[verilerKey],
                            entryId = entryId,
                            description = cleanDesc,
                            amount = amount,
                            isIncome = isIncome,
                        )
                    ) {
                        is HaneFirestoreClient.MutationResult.Success -> {
                            val updatedVeriler = currentDemo.veriler.toMutableMap().apply {
                                put(verilerKey, mutated.serializedJson)
                            }
                            demoVaultFlow.value = currentDemo.copy(veriler = updatedVeriler)
                            SyncResult.Success
                        }
                        is HaneFirestoreClient.MutationResult.Error -> SyncResult.Error(mutated.message)
                    }
                }

                val result = if (isIncome) {
                    firestoreClient.addMertIncome(
                        projectId = settings.firebaseProjectId,
                        apiKey = settings.firebaseApiKey,
                        monthKey = cleanMonth,
                        description = cleanDesc,
                        amount = amount,
                    )
                } else {
                    firestoreClient.addMertExpense(
                        projectId = settings.firebaseProjectId,
                        apiKey = settings.firebaseApiKey,
                        monthKey = cleanMonth,
                        description = cleanDesc,
                        amount = amount,
                    )
                }

                when (result) {
                    is VaultWriteResult.Success -> {
                        cachedVaultFlow.value = result.updatedVault
                        lastSyncedAtFlow.value = clock.millis()
                        errorMessageFlow.value = null
                        SyncResult.Success
                    }
                    is VaultWriteResult.Error -> {
                        errorMessageFlow.value = result.message
                        SyncResult.Error(result.message)
                    }
                }
            } finally {
                isMutatingFlow.value = false
            }
        }
    }

    private fun isFirebaseConfigured(settings: AppSettings): Boolean =
        settings.firebaseProjectId.isNotBlank() && settings.firebaseApiKey.isNotBlank()

    private fun createInitialDemoVault(): HaneVaultSnapshot {
        val currentMonth = WalletCalculator.currentMonthKey(clock)
        val prevMonth = WalletCalculator.shiftMonthKey(currentMonth, -1L, clock)

        val currentMonthJson = """
            {
              "krediKartlari": [
                {
                  "id": "demo_card_garanti",
                  "ad": "Garanti Bonus",
                  "toplamEkstre": 24800,
                  "kimeAit": "ortak",
                  "odenenKisi": "mert",
                  "bireyselKalemler": [
                    { "id": "b1", "kullaniciId": "mert", "aciklama": "Ekipman aksesuar", "tutar": 3200 },
                    { "id": "b2", "kullaniciId": "havsa", "aciklama": "Kişisel alışveriş", "tutar": 2600 }
                  ]
                },
                {
                  "id": "demo_card_enpara",
                  "ad": "Enpara Şahsi",
                  "toplamEkstre": 6450,
                  "kimeAit": "mert",
                  "odenenKisi": "mert",
                  "bireyselKalemler": []
                }
              ],
              "bireyselAyriHarcamalar": [
                { "id": "demo_exp_1", "kullaniciId": "mert", "aciklama": "Stüdyo internet & bulut", "tutar": 1450 },
                { "id": "demo_exp_2", "kullaniciId": "mert", "aciklama": "Kahve & dışarı yemek", "tutar": 2300 }
              ],
              "bireyselGelirKalemleri": [
                { "id": "demo_inc_1", "kullaniciId": "mert", "aciklama": "Aylık maaş", "tutar": 48500 },
                { "id": "demo_inc_2", "kullaniciId": "mert", "aciklama": "Sponsorluk ödemesi", "tutar": 12000 }
              ],
              "transferler": []
            }
        """.trimIndent()

        val prevMonthJson = """
            {
              "krediKartlari": [
                {
                  "id": "demo_card_garanti",
                  "ad": "Garanti Bonus",
                  "toplamEkstre": 19600,
                  "kimeAit": "ortak",
                  "odenenKisi": "mert",
                  "bireyselKalemler": [
                    { "id": "pb1", "kullaniciId": "mert", "aciklama": "Yazılım aboneliği", "tutar": 1600 }
                  ]
                },
                {
                  "id": "demo_card_enpara",
                  "ad": "Enpara Şahsi",
                  "toplamEkstre": 5200,
                  "kimeAit": "mert",
                  "odenenKisi": "mert",
                  "bireyselKalemler": []
                }
              ],
              "bireyselAyriHarcamalar": [
                { "id": "demo_p_exp_1", "kullaniciId": "mert", "aciklama": "Ulaşım & yakıt", "tutar": 3100 }
              ],
              "bireyselGelirKalemleri": [
                { "id": "demo_p_inc_1", "kullaniciId": "mert", "aciklama": "Aylık maaş", "tutar": 48500 }
              ],
              "transferler": [
                { "id": "pt1", "gonderen": "havsa", "alan": "mert", "tutar": 9000 }
              ]
            }
        """.trimIndent()

        val demoCardsJson = """
            [
              {
                "id": "demo_card_garanti",
                "ad": "Garanti Bonus",
                "banka": "Garanti BBVA",
                "ekstreGunu": 15,
                "sonOdemeGunu": 25,
                "kartSahibi": "ortak",
                "aktif": true
              },
              {
                "id": "demo_card_enpara",
                "ad": "Enpara Şahsi",
                "banka": "QNB Enpara",
                "ekstreGunu": 8,
                "sonOdemeGunu": 18,
                "kartSahibi": "mert",
                "aktif": true
              }
            ]
        """.trimIndent()

        val demoInstallmentsJson = """
            [
              {
                "id": "demo_taksit_1",
                "kartId": "demo_card_garanti",
                "urunAdi": "Sony A7C II Lens",
                "toplamTutar": 36000,
                "toplamTaksit": 6,
                "odenenTaksit": 2,
                "aylikTutar": 6000,
                "sahip": "mert"
              },
              {
                "id": "demo_taksit_2",
                "kartId": "demo_card_garanti",
                "urunAdi": "Dyson V15 Süpürge",
                "toplamTutar": 28000,
                "toplamTaksit": 4,
                "odenenTaksit": 1,
                "aylikTutar": 7000,
                "sahip": "ortak"
              }
            ]
        """.trimIndent()

        return HaneVaultSnapshot(
            veriler = mapOf(
                "${HaneFirestoreClient.MONTH_KEY_PREFIX}$currentMonth" to currentMonthJson,
                "${HaneFirestoreClient.MONTH_KEY_PREFIX}$prevMonth" to prevMonthJson,
                HaneFirestoreClient.KEY_INSTALLMENT_CARDS to demoCardsJson,
                HaneFirestoreClient.KEY_INSTALLMENTS to demoInstallmentsJson,
            ),
            updatedBy = "demo",
        )
    }

    private data class StatusSnapshot(
        val isRefreshing: Boolean,
        val isMutating: Boolean,
        val lastSyncedAt: Long?,
        val errorMessage: String?,
    )

    companion object {
        private val EMPTY_VAULT = HaneVaultSnapshot(veriler = emptyMap())
    }
}
