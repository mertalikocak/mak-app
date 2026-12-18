package com.makapp.android.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

data class AppReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notes: String = "",
)

sealed interface UpdateCheckResult {
    data class Available(val release: AppReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersionName: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface UpdateDownloadResult {
    data class Downloaded(val apkFile: File) : UpdateDownloadResult
    data class Error(val message: String) : UpdateDownloadResult
}

class AppUpdateManager(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val manifestUrl: String = DEFAULT_MANIFEST_URL,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun checkForUpdate(
        currentVersionCode: Int,
        currentVersionName: String,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(manifestUrl)
            .header("Cache-Control", "no-cache")
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext UpdateCheckResult.Error(
                        "Güncelleme sunucusu yanıt vermedi (HTTP ${response.code})."
                    )
                }
                val release = parseReleaseInfo(body)
                    ?: return@withContext UpdateCheckResult.Error("Sürüm bilgisi okunamadı.")
                evaluateUpdate(release, currentVersionCode, currentVersionName)
            }
        } catch (_: SocketTimeoutException) {
            UpdateCheckResult.Error("Güncelleme denetimi zaman aşımına uğradı.")
        } catch (_: IOException) {
            UpdateCheckResult.Error("Güncelleme sunucusuna bağlanılamadı. İnternet bağlantınızı kontrol edin.")
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (Int) -> Unit,
    ): UpdateDownloadResult = withContext(Dispatchers.IO) {
        if (release.apkUrl.isBlank()) {
            return@withContext UpdateDownloadResult.Error("İndirme bağlantısı geçersiz.")
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeVersion = release.versionName.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val targetFile = File(updatesDir, "MakApp-v$safeVersion.apk")
        val tempFile = File(updatesDir, "MakApp-v$safeVersion.apk.tmp")

        val request = Request.Builder()
            .url(release.apkUrl)
            .header("Cache-Control", "no-cache")
            .get()
            .build()

        try {
            onProgress(0)
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext UpdateDownloadResult.Error(
                        "APK indirilemedi (HTTP ${response.code})."
                    )
                }
                val body = response.body
                    ?: return@withContext UpdateDownloadResult.Error("APK yanıt gövdesi boş.")

                val contentLength = body.contentLength()
                var totalRead = 0L
                var lastReportedProgress = 0

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val bytesRead = input.read(buffer)
                            if (bytesRead == -1) break
                            output.write(buffer, 0, bytesRead)
                            totalRead += bytesRead
                            if (contentLength > 0L) {
                                val progress = ((totalRead * 100L) / contentLength).toInt().coerceIn(0, 100)
                                if (progress != lastReportedProgress) {
                                    lastReportedProgress = progress
                                    onProgress(progress)
                                }
                            }
                        }
                        output.flush()
                    }
                }

                if (totalRead <= 0L) {
                    tempFile.delete()
                    return@withContext UpdateDownloadResult.Error("İndirilen APK dosyası boş.")
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                onProgress(100)
                UpdateDownloadResult.Downloaded(targetFile)
            }
        } catch (_: SocketTimeoutException) {
            tempFile.delete()
            UpdateDownloadResult.Error("APK indirme zaman aşımına uğradı.")
        } catch (_: IOException) {
            tempFile.delete()
            UpdateDownloadResult.Error("APK indirilirken ağ hatası oluştu.")
        } catch (_: Exception) {
            tempFile.delete()
            UpdateDownloadResult.Error("APK indirilemedi.")
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun buildInstallIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildUnknownSourcesIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    internal fun parseReleaseInfo(jsonBody: String): AppReleaseInfo? {
        if (jsonBody.isBlank()) return null
        val dto = runCatching { json.decodeFromString<ReleaseManifestDto>(jsonBody) }.getOrNull()
            ?: return null
        val versionCode = dto.versionCode ?: return null
        val versionName = dto.versionName?.trim().orEmpty()
        val apkUrl = dto.apkUrl?.trim().orEmpty()
        if (versionCode <= 0 || versionName.isBlank() || apkUrl.isBlank()) return null
        return AppReleaseInfo(
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = apkUrl,
            notes = dto.notes?.trim().orEmpty(),
        )
    }

    internal fun evaluateUpdate(
        release: AppReleaseInfo,
        currentVersionCode: Int,
        currentVersionName: String,
    ): UpdateCheckResult =
        if (release.versionCode > currentVersionCode) {
            UpdateCheckResult.Available(release)
        } else {
            UpdateCheckResult.UpToDate(currentVersionName)
        }

    @Serializable
    private data class ReleaseManifestDto(
        val versionCode: Int? = null,
        val versionName: String? = null,
        val apkUrl: String? = null,
        val notes: String? = null,
    )

    companion object {
        private const val DEFAULT_MANIFEST_URL =
            "https://raw.githubusercontent.com/mertalikocak/mak-app/main/releases/version.json"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
