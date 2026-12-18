# Changelog

### [2026-12-18] - Cüzdan Glance Home Screen Widget (`WalletWidget`)

**Summary:** Added a responsive Dark Graphite Jetpack Glance home screen widget (`MakApp Cüzdan`) showing Mert's monthly Net Bakiye, Gelir, Gider, Taksit yükü, upcoming card due date, and remaining installment debt, with one-tap Firestore refresh and direct navigation to the Cüzdan tab.

**Modified files:**
- Created: `app/src/main/java/com/makapp/android/widget/WalletWidget.kt`, `app/src/main/java/com/makapp/android/widget/RefreshWalletWidgetAction.kt`, `app/src/main/java/com/makapp/android/widget/WalletWidgetReceiver.kt`, `app/src/main/res/xml/wallet_widget_info.xml`
- Modified: `app/src/main/java/com/makapp/android/core/data/WalletRepository.kt`, `app/src/main/java/com/makapp/android/data/repository/WalletRepositoryImpl.kt`, `app/src/main/java/com/makapp/android/widget/WidgetRepositoryProvider.kt`, `app/src/main/java/com/makapp/android/MakAppApplication.kt`, `app/src/main/java/com/makapp/android/MainActivity.kt`, `app/src/main/java/com/makapp/android/ui/MakAppApp.kt`, `app/src/main/res/values/strings.xml`, `app/src/main/AndroidManifest.xml`

**Technical details:**
- `WalletWidget` uses `SizeMode.Responsive` (Compact `180x110`, Medium `250x110`, Expanded `310x165`) and launches `MainActivity` with `start_tab=wallet` so tapping the widget opens directly on the Cüzdan tab.
- `RefreshWalletWidgetAction` triggers `walletRepository.refresh()` (Firestore-only, zero Apify usage) and updates all `WalletWidget` instances.
- `MainActivity` observes `walletRepository.observeWallet()` to keep `WalletWidget` synced after in-app changes.

**Database changes:** None.

**Tests:**
- `cmd /c "set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr&&set ANDROID_HOME=C:\Users\MertAli\AppData\Local\Android\Sdk&&gradlew.bat testDebugUnitTest assembleDebug"`: `BUILD SUCCESSFUL in 30s` (exit code 0, all unit tests passing, debug APK built).

**Known issues:** None.

---

### [2026-12-18] - v1.2 Release Bump & In-App APK Updater

**Summary:** Bumped app version to `1.2` (`versionCode = 3`), implemented GitHub-hosted JSON manifest update checking and `FileProvider`-backed APK downloading/installation in `AppUpdateManager`, wired `"Uygulama ve Güncelleme"` UI into Ayarlar, and packaged `releases/MakApp-v1.2-debug.apk`.

**Modified files:**
- Created: `app/src/main/java/com/makapp/android/data/remote/AppUpdateManager.kt`, `app/src/main/res/xml/update_file_paths.xml`, `app/src/test/java/com/makapp/android/data/AppUpdateManagerTest.kt`, `releases/version.json`, `releases/MakApp-v1.2-debug.apk`
- Modified: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/java/com/makapp/android/AppContainer.kt`, `app/src/main/java/com/makapp/android/ui/settings/SettingsViewModel.kt`, `app/src/main/java/com/makapp/android/ui/settings/SettingsScreen.kt`

**Technical details:**
- `AppUpdateManager` fetches `https://raw.githubusercontent.com/mertalikocak/mak-app/main/releases/version.json` with `Cache-Control: no-cache`, checks `release.versionCode > currentVersionCode`, streams APK downloads to `cacheDir/updates/MakApp-v{versionName}.apk` with progress reporting, verifies `canRequestPackageInstalls`, and launches `FileProvider` (`${applicationId}.fileprovider`) `ACTION_VIEW` install intents or unknown-sources settings intents.
- `SettingsScreen` adds `"Uygulama ve Güncelleme"` (`SettingsGroupCard`) displaying `Sürüm v1.2 (3)`, `"Güncellemeleri denetle"`, conditional release notes + `AccentAmber` `"İndir ve yükle"` progress button, and semantic status banner.

**Database changes:** None.

**Tests:**
- `cmd /c "set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr&&set ANDROID_HOME=C:\Users\MertAli\AppData\Local\Android\Sdk&&gradlew.bat testDebugUnitTest assembleDebug"`: `BUILD SUCCESSFUL in 17s` (exit code 0).
- Unit tests (`testDebugUnitTest`): 25/25 passed, 0 failed, 0 skipped (`ApiParsingTest` 8/8, `AppUpdateManagerTest` 4/4, `SocialRepositoryTest` 5/5, `WalletCalculatorTest` 8/8).
- Release APK copied and verified: `releases\MakApp-v1.2-debug.apk` (`20,227,597` bytes, `versionCode = 3`, `versionName = "1.2"`).

