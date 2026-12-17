# MakApp — Project Context

## Project Overview

MakApp is a native Android personal studio application (Kotlin / Jetpack Compose) designed with a Dark Graphite editorial UI ("Unslop" design system) and Turkish copy.

- **Phase 1 (Implemented):** Social media analytics dashboard (YouTube, Instagram, TikTok), encrypted/local DataStore API settings, Room offline cache & daily snapshot history, periodic WorkManager background sync, and an Android Glance home screen widget (`SocialStatsWidget`).
- **Phase 2 (Planned):** Cüzdan (personal finance) integration synced with Hane App via Firebase.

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

- `core/` — Pure domain models (`PlatformType`, `ChannelStats`, `DailySnapshot`, `RecentVideo`, `SocialDashboardState`, `AppSettings`, `SyncResult`) and repository interfaces (`SocialRepository`, `SettingsRepository`).
- `data/` — Local Room database & DataStore preferences (`data/local/`), remote HTTP clients (`data/remote/`), repository synchronization/demo-seeding logic (`data/repository/`), and WorkManager worker/scheduler (`data/worker/`).
- `ui/` — Compose theme, tabular number formatting, 3-tab bottom navigation shell (`Sosyal`, `Cüzdan`, `Ayarlar`), ViewModels, interactive multi-series `Canvas` chart, and settings form.
- `widget/` — Glance responsive home screen widget, refresh action callback, receiver, and `WidgetRepositoryProvider` abstraction.
- Root wiring — `AppContainer`, `MakAppApplication`, and `MainActivity`.

## Directory Structure & Important Files

- `app/src/main/java/com/makapp/android/`
  - `AppContainer.kt` — Instantiates `MakAppDatabase`, `SettingsRepositoryImpl`, `YouTubeApiClient`, `ApifyApiClient`, `SocialRepositoryImpl`, and `WidgetSyncHook`.
  - `MakAppApplication.kt` — Implements `WidgetRepositoryProvider` and `SocialSyncWorkerProvider`; initializes `AppContainer` and schedules initial background sync on `Dispatchers.IO`.
  - `MainActivity.kt` — Enables edge-to-edge with dark system bar scrims (`#141415` status bar, `#0F0F10` nav bar), renders `MakAppTheme { MakAppApp(...) }`, wires `onScheduleSync`, and observes dashboard sync completion to update the Glance widget.
- `core/`
  - `core/model/SocialModels.kt`
  - `core/data/SocialRepository.kt`
  - `core/data/SettingsRepository.kt`
- `data/`
  - `data/local/Entities.kt`, `SocialDao.kt`, `MakAppDatabase.kt`, `SettingsRepositoryImpl.kt`
  - `data/remote/RemoteModels.kt`, `YouTubeApiClient.kt`, `ApifyApiClient.kt`
  - `data/repository/SocialRepositoryImpl.kt`
  - `data/worker/SocialSyncWorker.kt`, `SocialSyncScheduler.kt`
- `ui/`
  - `ui/MakAppApp.kt`
  - `ui/theme/Color.kt`, `Type.kt`, `Theme.kt`
  - `ui/common/Formatters.kt`
  - `ui/social/SocialViewModel.kt`, `SocialTrendChart.kt`, `SocialDashboardScreen.kt`
  - `ui/wallet/WalletPlaceholderScreen.kt`
  - `ui/settings/SettingsViewModel.kt`, `SettingsScreen.kt`
- `widget/`
  - `widget/WidgetRepositoryProvider.kt`, `SocialStatsWidget.kt`, `RefreshWidgetAction.kt`, `SocialStatsWidgetReceiver.kt`
- `res/`
  - `res/xml/social_stats_widget_info.xml`, `res/drawable/ic_widget_refresh.xml`, `res/values/strings.xml`, `res/values/themes.xml`
- `app/src/main/AndroidManifest.xml` — Registers `MakAppApplication`, `MainActivity`, and `SocialStatsWidgetReceiver` (`APPWIDGET_UPDATE`).
- `app/src/test/java/com/makapp/android/data/`
  - `ApiParsingTest.kt`, `SocialRepositoryTest.kt`

## Database Schema (Room `makapp.db`, version 1)

- `channel_stats` (PK: `platform`) — `handle`, `displayName`, `followers`, `totalViews`, `totalLikes`, `followerDelta`, `viewsDelta`, `likesDelta`, `updatedAtEpochMs`, `isDemo`
- `daily_snapshots` (PK: `dateIso`, `platform`) — `views`, `followers`, `likes`
- `recent_videos` (PK: `id`) — `platform`, `title`, `views`, `likes`, `comments`, `publishedAtEpochMs`, `url`

