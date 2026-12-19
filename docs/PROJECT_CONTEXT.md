# MakApp — Project Context

## Project Overview

MakApp is a native Android personal studio application (Kotlin / Jetpack Compose) designed with a Dark Graphite editorial UI ("Unslop" design system) and Turkish copy.

- **Phase 1 (Implemented):** Social media analytics dashboard (YouTube, Instagram, TikTok), encrypted/local DataStore API settings, Room offline cache & daily snapshot history, periodic WorkManager background sync, and an Android Glance home screen widget (`SocialStatsWidget`).
- **Phase 2 (Implemented):** Cüzdan (personal finance) tab synced with Hane App via Firebase Firestore REST API (`hane_vaults/main_data`), displaying Mert-only net balance, monthly income/expense, card shares, active installments with mark-as-paid, recent entries, quick-entry bottom sheet, and offline Turkish demo mode.

## Technology Stack

- **Language / Build:** Kotlin `2.0.21`, AGP `8.7.3`, KSP `2.0.21-1.0.27`, Java 17 target, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`
- **UI:** Jetpack Compose (BOM `2024.12.01`), Material 3, Material Icons Extended, Lifecycle ViewModel / Runtime Compose (`2.8.7`)
- **Home Screen Widget:** Jetpack Glance (`androidx.glance:glance-appwidget:1.1.1`, `glance-material3:1.1.1`)
- **Local Persistence:** Room (`2.6.1`, KSP) for analytics cache + Preferences DataStore (`1.1.1`) for settings
- **Background Sync:** WorkManager (`2.10.0`)
- **Networking / Serialization:** OkHttp (`4.12.0`), `kotlinx-serialization-json` (`1.7.3`), `kotlinx-coroutines-android` (`1.9.0`)
- **Testing:** JUnit `4.13.2`, `kotlinx-coroutines-test` (`1.9.0`)

## Architecture Overview

Single-module Android app (`com.makapp.android`) with manual dependency injection via `AppContainer`:

- `core/` — Pure domain models (`SocialModels.kt`, `WalletModels.kt`) and repository interfaces (`SocialRepository`, `WalletRepository`, `SettingsRepository`).
- `data/` — Local Room database & DataStore preferences (`data/local/`), remote HTTP clients (`data/remote/` including `HaneFirestoreClient` and `AppUpdateManager`), repository synchronization/calculation/demo-seeding logic (`data/repository/` including `WalletCalculator` and `WalletRepositoryImpl`), and WorkManager worker/scheduler (`data/worker/`).
- `ui/` — Compose theme, tabular number formatting (`Formatters.kt`), 3-tab bottom navigation shell (`Sosyal`, `Cüzdan`, `Ayarlar`), ViewModels (`SocialViewModel`, `WalletViewModel`, `SettingsViewModel`), interactive multi-series `Canvas` chart, Cüzdan dashboard/sheets, and settings form.
- `widget/` — Glance responsive home screen widget, refresh action callback, receiver, and `WidgetRepositoryProvider` abstraction.
- Root wiring — `AppContainer`, `MakAppApplication`, and `MainActivity`.

## Directory Structure & Important Files

- `app/src/main/java/com/makapp/android/`
  - `AppContainer.kt` — Instantiates `MakAppDatabase`, `SettingsRepositoryImpl`, `YouTubeApiClient`, `ApifyApiClient`, `HaneFirestoreClient`, `AppUpdateManager`, `SocialRepositoryImpl`, `WalletRepositoryImpl`, and `WidgetSyncHook`.
  - `MakAppApplication.kt` — Implements `WidgetRepositoryProvider` and `SocialSyncWorkerProvider`; initializes `AppContainer` and schedules initial background sync on `Dispatchers.IO`.
  - `MainActivity.kt` — Enables edge-to-edge with dark system bar scrims (`#141415` status bar, `#0F0F10` nav bar), renders `MakAppTheme { MakAppApp(...) }`, wires `onScheduleSync`, and observes dashboard sync completion to update the Glance widget.
