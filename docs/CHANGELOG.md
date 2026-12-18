# Changelog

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