## API Integrations

- **YouTube Data API v3 (`YouTubeApiClient`):** Calls `channels`, `playlistItems`, and `videos` endpoints under `https://www.googleapis.com/youtube/v3` using user-supplied API key and channel ID (`UC...`), `@handle`, or username/URL.
- **Apify (`ApifyApiClient`):** Calls `run-sync-get-dataset-items` under `https://api.apify.com/v2` for `apify~instagram-profile-scraper` and `clockworks~tiktok-profile-scraper` using user-supplied Apify token and platform usernames.
- **Demo Mode:** When no platform credentials are configured, `SocialRepositoryImpl` seeds local Turkish demo data (`MakApp Stüdyo` / `@makappstudio`, 7-day snapshots, 6 videos) and clears demo rows automatically once real data is synced.

## Environment & Configuration Requirements

- `JAVA_HOME`: `C:\Program Files\Android\Android Studio\jbr`
- `ANDROID_HOME`: `C:\Users\MertAli\AppData\Local\Android\Sdk`
- API keys/tokens (YouTube API key, Apify token) are stored locally on-device in DataStore (`makapp_settings`) via the Ayarlar screen; none are bundled in source or `BuildConfig`.

## Current Development Status

- Phase 1 implementation, integration wiring, Unslop UI/widget audit, unit tests, and debug APK build are complete.
- Unit tests (`testDebugUnitTest`): 11/11 passed (0 failed, 0 skipped).
- Debug APK (`assembleDebug`): built at `app\build\outputs\apk\debug\app-debug.apk`.

## Known Bugs & Limitations

- Cüzdan tab (`WalletPlaceholderScreen`) is currently a Phase 2 placeholder with no Firebase or Hane App backend connection yet.
- Glance `TextStyle` does not expose `fontFeatureSettings`, so `tnum` tabular numerals apply in Compose UI screens (`MakAppTextStyles`) but cannot be set on Glance widget text nodes.
- Real API end-to-end sync requires user-supplied YouTube/Apify credentials at runtime; automated unit tests cover parsing and repository state transitions using fixtures/fakes.

## Pending Tasks & Next Steps

- Phase 2: Implement Cüzdan tab backed by Hane App Firebase synchronization (monthly income, monthly expense, card debts, remaining balance).
- Optional manual device verification: install `app-debug.apk` on an Android device/emulator to verify the Glance widget placement and live YouTube/Apify sync.

## Build, Test, and Deployment Commands

Run from repo root in Windows CMD:

```cmd
set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr&&set ANDROID_HOME=C:\Users\MertAli\AppData\Local\Android\Sdk&&gradlew.bat testDebugUnitTest assembleDebug
```

## Session Handoff

- **Completed this session:**
  - Created `AppContainer.kt` and wired `MakAppApplication.kt` (`WidgetRepositoryProvider`, `SocialSyncWorkerProvider`, non-blocking initial `SocialSyncScheduler.schedule`).
  - Updated `MainActivity.kt` with dark edge-to-edge system bars (`0xFF141415` / `0xFF0F0F10`), `MakAppTheme { MakAppApp(...) }`, WorkManager schedule callback, and post-sync Glance widget updates.
  - Registered `SocialStatsWidgetReceiver` in `AndroidManifest.xml` and added `widget_name` in `strings.xml`.
  - Audited `ui/**` and `widget/**` against Unslop rules (all checks passed).
  - Verified `gradlew.bat testDebugUnitTest assembleDebug` (11/11 unit tests passed) and `app\build\outputs\apk\debug\app-debug.apk` generated.
- **Remaining / incomplete work:** Phase 2 Cüzdan / Hane App Firebase sync.
- **Current implementation status:** Phase 1 complete and building cleanly.
- **Known errors or blockers:** None.
- **Exact next recommended step:** Design and implement Phase 2 Cüzdan / Hane App Firebase sync integration in `core/`, `data/`, and `ui/wallet/`.
- **Important files to inspect when continuing:** `app/src/main/java/com/makapp/android/AppContainer.kt`, `app/src/main/java/com/makapp/android/ui/MakAppApp.kt`, `app/src/main/java/com/makapp/android/ui/wallet/WalletPlaceholderScreen.kt`, `app/build.gradle.kts`.
- **Tests still to be executed:** Instrumentation / manual device test for Glance home screen widget and live YouTube/Apify credentials when testing on device.