- `core/`
  - `core/model/SocialModels.kt`, `WalletModels.kt`
  - `core/data/SocialRepository.kt`, `WalletRepository.kt`, `SettingsRepository.kt`
- `data/`
  - `data/local/Entities.kt`, `SocialDao.kt`, `MakAppDatabase.kt`, `SettingsRepositoryImpl.kt`
  - `data/remote/RemoteModels.kt`, `YouTubeApiClient.kt`, `ApifyApiClient.kt`, `HaneFirestoreClient.kt`, `AppUpdateManager.kt`
  - `data/repository/SocialRepositoryImpl.kt`, `WalletCalculator.kt`, `WalletRepositoryImpl.kt`
  - `data/worker/SocialSyncWorker.kt`, `SocialSyncScheduler.kt`
- `ui/`
  - `ui/MakAppApp.kt`
  - `ui/theme/Color.kt`, `Type.kt`, `Theme.kt`
  - `ui/common/Formatters.kt`
  - `ui/social/SocialViewModel.kt`, `SocialTrendChart.kt`, `SocialDashboardScreen.kt`
  - `ui/wallet/WalletViewModel.kt`, `WalletScreen.kt` (superseded placeholder `WalletPlaceholderScreen.kt` remains unused on disk)
  - `ui/settings/SettingsViewModel.kt`, `SettingsScreen.kt`
- `widget/`
  - `widget/WidgetRepositoryProvider.kt`, `SocialStatsWidget.kt`, `RefreshWidgetAction.kt`, `SocialStatsWidgetReceiver.kt`
- `res/`
  - `res/xml/social_stats_widget_info.xml`, `res/xml/update_file_paths.xml`, `res/drawable/ic_widget_refresh.xml`, `res/values/strings.xml`, `res/values/themes.xml`
- `releases/`
  - `releases/version.json`, `releases/MakApp-v1.2-debug.apk`
- `app/src/main/AndroidManifest.xml` — Registers `MakAppApplication`, `MainActivity`, `SocialStatsWidgetReceiver` (`APPWIDGET_UPDATE`), `REQUEST_INSTALL_PACKAGES` permission, and `FileProvider` (`${applicationId}.fileprovider`).
- `app/src/test/java/com/makapp/android/data/`
  - `ApiParsingTest.kt`, `SocialRepositoryTest.kt`, `WalletCalculatorTest.kt`, `AppUpdateManagerTest.kt`

## Database Schema (Room `makapp.db`, version 1)

- `channel_stats` (PK: `platform`) — `handle`, `displayName`, `followers`, `totalViews`, `totalLikes`, `followerDelta`, `viewsDelta`, `likesDelta`, `updatedAtEpochMs`, `isDemo`
- `daily_snapshots` (PK: `dateIso`, `platform`) — `views`, `followers`, `likes`
- `recent_videos` (PK: `id`) — `platform`, `title`, `views`, `likes`, `comments`, `publishedAtEpochMs`, `url`

## API Integrations