**Known issues:** None.

---

### [2026-12-18] - Phase 2 Cüzdan (Hane App Firestore Sync & Wallet UI)

**Summary:** Implemented MakApp Phase 2 Cüzdan tab with Hane App Firestore REST synchronization (`hane_vaults/main_data`), Mert-only monthly expense/income/card/installment calculations (excluding Kota), Dark Graphite Unslop UI with quick-entry and installment confirmation bottom sheets, Ayarlar configuration fields, and full unit test verification.

**Modified files:**
- Created: `app/src/main/java/com/makapp/android/core/model/WalletModels.kt`
- Created: `app/src/main/java/com/makapp/android/core/data/WalletRepository.kt`
- Created: `app/src/main/java/com/makapp/android/data/remote/HaneFirestoreClient.kt`
- Created: `app/src/main/java/com/makapp/android/data/repository/WalletCalculator.kt`
- Created: `app/src/main/java/com/makapp/android/data/repository/WalletRepositoryImpl.kt`
- Created: `app/src/main/java/com/makapp/android/ui/wallet/WalletViewModel.kt`
- Created: `app/src/main/java/com/makapp/android/ui/wallet/WalletScreen.kt`
- Created: `app/src/test/java/com/makapp/android/data/WalletCalculatorTest.kt`
- Modified: `app/src/main/java/com/makapp/android/core/model/SocialModels.kt`, `app/src/main/java/com/makapp/android/data/local/SettingsRepositoryImpl.kt`, `app/src/main/java/com/makapp/android/ui/common/Formatters.kt`, `app/src/main/java/com/makapp/android/ui/settings/SettingsViewModel.kt`, `app/src/main/java/com/makapp/android/ui/settings/SettingsScreen.kt`, `app/src/main/java/com/makapp/android/AppContainer.kt`, `app/src/main/java/com/makapp/android/MainActivity.kt`, `app/src/main/java/com/makapp/android/ui/MakAppApp.kt`

**Technical details:**
- `HaneFirestoreClient` uses `OkHttpClient` + `kotlinx.serialization.json` against Firestore REST v1 `hane_vaults/main_data`. Every write (`addMertExpense`, `addMertIncome`, `markInstallmentPaid`) re-fetches the latest server document first and sends a surgical `PATCH` whose `updateMask.fieldPaths` contains only `guncellemeTarihi`, `updatedBy` (`"makapp_android"`), and the single target key (``veriler.`hane-gider-ay:YYYY-MM` `` or `veriler.hane_taksitler`).
- `WalletCalculator` implements Mert-only finance logic without Kota: filters `tumGiderToplamlarindaHaric`, excludes `havsa` cards/installments, splits `ortak` credit card remainders 50/50 after subtracting individual lines, computes Mert's net balance, settlement summary, installment loads, and card due countdowns.
- `WalletRepositoryImpl` observes `SettingsRepository` and serves realistic Turkish demo data with in-memory mutations when Firebase credentials are not configured.
- `WalletScreen` and `SettingsScreen` follow Dark Graphite Unslop styling (no FAB, no gradients, no Kota UI, `tnum` tabular numerals, Turkish copy, display-first summary with unobtrusive `+` quick-entry and installment payment confirmation `ModalBottomSheet`s).

**Database changes:** Added `firebase_project_id` and `firebase_api_key` keys to Preferences DataStore (`makapp_settings`).

**Tests:**
- `cmd /c "set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr&&set ANDROID_HOME=C:\Users\MertAli\AppData\Local\Android\Sdk&&gradlew.bat testDebugUnitTest assembleDebug"`: `BUILD SUCCESSFUL in 26s` (exit code 0).
- Unit tests (`testDebugUnitTest`): 21/21 passed, 0 failed, 0 skipped (`ApiParsingTest` 8/8, `SocialRepositoryTest` 5/5, `WalletCalculatorTest` 8/8).
- Debug APK verified: `app\build\outputs\apk\debug\app-debug.apk` (`20,249,012` bytes).

**Known issues:** Unused `WalletPlaceholderScreen.kt` remains on disk; live Firebase sync requires runtime credentials on device.

---

### [2026-12-18] - Instagram Reels View Count Fallback (`apify~instagram-reel-scraper`)

**Summary:** Fixed Instagram view counts showing `0` when `apify~instagram-profile-scraper` returns unauthenticated `latestPosts` without `videoPlayCount`. Added `apify~instagram-reel-scraper` fallback and merge logic in `ApifyApiClient`.

