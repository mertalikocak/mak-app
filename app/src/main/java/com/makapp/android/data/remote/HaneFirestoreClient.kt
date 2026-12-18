package com.makapp.android.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

data class HaneVaultSnapshot(
    val veriler: Map<String, String>,
    val updatedAtIso: String? = null,
    val updatedBy: String? = null,
)

sealed interface VaultFetchResult {
    data class Success(val vault: HaneVaultSnapshot) : VaultFetchResult
    data class Error(val message: String) : VaultFetchResult
}

sealed interface VaultWriteResult {
    data class Success(val updatedVault: HaneVaultSnapshot) : VaultWriteResult
    data class Error(val message: String) : VaultWriteResult
}

class HaneFirestoreClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json = defaultJson(),
    private val baseUrl: HttpUrl = DEFAULT_BASE_URL.toHttpUrl(),
    private val nowIsoProvider: () -> String = { Instant.now().toString() },
    private val idSuffixProvider: () -> String = { UUID.randomUUID().toString().take(8) },
) {

    suspend fun fetchVault(projectId: String, apiKey: String): VaultFetchResult =
        withContext(Dispatchers.IO) {
            val cleanProject = projectId.trim()
            val cleanKey = apiKey.trim()
            if (cleanProject.isBlank() || cleanKey.isBlank()) {
                return@withContext VaultFetchResult.Error("Firebase Project ID ve API Anahtarı gerekli.")
            }

            val url = buildDocumentUrl(cleanProject, cleanKey)
            when (val http = executeGet(url)) {
                is HttpCallResult.Success -> parseVaultDocument(http.body)
                is HttpCallResult.Error -> VaultFetchResult.Error(http.message)
            }
        }

    suspend fun addMertExpense(
        projectId: String,
        apiKey: String,
        monthKey: String,
        description: String,
        amount: Double,
    ): VaultWriteResult = addMertMonthEntry(
        projectId = projectId,
        apiKey = apiKey,
        monthKey = monthKey,
        description = description,
        amount = amount,
        isIncome = false,
    )

    suspend fun addMertIncome(
        projectId: String,
        apiKey: String,
        monthKey: String,
        description: String,
        amount: Double,
    ): VaultWriteResult = addMertMonthEntry(
        projectId = projectId,
        apiKey = apiKey,
        monthKey = monthKey,
        description = description,
        amount = amount,
        isIncome = true,
    )

    suspend fun markInstallmentPaid(
        projectId: String,
        apiKey: String,
        installmentId: String,
    ): VaultWriteResult = withContext(Dispatchers.IO) {
        val cleanProject = projectId.trim()
        val cleanKey = apiKey.trim()
        val cleanId = installmentId.trim()
        if (cleanProject.isBlank() || cleanKey.isBlank()) {
            return@withContext VaultWriteResult.Error("Firebase Project ID ve API Anahtarı gerekli.")
        }
        if (cleanId.isBlank()) {
            return@withContext VaultWriteResult.Error("Taksit kimliği boş olamaz.")
        }

        // Critical safety: always re-fetch the latest server document before patching
        val latest = when (val fetched = fetchLatestForMutation(cleanProject, cleanKey)) {
            is VaultFetchResult.Success -> fetched.vault
            is VaultFetchResult.Error -> return@withContext VaultWriteResult.Error(fetched.message)
        }

        val rawInstallments = latest.veriler[KEY_INSTALLMENTS]
            ?: return@withContext VaultWriteResult.Error("Bulutta taksit listesi bulunamadı.")

        val nowIso = nowIsoProvider()
        val updatedJson = when (val mutated = applyInstallmentPaidMutation(rawInstallments, cleanId, nowIso)) {
            is MutationResult.Success -> mutated.serializedJson
            is MutationResult.Error -> return@withContext VaultWriteResult.Error(mutated.message)
        }

        patchSingleVerilerKey(
            projectId = cleanProject,
            apiKey = cleanKey,
            latestVault = latest,
            targetVerilerKey = KEY_INSTALLMENTS,
            updatedJsonValue = updatedJson,
            timestampIso = nowIso,
        )
    }

    private suspend fun addMertMonthEntry(
        projectId: String,
        apiKey: String,
        monthKey: String,
        description: String,
        amount: Double,
        isIncome: Boolean,
    ): VaultWriteResult = withContext(Dispatchers.IO) {
        val cleanProject = projectId.trim()
        val cleanKey = apiKey.trim()
        val cleanMonth = monthKey.trim()
        val cleanDesc = description.trim()
        if (cleanProject.isBlank() || cleanKey.isBlank()) {
            return@withContext VaultWriteResult.Error("Firebase Project ID ve API Anahtarı gerekli.")
        }
        if (!MONTH_KEY_REGEX.matches(cleanMonth)) {
            return@withContext VaultWriteResult.Error("Geçersiz ay formatı: $cleanMonth")
        }
        if (cleanDesc.isBlank()) {
            return@withContext VaultWriteResult.Error("Açıklama boş olamaz.")
        }
        if (!amount.isFinite() || amount <= 0.0) {
            return@withContext VaultWriteResult.Error("Tutar sıfırdan büyük olmalıdır.")
        }

        // Critical safety: always re-fetch the latest server document before patching
        val latest = when (val fetched = fetchLatestForMutation(cleanProject, cleanKey)) {
            is VaultFetchResult.Success -> fetched.vault
            is VaultFetchResult.Error -> return@withContext VaultWriteResult.Error(fetched.message)
        }

        val verilerKey = "$MONTH_KEY_PREFIX$cleanMonth"
        val existingMonthRaw = latest.veriler[verilerKey]
        val entryId = "${if (isIncome) "mak_inc" else "mak_exp"}_${System.currentTimeMillis()}_${idSuffixProvider()}"

        val updatedJson = when (
            val mutated = applyMertEntryMutation(
                existingMonthJson = existingMonthRaw,
                entryId = entryId,
                description = cleanDesc,
                amount = amount,
                isIncome = isIncome,
            )
        ) {
            is MutationResult.Success -> mutated.serializedJson
            is MutationResult.Error -> return@withContext VaultWriteResult.Error(mutated.message)
        }

        patchSingleVerilerKey(
            projectId = cleanProject,
            apiKey = cleanKey,
            latestVault = latest,
            targetVerilerKey = verilerKey,
            updatedJsonValue = updatedJson,
            timestampIso = nowIsoProvider(),
        )
    }

    private fun fetchLatestForMutation(projectId: String, apiKey: String): VaultFetchResult {
        val url = buildDocumentUrl(projectId, apiKey)
        return when (val http = executeGet(url)) {
            is HttpCallResult.Success -> parseVaultDocument(http.body)
            is HttpCallResult.Error -> VaultFetchResult.Error(http.message)
        }
    }

    private fun patchSingleVerilerKey(
        projectId: String,
        apiKey: String,
        latestVault: HaneVaultSnapshot,
        targetVerilerKey: String,
        updatedJsonValue: String,
        timestampIso: String,
    ): VaultWriteResult {
        val patchUrl = buildPatchUrl(projectId, apiKey, targetVerilerKey)
        val patchPayload = buildPatchPayload(
            verilerKey = targetVerilerKey,
            serializedValue = updatedJsonValue,
            timestampIso = timestampIso,
        )

        return when (val http = executePatch(patchUrl, patchPayload)) {
            is HttpCallResult.Success -> {
                val parsed = parseVaultDocument(http.body)
                if (parsed is VaultFetchResult.Success && parsed.vault.veriler.isNotEmpty()) {
                    VaultWriteResult.Success(parsed.vault)
                } else {
                    val merged = latestVault.veriler.toMutableMap().apply {
                        put(targetVerilerKey, updatedJsonValue)
                    }
                    VaultWriteResult.Success(
                        HaneVaultSnapshot(
                            veriler = merged,
                            updatedAtIso = timestampIso,
                            updatedBy = UPDATED_BY_MAKAPP,
                        )
                    )
                }
            }
            is HttpCallResult.Error -> VaultWriteResult.Error(http.message)
        }
    }

    internal fun buildDocumentUrl(projectId: String, apiKey: String): HttpUrl =
        baseUrl.newBuilder()
            .addPathSegment("projects")
            .addPathSegment(projectId.trim())
            .addPathSegment("databases")
            .addEncodedPathSegment("(default)")
            .addPathSegment("documents")
            .addPathSegment("hane_vaults")
            .addPathSegment("main_data")
            .addQueryParameter("key", apiKey.trim())
            .build()

    internal fun buildPatchUrl(
        projectId: String,
        apiKey: String,
        targetVerilerKey: String,
    ): HttpUrl = buildDocumentUrl(projectId, apiKey).newBuilder()
        .addQueryParameter("updateMask.fieldPaths", FIELD_UPDATED_AT)
        .addQueryParameter("updateMask.fieldPaths", FIELD_UPDATED_BY)
        .addQueryParameter("updateMask.fieldPaths", buildVerilerFieldPath(targetVerilerKey))
        .build()

    internal fun buildVerilerFieldPath(verilerKey: String): String {
        val isSimpleIdentifier = SIMPLE_FIELD_REGEX.matches(verilerKey)
        return if (isSimpleIdentifier) {
            "$FIELD_VERILER.$verilerKey"
        } else {
            val escaped = verilerKey.replace("`", "\\`")
            "$FIELD_VERILER.`$escaped`"
        }
    }

    internal fun buildPatchPayload(
        verilerKey: String,
        serializedValue: String,
        timestampIso: String,
    ): String = buildJsonObject {
        put(
            "fields",
            buildJsonObject {
                put(FIELD_UPDATED_AT, buildJsonObject { put("stringValue", timestampIso) })
                put(FIELD_UPDATED_BY, buildJsonObject { put("stringValue", UPDATED_BY_MAKAPP) })
                put(
                    FIELD_VERILER,
                    buildJsonObject {
                        put(
                            "mapValue",
                            buildJsonObject {
                                put(
                                    "fields",
                                    buildJsonObject {
                                        put(
                                            verilerKey,
                                            buildJsonObject { put("stringValue", serializedValue) },
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
            },
        )
    }.toString()

    internal fun parseVaultDocument(responseBody: String): VaultFetchResult {
        val root = try {
            json.parseToJsonElement(responseBody).jsonObject
        } catch (_: Exception) {
            return VaultFetchResult.Error("Firestore yanıtı çözümlenemedi.")
        }

        val fields = root["fields"] as? JsonObject
            ?: return VaultFetchResult.Success(HaneVaultSnapshot(veriler = emptyMap()))

        val updatedAtIso = fields.firestoreStringValue(FIELD_UPDATED_AT)
        val updatedBy = fields.firestoreStringValue(FIELD_UPDATED_BY)

        val verilerFields = (fields[FIELD_VERILER] as? JsonObject)
            ?.let { it["mapValue"] as? JsonObject }
            ?.let { it["fields"] as? JsonObject }

        val verilerMap = buildMap<String, String> {
            verilerFields?.forEach { (key, valueElement) ->
                val valueObj = valueElement as? JsonObject ?: return@forEach
                val stringVal = (valueObj["stringValue"] as? JsonPrimitive)?.contentOrNull
                if (stringVal != null) {
                    put(key, stringVal)
                }
            }
        }

        return VaultFetchResult.Success(
            HaneVaultSnapshot(
                veriler = verilerMap,
                updatedAtIso = updatedAtIso,
                updatedBy = updatedBy,
            )
        )
    }

    internal fun applyMertEntryMutation(
        existingMonthJson: String?,
        entryId: String,
        description: String,
        amount: Double,
        isIncome: Boolean,
    ): MutationResult {
        val baseObject: JsonObject = if (existingMonthJson.isNullOrBlank()) {
            buildJsonObject {
                put("krediKartlari", buildJsonArray { })
                put("bireyselAyriHarcamalar", buildJsonArray { })
                put("bireyselGelirKalemleri", buildJsonArray { })
                put("transferler", buildJsonArray { })
            }
        } else {
            try {
                json.parseToJsonElement(existingMonthJson) as? JsonObject
                    ?: return MutationResult.Error("Ay verisi beklenmeyen JSON formatında.")
            } catch (_: Exception) {
                return MutationResult.Error("Ay verisi JSON olarak okunamadı.")
            }
        }

        val targetArrayKey = if (isIncome) "bireyselGelirKalemleri" else "bireyselAyriHarcamalar"
        val existingList = (baseObject[targetArrayKey] as? JsonArray)
            ?: if (!isIncome) (baseObject["direktBireyselHarcamalar"] as? JsonArray) else null

        val newEntry = buildJsonObject {
            put("id", entryId)
            put("kullaniciId", "mert")
            put("aciklama", description)
            put("tutar", amount)
        }

        val updatedArray = buildJsonArray {
            existingList?.forEach { add(it) }
            add(newEntry)
        }

        val updatedMonth = buildJsonObject {
            baseObject.forEach { (k, v) ->
                if (k != targetArrayKey) put(k, v)
            }
            if (!baseObject.containsKey("krediKartlari")) {
                put("krediKartlari", buildJsonArray { })
            }
            if (!baseObject.containsKey("bireyselAyriHarcamalar") && targetArrayKey != "bireyselAyriHarcamalar") {
                put("bireyselAyriHarcamalar", buildJsonArray { })
            }
            if (!baseObject.containsKey("bireyselGelirKalemleri") && targetArrayKey != "bireyselGelirKalemleri") {
                put("bireyselGelirKalemleri", buildJsonArray { })
            }
            put(targetArrayKey, updatedArray)
        }

        return MutationResult.Success(updatedMonth.toString())
    }

    internal fun applyInstallmentPaidMutation(
        existingInstallmentsJson: String,
        installmentId: String,
        timestampIso: String,
    ): MutationResult {
        val array = try {
            json.parseToJsonElement(existingInstallmentsJson) as? JsonArray
                ?: return MutationResult.Error("Taksit verisi liste formatında değil.")
        } catch (_: Exception) {
            return MutationResult.Error("Taksit verisi JSON olarak okunamadı.")
        }

        var found = false
        var alreadyCompleted = false
        val updatedList = mutableListOf<JsonElement>()

        for (element in array) {
            val obj = element as? JsonObject
            if (obj == null) {
                updatedList += element
                continue
            }
            val itemId = (obj["id"] as? JsonPrimitive)?.contentOrNull
            if (itemId != installmentId) {
                updatedList += obj
                continue
            }

            found = true
            val totalInstallments = (obj["toplamTaksit"] as? JsonPrimitive)?.intOrNull ?: 0
            val paidInstallments = (obj["odenenTaksit"] as? JsonPrimitive)?.intOrNull ?: 0
            if (totalInstallments > 0 && paidInstallments >= totalInstallments) {
                alreadyCompleted = true
                updatedList += obj
                continue
            }

            val nextPaid = if (totalInstallments > 0) {
                (paidInstallments + 1).coerceAtMost(totalInstallments)
            } else {
                paidInstallments + 1
            }

            val hadPendingNextMonth = (obj["sonrakiAyBaslayacak"] as? JsonPrimitive)?.booleanOrNull == true
            val updatedObj = buildJsonObject {
                obj.forEach { (k, v) ->
                    if (k != "odenenTaksit" && k != "updatedAt" && !(hadPendingNextMonth && k == "sonrakiAyBaslayacak")) {
                        put(k, v)
                    }
                }
                put("odenenTaksit", nextPaid)
                if (hadPendingNextMonth) {
                    put("sonrakiAyBaslayacak", false)
                }
                put("updatedAt", timestampIso)
            }
            updatedList += updatedObj
        }

        if (!found) {
            return MutationResult.Error("Güncellenecek taksit kaydı bulutta bulunamadı.")
        }
        if (alreadyCompleted) {
            return MutationResult.Error("Bu taksit zaten tamamlanmış.")
        }

        return MutationResult.Success(JsonArray(updatedList).toString())
    }

    private fun executeGet(url: HttpUrl): HttpCallResult {
        val request = Request.Builder()
            .url(url)
            .get()
            .build()
        return executeRequest(request)
    }

    private fun executePatch(url: HttpUrl, jsonBody: String): HttpCallResult {
        val request = Request.Builder()
            .url(url)
            .patch(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return executeRequest(request)
    }

    private fun executeRequest(request: Request): HttpCallResult {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    HttpCallResult.Success(body)
                } else {
                    HttpCallResult.Error(parseFirestoreError(response.code, body))
                }
            }
        } catch (_: SocketTimeoutException) {
            HttpCallResult.Error("Firestore yanıt süresi doldu. Lütfen tekrar deneyin.")
        } catch (_: IOException) {
            HttpCallResult.Error("Firestore bağlantısı kurulamadı. İnternet bağlantınızı kontrol edin.")
        }
    }

    internal fun parseFirestoreError(statusCode: Int, responseBody: String): String {
        val detail = runCatching {
            val obj = json.parseToJsonElement(responseBody) as? JsonObject
            val errorObj = obj?.get("error") as? JsonObject
            (errorObj?.get("message") as? JsonPrimitive)?.contentOrNull
        }.getOrNull()

        return when (statusCode) {
            400 -> detail?.takeIf { it.isNotBlank() }?.let { "Firestore isteği geçersiz: $it" }
                ?: "Firestore isteği geçersiz (HTTP 400)."
            401, 403 -> "Firestore erişimi reddedildi. Project ID veya API Anahtarını kontrol edin."
            404 -> "HaneApp bulut belgesi (hane_vaults/main_data) bulunamadı."
            429 -> "Firestore istek sınırı aşıldı. Lütfen biraz sonra tekrar deneyin."
            in 500..599 -> "Firestore sunucu hatası (HTTP $statusCode)."
            else -> detail?.takeIf { it.isNotBlank() } ?: "Firestore hatası (HTTP $statusCode)."
        }
    }

    private fun JsonObject.firestoreStringValue(fieldName: String): String? {
        val fieldObj = this[fieldName] as? JsonObject ?: return null
        return (fieldObj["stringValue"] as? JsonPrimitive)?.contentOrNull
    }

    internal sealed interface MutationResult {
        data class Success(val serializedJson: String) : MutationResult
        data class Error(val message: String) : MutationResult
    }

    private sealed interface HttpCallResult {
        data class Success(val body: String) : HttpCallResult
        data class Error(val message: String) : HttpCallResult
    }

    companion object {
        private const val DEFAULT_BASE_URL = "https://firestore.googleapis.com/v1"
        private const val FIELD_UPDATED_AT = "guncellemeTarihi"
        private const val FIELD_UPDATED_BY = "updatedBy"
        private const val FIELD_VERILER = "veriler"
        private const val UPDATED_BY_MAKAPP = "makapp_android"

        const val MONTH_KEY_PREFIX = "hane-gider-ay:"
        const val KEY_INSTALLMENT_CARDS = "hane_taksit_kartlari"
        const val KEY_INSTALLMENTS = "hane_taksitler"

        private val MONTH_KEY_REGEX = Regex("""^\d{4}-\d{2}$""")
        private val SIMPLE_FIELD_REGEX = Regex("""^[a-zA-Z_][a-zA-Z0-9_]*$""")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
