package com.makapp.android.data

import com.makapp.android.data.remote.AppReleaseInfo
import com.makapp.android.data.remote.AppUpdateManager
import com.makapp.android.data.remote.UpdateCheckResult
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    private val manager = AppUpdateManager()

    @Test
    fun `parseReleaseInfo parses valid manifest json`() {
        val json = """
            {
              "versionCode": 4,
              "versionName": "1.3",
              "apkUrl": "https://raw.githubusercontent.com/mertalikocak/mak-app/main/releases/MakApp-v1.3-debug.apk",
              "notes": "Hata düzeltmeleri"
            }
        """.trimIndent()

        val release = manager.parseReleaseInfo(json)
        assertEquals(
            AppReleaseInfo(
                versionCode = 4,
                versionName = "1.3",
                apkUrl = "https://raw.githubusercontent.com/mertalikocak/mak-app/main/releases/MakApp-v1.3-debug.apk",
                notes = "Hata düzeltmeleri",
            ),
            release,
        )
    }

    @Test
    fun `parseReleaseInfo returns null on malformed or incomplete json`() {
        assertNull(manager.parseReleaseInfo(""))
        assertNull(manager.parseReleaseInfo("{not-json"))
        assertNull(manager.parseReleaseInfo("""{"versionCode": 0, "versionName": "1.2", "apkUrl": "https://example.com/a.apk"}"""))
        assertNull(manager.parseReleaseInfo("""{"versionCode": 3, "versionName": "", "apkUrl": "https://example.com/a.apk"}"""))
        assertNull(manager.parseReleaseInfo("""{"versionCode": 3, "versionName": "1.2"}"""))
    }

    @Test
    fun `evaluateUpdate returns Available when remote versionCode is greater and UpToDate otherwise`() {
        val release = AppReleaseInfo(
            versionCode = 4,
            versionName = "1.3",
            apkUrl = "https://example.com/MakApp-v1.3.apk",
            notes = "Yeni özellik",
        )

        val available = manager.evaluateUpdate(release, currentVersionCode = 3, currentVersionName = "1.2")
        assertTrue(available is UpdateCheckResult.Available)
        assertEquals(release, (available as UpdateCheckResult.Available).release)

        val sameVersion = manager.evaluateUpdate(release, currentVersionCode = 4, currentVersionName = "1.3")
        assertTrue(sameVersion is UpdateCheckResult.UpToDate)
        assertEquals("1.3", (sameVersion as UpdateCheckResult.UpToDate).currentVersionName)

        val newerLocal = manager.evaluateUpdate(release, currentVersionCode = 5, currentVersionName = "1.4")
        assertTrue(newerLocal is UpdateCheckResult.UpToDate)
        assertEquals("1.4", (newerLocal as UpdateCheckResult.UpToDate).currentVersionName)
    }

    @Test
    fun `checkForUpdate sends Cache-Control no-cache and handles valid and error responses`() = runTest {
        var capturedCacheControl: String? = null
        var nextCode = 200
        var nextBody = """
            {
              "versionCode": 4,
              "versionName": "1.3",
              "apkUrl": "https://example.com/app.apk",
              "notes": "Test"
            }
        """.trimIndent()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                capturedCacheControl = req.header("Cache-Control")
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(nextCode)
                    .message("Mock")
                    .body(nextBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val testManager = AppUpdateManager(
            httpClient = client,
            manifestUrl = "https://example.com/version.json",
        )

        val ok = testManager.checkForUpdate(currentVersionCode = 3, currentVersionName = "1.2")
        assertEquals("no-cache", capturedCacheControl)
        assertTrue(ok is UpdateCheckResult.Available)

        nextBody = "{invalid"
        val badJson = testManager.checkForUpdate(currentVersionCode = 3, currentVersionName = "1.2")
        assertTrue(badJson is UpdateCheckResult.Error)

        nextCode = 503
        nextBody = "Unavailable"
        val serverErr = testManager.checkForUpdate(currentVersionCode = 3, currentVersionName = "1.2")
        assertTrue(serverErr is UpdateCheckResult.Error)
    }
}