**Modified files:**
- `app/src/main/java/com/makapp/android/data/remote/ApifyApiClient.kt`
- `app/src/test/java/com/makapp/android/data/ApiParsingTest.kt`
- `releases/MakApp-v1.0-phase1-debug.apk`

**Technical details:**
- Expanded `parseInstagramResponse` to read `latestIgtvVideos` alongside `latestPosts`/`posts` and prioritize `firstPositiveLong` across `videoPlayCount`, `videoViewCount`, `igPlayCount`, `viewsCount`, `views`, `playCount`, `play_count`, and `view_count` so a `0` field does not mask a populated counter.
- Added `fetchInstagramReels`, `parseInstagramReelsResponse`, and `mergeInstagramProfileWithReels` to query `apify~instagram-reel-scraper` (`resultsLimit = 20`) whenever `profileData.totalViews == 0L`, deduplicating by ID or Instagram shortCode and updating `totalViews`, `totalLikes`, and `recentVideos`.

**Tests:**
- `gradlew.bat testDebugUnitTest assembleDebug`: `BUILD SUCCESSFUL in 35s`; 13/13 unit tests passed (`ApiParsingTest` 8/8, `SocialRepositoryTest` 5/5).
- Updated `releases/MakApp-v1.0-phase1-debug.apk` (`20,107,011` bytes).

---

### [2026-12-17] - MakApp Phase 1 Integration, Unslop Audit, Build & Docs

**Summary:** Completed Phase 1 integration wiring across `AppContainer`, `MakAppApplication`, `MainActivity`, `AndroidManifest.xml`, and `strings.xml`; audited `ui/**` and `widget/**` against Dark Graphite Unslop standards; verified full unit test suite and debug APK assembly; and initialized `docs/` project memory files.

**Modified files:**
- Created: `app/src/main/java/com/makapp/android/AppContainer.kt`
- Modified: `app/src/main/java/com/makapp/android/MakAppApplication.kt`
- Modified: `app/src/main/java/com/makapp/android/MainActivity.kt`
- Modified: `app/src/main/AndroidManifest.xml`
- Modified: `app/src/main/res/values/strings.xml`
- Created: `docs/PROJECT_CONTEXT.md`, `docs/CHANGELOG.md`, `docs/DECISIONS.md`

**Technical details:**
- `AppContainer` lazily constructs `MakAppDatabase`, `SettingsRepositoryImpl`, `YouTubeApiClient`, `ApifyApiClient`, `SocialRepositoryImpl`, and `WidgetSyncHook` (`SocialStatsWidget().updateAll(context)`).
- `MakAppApplication` implements `WidgetRepositoryProvider` and `SocialSyncWorkerProvider`, reads `syncIntervalHours` on `Dispatchers.IO` (`SupervisorJob`) to schedule periodic `SocialSyncScheduler` work without blocking `onCreate()`.
- `MainActivity` enables edge-to-edge with `SystemBarStyle.dark(0xFF141415.toInt())` and `SystemBarStyle.dark(0xFF0F0F10.toInt())`, hosts `MakAppTheme { MakAppApp(...) }`, wires `onScheduleSync`, and observes `socialRepository.observeDashboard()` (`STARTED` lifecycle) to update the Glance widget after sync/settings changes.
- Registered `com.makapp.android.widget.SocialStatsWidgetReceiver` (`android:exported="true"`, `APPWIDGET_UPDATE`, `@xml/social_stats_widget_info`) in `AndroidManifest.xml`.
- Unslop audit confirmed zero emojis, hue gradients, glowing shadows/blobs, exclamation marks, greetings, uppercase tracked labels, italic emphasis, card sparklines, and looping animations across `ui/**` and `widget/**`, with `tnum` on Compose numeric styles and sentence-case Turkish copy.

**Database changes:** Room `makapp.db` (version 1) schema already defined in Phase 1 data layer (`channel_stats`, `daily_snapshots`, `recent_videos`).

**Tests:**
- Command: `cmd /c "set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr&&set ANDROID_HOME=C:\Users\MertAli\AppData\Local\Android\Sdk&&gradlew.bat testDebugUnitTest assembleDebug"`
- Result: `BUILD SUCCESSFUL in 1m 13s` (exit code 0)
- Unit tests (`testDebugUnitTest`): 11/11 passed, 0 failed, 0 skipped (`ApiParsingTest` 6/6, `SocialRepositoryTest` 5/5)
- APK artifact verified: `app\build\outputs\apk\debug\app-debug.apk` (20,046,878 bytes)

**Known issues:** None for Phase 1; Cüzdan tab remains a Phase 2 placeholder pending Hane App Firebase sync.