- **YouTube Data API v3 (`YouTubeApiClient`):** Calls `channels`, `playlistItems`, and `videos` endpoints under `https://www.googleapis.com/youtube/v3` using user-supplied API key and channel ID (`UC...`), `@handle`, or username/URL.
- **Apify (`ApifyApiClient`):** Calls `run-sync-get-dataset-items` under `https://api.apify.com/v2` for `apify~instagram-profile-scraper` and `clockworks~tiktok-profile-scraper` using user-supplied Apify token and platform usernames.
- **Hane App Firestore (`HaneFirestoreClient`):** Reads `https://firestore.googleapis.com/v1/projects/{projectId}/databases/(default)/documents/hane_vaults/main_data?key={apiKey}`. On writes (`addMertExpense`, `addMertIncome`, `markInstallmentPaid`), always re-fetches the latest document first and sends a surgical `PATCH` with `updateMask.fieldPaths` restricted to `guncellemeTarihi`, `updatedBy` (`"makapp_android"`), and the single target key (``veriler.`hane-gider-ay:YYYY-MM` `` or `veriler.hane_taksitler`) so sibling Hane App keys (e.g. Kota) remain untouched.
- **In-App APK Updater (`AppUpdateManager`):** Fetches `https://raw.githubusercontent.com/mertalikocak/mak-app/main/releases/version.json` with `Cache-Control: no-cache`, compares remote `versionCode` against `BuildConfig.VERSION_CODE`, downloads APK updates into `cacheDir/updates/` with progress callbacks, checks `canRequestPackageInstalls`, and launches `FileProvider`-backed `ACTION_VIEW` install intents from Ayarlar (`"Uygulama ve Güncelleme"`).

- **Demo Mode:** When no platform or Firebase credentials are configured, `SocialRepositoryImpl` seeds local Turkish demo data (`MakApp Stüdyo` / `@makappstudio`, 7-day snapshots, 6 videos) and `WalletRepositoryImpl` serves realistic in-memory Turkish demo wallet data for Mert with working demo mutations.

## Environment & Configuration Requirements

- `JAVA_HOME`: `C:\Program Files\Android\Android Studio\jbr`
- `ANDROID_HOME`: `C:\Users\MertAli\AppData\Local\Android\Sdk`
- API keys/tokens (YouTube API key, Apify token, Firebase Project ID, Firebase Web API Key) are stored locally on-device in DataStore (`makapp_settings`) via the Ayarlar screen; none are bundled in source or `BuildConfig`.

## Current Development Status

- Phase 1 (Social dashboard + Glance widget), Phase 2 (Cüzdan / Hane App Firebase sync + Ayarlar wiring + Glance widget + standalone PersonalBudget), and v1.5 official Instagram Graph API + TikTok Display API (`versionCode = 6`, `versionName = "1.5"`) are implemented, verified, and building cleanly.
- Debug APK (`assembleDebug`): built at `app\build\outputs\apk\debug\app-debug.apk` and packaged at `releases\MakApp-v1.5-debug.apk`.

## Known Bugs & Limitations

- Glance `TextStyle` does not expose `fontFeatureSettings`, so `tnum` tabular numerals apply in Compose UI screens (`MakAppTextStyles`) but cannot be set on Glance widget text nodes.
- Real API end-to-end sync requires user-supplied YouTube/Apify and Firebase credentials at runtime; automated unit tests cover parsing, Firestore surgical PATCH payloads, wallet calculations, and repository state transitions using fixtures/fakes.
- Unused `WalletPlaceholderScreen.kt` from Phase 1 still remains in `ui/wallet/` (no longer referenced by `MakAppApp.kt`).

## Pending Tasks & Next Steps

- Optional manual device verification: install `app-debug.apk` on an Android device/emulator to verify the Glance widget placement, live YouTube/Apify sync, and live Hane App Firestore sync/writes in Cüzdan.

## Build, Test, and Deployment Commands

Run from repo root in Windows CMD:

```cmd
set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr&&set ANDROID_HOME=C:\Users\MertAli\AppData\Local\Android\Sdk&&gradlew.bat testDebugUnitTest assembleDebug
```

## Session Handoff

