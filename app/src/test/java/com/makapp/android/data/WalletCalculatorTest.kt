package com.makapp.android.data

import com.makapp.android.core.model.WalletSyncStatus
import com.makapp.android.data.remote.HaneFirestoreClient
import com.makapp.android.data.remote.VaultFetchResult
import com.makapp.android.data.remote.VaultWriteResult
import com.makapp.android.data.repository.WalletCalculator
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WalletCalculatorTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `ortak card splits remainder 50-50 after subtracting individual mert and havsa items`() {
        val card = WalletCalculator.HaneCreditCard(
            id = "c1",
            ad = "Garanti Bonus",
            toplamEkstre = 10_000.0,
            kimeAit = "ortak",
            bireyselKalemler = listOf(
                WalletCalculator.HaneIndividualLine(id = "i1", kullaniciId = "mert", aciklama = "Lens", tutar = 2_000.0),
                WalletCalculator.HaneIndividualLine(id = "i2", kullaniciId = "havsa", aciklama = "Kıyafet", tutar = 1_000.0),
            ),
        )

        val result = WalletCalculator.calculateCardShareForMert(card)
        // ortakTaban = 10000 - 2000 - 1000 = 7000 -> mertShare = 2000 + 3500 = 5500
        assertTrue(result.includedForMert)
        assertEquals("Ortak (%50)", result.scopeLabel)
        assertEquals(5_500.0, result.mertShare, 0.001)
        assertEquals(10_000.0, result.totalStatement, 0.001)
    }

    @Test
    fun `ortak card with individual items exceeding statement clamps ortakTaban to zero`() {
        val card = WalletCalculator.HaneCreditCard(
            id = "c_over",
            ad = "Ortak Kart",
            toplamEkstre = 3_000.0,
            kimeAit = null, // null defaults to ortak
            bireyselKalemler = listOf(
                WalletCalculator.HaneIndividualLine(id = "i1", kullaniciId = "mert", tutar = 2_500.0),
                WalletCalculator.HaneIndividualLine(id = "i2", kullaniciId = "havsa", tutar = 1_500.0),
            ),
        )

        val result = WalletCalculator.calculateCardShareForMert(card)
        assertEquals("Ortak (%50)", result.scopeLabel)
        assertEquals(2_500.0, result.mertShare, 0.001)
    }

    @Test
    fun `mert and havsa personal cards and tumGiderToplamlarindaHaric filter correctly`() {
        val monthJson = """
            {
              "krediKartlari": [
                {
                  "id": "card_mert",
                  "ad": "Enpara Şahsi",
                  "toplamEkstre": 4200,
                  "kimeAit": "mert",
                  "odenenKisi": "mert",
                  "bireyselKalemler": []
                },
                {
                  "id": "card_havsa",
                  "ad": "Havsa Kart",
                  "toplamEkstre": 7500,
                  "kimeAit": "havsa",
                  "odenenKisi": "havsa",
                  "bireyselKalemler": []
                },
                {
                  "id": "card_excluded",
                  "ad": "Harici Kart",
                  "toplamEkstre": 9900,
                  "kimeAit": "ortak",
                  "tumGiderToplamlarindaHaric": true,
                  "bireyselKalemler": []
                }
              ],
              "bireyselAyriHarcamalar": [
                { "id": "e1", "kullaniciId": "mert", "aciklama": "İnternet", "tutar": 800 },
                { "id": "e2", "kullaniciId": "havsa", "aciklama": "Kuaför", "tutar": 1200 }
              ],
              "bireyselGelirKalemleri": [
                { "id": "g1", "kullaniciId": "mert", "aciklama": "Maaş", "tutar": 50000 },
                { "id": "g2", "kullaniciId": "havsa", "aciklama": "Maaş", "tutar": 40000 }
              ],
              "transferler": []
            }
        """.trimIndent()

        val monthData = WalletCalculator.parseMonthData(monthJson)
        val state = WalletCalculator.calculateFromParsed(
            monthKey = "2026-12",
            monthData = monthData,
            taksitCards = emptyList(),
            taksitItems = emptyList(),
            syncStatus = WalletSyncStatus.SYNCED,
            today = LocalDate.of(2026, 12, 18),
        )

        assertEquals("Aralık 2026", state.monthLabel)
        assertEquals(1, state.cards.size)
        assertEquals("card_mert", state.cards[0].id)
        assertEquals("Şahsi", state.cards[0].scopeLabel)
        assertEquals(4_200.0, state.mertCardShare, 0.001)
        assertEquals(800.0, state.mertIndividualExpense, 0.001)
        assertEquals(5_000.0, state.mertExpense, 0.001)
        assertEquals(50_000.0, state.mertIncome, 0.001)
        assertEquals(45_000.0, state.mertNetBalance, 0.001)
        assertNull(state.settlementSummary)
        assertEquals(2, state.recentEntries.size)
        assertTrue(state.recentEntries.any { it.description == "İnternet" && !it.isIncome })
        assertTrue(state.recentEntries.any { it.description == "Maaş" && it.isIncome })
    }

    @Test
    fun `settlementSummary reflects card payer and transfers between Mert and Havsa`() {
        val ortakCardPaidByMert = WalletCalculator.HaneCreditCard(
            id = "c1",
            ad = "Ortak Kart",
            toplamEkstre = 10_000.0,
            kimeAit = "ortak",
            odenenKisi = "mert",
        )
        // Mert paid 10,000, Mert's share is 5,000 -> Havsa owes 5,000; Havsa transferred 2,000 -> 3,000 left
        val summary = WalletCalculator.calculateSettlementSummary(
            includedCards = listOf(ortakCardPaidByMert),
            transfers = listOf(
                WalletCalculator.HaneTransfer(id = "t1", gonderen = "havsa", alan = "mert", tutar = 2_000.0),
            ),
        )
        assertEquals("Havsa'dan 3.000 TL alacak", summary)

        // When Havsa pays remaining 3,000 -> balanced -> null
        val settled = WalletCalculator.calculateSettlementSummary(
            includedCards = listOf(ortakCardPaidByMert),
            transfers = listOf(
                WalletCalculator.HaneTransfer(id = "t1", gonderen = "havsa", alan = "mert", tutar = 5_000.0),
            ),
        )
        assertNull(settled)
    }

    @Test
    fun `installments filter havsa, completed items, inactive cards, and compute mert vs ortak shares`() {
        val cards = listOf(
            WalletCalculator.HaneTaksitCard(
                id = "k_active",
                ad = "Garanti Bonus",
                ekstreGunu = 15,
                sonOdemeGunu = 25,
                kartSahibi = "ortak",
                aktif = true,
            ),
            WalletCalculator.HaneTaksitCard(
                id = "k_inactive",
                ad = "Eski Kart",
                ekstreGunu = 5,
                kartSahibi = "mert",
                aktif = false,
            ),
        )
        val items = listOf(
            WalletCalculator.HaneTaksitItem(
                id = "t_mert",
                kartId = "k_active",
                urunAdi = "Kamera",
                toplamTutar = 12_000.0,
                toplamTaksit = 6,
                odenenTaksit = 2,
                aylikTutar = 2_000.0,
                sahip = "mert",
            ),
            WalletCalculator.HaneTaksitItem(
                id = "t_ortak",
                kartId = "k_active",
                urunAdi = "Süpürge",
                toplamTutar = 16_000.0,
                toplamTaksit = 4,
                odenenTaksit = 1,
                aylikTutar = 4_000.0,
                sahip = "ortak",
            ),
            WalletCalculator.HaneTaksitItem(
                id = "t_havsa",
                kartId = "k_active",
                urunAdi = "Çanta",
                toplamTutar = 6_000.0,
                toplamTaksit = 3,
                odenenTaksit = 1,
                aylikTutar = 2_000.0,
                sahip = "havsa",
            ),
            WalletCalculator.HaneTaksitItem(
                id = "t_done",
                kartId = "k_active",
                urunAdi = "Kulaklık",
                toplamTutar = 4_000.0,
                toplamTaksit = 4,
                odenenTaksit = 4,
                aylikTutar = 1_000.0,
                sahip = "mert",
            ),
            WalletCalculator.HaneTaksitItem(
                id = "t_inactive_card",
                kartId = "k_inactive",
                urunAdi = "Eski Taksit",
                toplamTutar = 5_000.0,
                toplamTaksit = 5,
                odenenTaksit = 1,
                aylikTutar = 1_000.0,
                sahip = "mert",
            ),
        )

        val result = WalletCalculator.calculateInstallmentsForMert(cards, items)
        assertEquals(2, result.size)

        val mertItem = result.first { it.id == "t_mert" }
        assertEquals("Şahsi", mertItem.ownerLabel)
        assertEquals("Garanti Bonus", mertItem.cardName)
        assertEquals(2_000.0, mertItem.monthlyMertShare, 0.001)
        assertEquals(8_000.0, mertItem.remainingMertShare, 0.001) // 4 remaining * 2000

        val ortakItem = result.first { it.id == "t_ortak" }
        assertEquals("Ortak (%50)", ortakItem.ownerLabel)
        assertEquals(2_000.0, ortakItem.monthlyMertShare, 0.001) // 4000 * 0.5
        assertEquals(6_000.0, ortakItem.remainingMertShare, 0.001) // 3 remaining * 4000 * 0.5
    }

    @Test
    fun `due schedule calculates daysUntilDue cleanly across explicit dueDay and ekstrePlus10`() {
        val today = LocalDate.of(2026, 12, 18)
        val explicitCard = WalletCalculator.HaneTaksitCard(
            id = "k1",
            ad = "Garanti",
            ekstreGunu = 15,
            sonOdemeGunu = 25,
            kartSahibi = "mert",
        )
        val explicitSchedule = WalletCalculator.calculateDueSchedule(explicitCard, today)
        assertEquals(15, explicitSchedule.statementDay)
        assertEquals(25, explicitSchedule.dueDay)
        assertEquals(7, explicitSchedule.daysUntilDue)

        val fallbackCard = WalletCalculator.HaneTaksitCard(
            id = "k2",
            ad = "Enpara",
            ekstreGunu = 10,
            sonOdemeGunu = null,
            kartSahibi = "mert",
        )
        val fallbackSchedule = WalletCalculator.calculateDueSchedule(fallbackCard, today)
        assertEquals(20, fallbackSchedule.dueDay) // 10 + 10 = 20 Dec
        assertEquals(2, fallbackSchedule.daysUntilDue)
    }

    @Test
    fun `firestore field path backtick escapes keys with hyphens and colons`() {
        val client = HaneFirestoreClient()
        assertEquals(
            "veriler.`hane-gider-ay:2026-12`",
            client.buildVerilerFieldPath("hane-gider-ay:2026-12"),
        )
        assertEquals(
            "veriler.hane_taksitler",
            client.buildVerilerFieldPath("hane_taksitler"),
        )

        val patchUrl = client.buildPatchUrl("my-project", "my-key", "hane-gider-ay:2026-12")
        val fieldPaths = patchUrl.queryParameterValues("updateMask.fieldPaths")
        assertEquals(
            listOf("guncellemeTarihi", "updatedBy", "veriler.`hane-gider-ay:2026-12`"),
            fieldPaths,
        )
        assertEquals("my-key", patchUrl.queryParameter("key"))
    }

    @Test
    fun `firestore parseVaultDocument and surgical PATCH preserve unrelated veriler keys`() = runTest {
        val existingMonthJson = """
            {
              "krediKartlari": [
                { "id": "c1", "ad": "Bonus", "toplamEkstre": 5000, "bireyselKalemler": [] }
              ],
              "bireyselAyriHarcamalar": [
                { "id": "e1", "kullaniciId": "mert", "aciklama": "Market", "tutar": 450 }
              ],
              "bireyselGelirKalemleri": [],
              "transferler": []
            }
        """.trimIndent()

        val initialDocJson = """
            {
              "name": "projects/demo-proj/databases/(default)/documents/hane_vaults/main_data",
              "fields": {
                "uygulama": { "stringValue": "hane-app" },
                "guncellemeTarihi": { "stringValue": "2026-12-18T08:00:00Z" },
                "updatedBy": { "stringValue": "web_client" },
                "veriler": {
                  "mapValue": {
                    "fields": {
                      "hane-gider-ay:2026-12": { "stringValue": ${JsonPrimitive(existingMonthJson)} },
                      "hane_kota_ay:2026-12": { "stringValue": "{\"preserved\":true}" },
                      "hane_taksitler": { "stringValue": "[{\"id\":\"t1\",\"kartId\":\"c1\",\"urunAdi\":\"Telefon\",\"toplamTutar\":12000,\"toplamTaksit\":6,\"odenenTaksit\":2,\"aylikTutar\":2000,\"sahip\":\"mert\",\"customField\":\"keep_me\"}]" }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val recordedRequests = mutableListOf<RecordedCall>()
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val bodyText = req.body?.let { body ->
                    Buffer().apply { body.writeTo(this) }.readUtf8()
                }
                recordedRequests += RecordedCall(
                    method = req.method,
                    url = req.url.toString(),
                    fieldPaths = req.url.queryParameterValues("updateMask.fieldPaths"),
                    body = bodyText,
                )

                val responseBody = if (req.method == "GET") {
                    initialDocJson
                } else {
                    initialDocJson
                }

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val client = HaneFirestoreClient(
            httpClient = fakeClient,
            nowIsoProvider = { "2026-12-18T09:30:00Z" },
            idSuffixProvider = { "abcd1234" },
        )

        val fetched = client.fetchVault("demo-proj", "api-key-123")
        assertTrue(fetched is VaultFetchResult.Success)
        val snapshot = (fetched as VaultFetchResult.Success).vault
        assertEquals(3, snapshot.veriler.size)
        assertTrue(snapshot.veriler.containsKey("hane_kota_ay:2026-12"))

        recordedRequests.clear()
        val writeResult = client.addMertExpense(
            projectId = "demo-proj",
            apiKey = "api-key-123",
            monthKey = "2026-12",
            description = "Kahve",
            amount = 180.0,
        )
        assertTrue(writeResult is VaultWriteResult.Success)

        // Verify GET happened before PATCH
        assertEquals(2, recordedRequests.size)
        assertEquals("GET", recordedRequests[0].method)
        assertEquals("PATCH", recordedRequests[1].method)
        assertEquals(
            listOf("guncellemeTarihi", "updatedBy", "veriler.`hane-gider-ay:2026-12`"),
            recordedRequests[1].fieldPaths,
        )

        val patchBody = json.parseToJsonElement(recordedRequests[1].body!!).jsonObject
        val patchFields = patchBody["fields"]!!.jsonObject
        assertEquals("makapp_android", patchFields["updatedBy"]!!.jsonObject["stringValue"]!!.let { (it as JsonPrimitive).content })
        val patchedVerilerFields = patchFields["veriler"]!!.jsonObject["mapValue"]!!.jsonObject["fields"]!!.jsonObject
        // ONLY the target month key is present in PATCH payload
        assertEquals(setOf("hane-gider-ay:2026-12"), patchedVerilerFields.keys)
        assertFalse(patchedVerilerFields.containsKey("hane_kota_ay:2026-12"))

        val updatedMonthJson = (patchedVerilerFields["hane-gider-ay:2026-12"]!!.jsonObject["stringValue"] as JsonPrimitive).content
        val updatedMonthObj = json.parseToJsonElement(updatedMonthJson).jsonObject
        val expenses = updatedMonthObj["bireyselAyriHarcamalar"]!!.jsonArray
        assertEquals(2, expenses.size)
        val addedExpense = expenses[1].jsonObject
        assertEquals("mert", (addedExpense["kullaniciId"] as JsonPrimitive).contentOrNull)
        assertEquals("Kahve", (addedExpense["aciklama"] as JsonPrimitive).contentOrNull)
        assertEquals(180.0, (addedExpense["tutar"] as JsonPrimitive).doubleOrNull!!, 0.001)

        // Verify markInstallmentPaid preserves custom fields and masks only veriler.hane_taksitler
        recordedRequests.clear()
        val instResult = client.markInstallmentPaid("demo-proj", "api-key-123", "t1")
        assertTrue(instResult is VaultWriteResult.Success)
        assertEquals(2, recordedRequests.size)
        assertEquals("GET", recordedRequests[0].method)
        assertEquals("PATCH", recordedRequests[1].method)
        assertEquals(
            listOf("guncellemeTarihi", "updatedBy", "veriler.hane_taksitler"),
            recordedRequests[1].fieldPaths,
        )

        val instPatchBody = json.parseToJsonElement(recordedRequests[1].body!!).jsonObject
        val instVerilerFields = instPatchBody["fields"]!!.jsonObject["veriler"]!!.jsonObject["mapValue"]!!.jsonObject["fields"]!!.jsonObject
        assertEquals(setOf("hane_taksitler"), instVerilerFields.keys)
        val updatedTaksitlerStr = (instVerilerFields["hane_taksitler"]!!.jsonObject["stringValue"] as JsonPrimitive).content
        val updatedTaksitArr = json.parseToJsonElement(updatedTaksitlerStr).jsonArray
        val updatedT1 = updatedTaksitArr[0].jsonObject
        assertEquals(3, (updatedT1["odenenTaksit"] as JsonPrimitive).intOrNull)
        assertEquals("keep_me", (updatedT1["customField"] as JsonPrimitive).contentOrNull)
    }

    private data class RecordedCall(
        val method: String,
        val url: String,
        val fieldPaths: List<String?>,
        val body: String?,
    )
}
