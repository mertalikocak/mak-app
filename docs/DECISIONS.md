# Architectural Decisions

### 2026-12-17 — Manual Dependency Injection via `AppContainer`

- **Decision:** Wire Phase 1 repositories, API clients, database, and `WidgetSyncHook` through a lightweight `AppContainer` owned by `MakAppApplication` instead of introducing Hilt/Dagger.
- **Reasoning:** Keeps build times fast, avoids extra annotation processing complexity beyond Room KSP, and exposes clean provider interfaces (`WidgetRepositoryProvider`, `SocialSyncWorkerProvider`) so `widget/` and `data/worker/` remain decoupled from the Application class.
- **Alternatives considered:** Hilt (`dagger.hilt.android`) or Koin.
- **Consequences and trade-offs:** ViewModels are constructed with explicit `ViewModelProvider.Factory` helpers in `MakAppApp.kt`. Re-evaluating Hilt/Koin remains straightforward if Phase 2 introduces deeper multi-feature dependency graphs.

### 2026-12-17 — Decoupled Provider Interfaces for Glance Widget & WorkManager Worker

- **Decision:** Use `WidgetRepositoryProvider` (in `widget/`) and `SocialSyncWorkerProvider` + `WidgetSyncHook` (in `data/worker/`) implemented on `MakAppApplication`, rather than importing `SocialStatsWidget` or `AppContainer` inside `data/` or `Application` inside `widget/`.
- **Reasoning:** Prevents circular dependencies between `data/`, `widget/`, and root app wiring, and keeps `SocialStatsWidget` safe when `applicationContext` is checked dynamically.
- **Alternatives considered:** Direct singleton access (`MakAppApplication.instance`) or `WorkManager` `WorkerFactory` injection.
- **Consequences and trade-offs:** `MakAppApplication` must implement both provider interfaces and initialize `AppContainer` in `onCreate()`.

### 2026-12-17 — Non-Blocking Background Scheduling & Reactive Widget Refresh

- **Decision:** Schedule initial `SocialSyncScheduler.schedule(...)` on a `SupervisorJob() + Dispatchers.IO` coroutine in `MakAppApplication.onCreate()`, and trigger `widgetSyncHook.onSynced(...)` from `MainActivity` whenever `observeDashboard()` completes a sync (`!isRefreshing` and `lastSyncedAtEpochMs` / `channels` changes) or `onScheduleSync` runs.
- **Reasoning:** Reading DataStore preferences on the main thread in `Application.onCreate()` can cause startup ANRs/strict-mode stalls. Observing dashboard emissions in `MainActivity` ensures manual refreshes, initial demo seeding, and settings saves all push updated numbers to the home screen widget without coupling `SocialViewModel` or `SettingsViewModel` directly to Glance.
- **Alternatives considered:** Calling `SocialStatsWidget().updateAll` inside `SocialRepositoryImpl` (which would couple `data/repository` to Android `Context` and Glance).
- **Consequences and trade-offs:** Keeps `SocialRepositoryImpl` unit-testable on the JVM without Android `Context` mocks.