- **Completed this session:**
  - Implemented Phase 2 Cüzdan domain/data layer: `WalletModels.kt`, `WalletRepository.kt`, `HaneFirestoreClient.kt` (surgical REST PATCH with GET-before-PATCH and backticked `veriler` field masks), `WalletCalculator.kt` (Mert-only math excluding Kota and `tumGiderToplamlarindaHaric`), `WalletRepositoryImpl.kt` (live sync + Turkish demo mode), and `WalletCalculatorTest.kt` (8/8 unit tests).
  - Implemented Phase 2 Cüzdan UI: `formatTry` in `Formatters.kt`, `WalletViewModel.kt`, and `WalletScreen.kt` (Dark Graphite Unslop layout with month switcher, net balance hero card, cards/statements, active installments with tap-to-confirm bottom sheet, recent entries, and header `+` quick-entry bottom sheet).
  - Wired Hane App settings & navigation: `AppSettings` (`SocialModels.kt`), `SettingsRepositoryImpl.kt`, `SettingsViewModel.kt`, `SettingsScreen.kt` (`"Hane App (Cüzdan)"` section), `AppContainer.kt`, `MainActivity.kt`, and `MakAppApp.kt`.
  - Implemented v1.2 version bump (`versionCode = 3`, `versionName = "1.2"`) and in-app APK updater: `AppUpdateManager.kt`, `update_file_paths.xml`, `FileProvider` + `REQUEST_INSTALL_PACKAGES` in `AndroidManifest.xml`, `"Uygulama ve Güncelleme"` card in `SettingsScreen.kt` / `SettingsViewModel.kt`, `AppUpdateManagerTest.kt` (4/4), `releases/version.json`, and `releases/MakApp-v1.2-debug.apk`.
  - Added Cüzdan Glance home screen widget (`WalletWidget`, `RefreshWalletWidgetAction`, `WalletWidgetReceiver`, `wallet_widget_info.xml`), `getWidgetSnapshot()` in `WalletRepository`, and `start_tab=wallet` deep-link support in `MainActivity` / `MakAppApp`.
  - Added free direct web/page readers (`SocialWebProfileClient`) for Instagram & TikTok with optional `ApifyApiClient` fallback, removing mandatory Apify token requirement.
  - Added standalone `PersonalBudgetRepository` (`PersonalBudgetModels.kt`, `PersonalBudgetRepositoryImpl.kt`), `"Bireysel harcama hedefi"` card + `"Bugün ne harcadım?"` inline input in `WalletScreen.kt`, automatic spent reset on `renewalDayOfMonth` (keeping target fixed), and upgraded `WalletWidget.kt` with personal remaining budget, progress bar, and renewal/salary day countdowns.
  - Added official Instagram Graph API (`InstagramGraphApiClient`) and TikTok Display API v2 (`TikTokDisplayApiClient` with OAuth code exchange + auto token refresh), prioritized ahead of web readers & Apify, updated Settings UI, bumped to `v1.5` (`versionCode = 6`), and packaged `releases\MakApp-v1.5-debug.apk`.
  - Verified full `gradlew.bat testDebugUnitTest assembleDebug` (`BUILD SUCCESSFUL in 46s`, all unit tests passed, `releases\MakApp-v1.5-debug.apk` packaged).
- **Remaining / incomplete work:** None for Phase 2 / v1.2 release; optional cleanup of unused `WalletPlaceholderScreen.kt`.
- **Current implementation status:** Phase 1, Phase 2, and v1.2 in-app updater complete, building cleanly, and packaged for release.
- **Known errors or blockers:** None.
- **Exact next recommended step:** Install `releases\MakApp-v1.2-debug.apk` on an Android device to verify live Hane App Firestore credentials and future GitHub-hosted OTA update checks.
- **Important files to inspect when continuing:** `app/src/main/java/com/makapp/android/data/remote/HaneFirestoreClient.kt`, `app/src/main/java/com/makapp/android/data/remote/AppUpdateManager.kt`, `app/src/main/java/com/makapp/android/data/repository/WalletCalculator.kt`, `app/src/main/java/com/makapp/android/ui/wallet/WalletScreen.kt`, `app/src/main/java/com/makapp/android/ui/settings/SettingsScreen.kt`.
- **Tests still to be executed:** Manual/on-device verification with live Firebase Project ID & Web API Key against `hane_vaults/main_data` and OTA update flow.
