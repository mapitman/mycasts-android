# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Commands

```bash
./gradlew assembleDebug              # build the debug APK
./gradlew testDebugUnitTest          # run JVM unit tests (Robolectric)
./gradlew testDebugUnitTest --tests "com.bugzapperlabs.mycasts.playback.PlaybackControllerTest"  # single test class
./gradlew lintDebug                  # Android lint
./gradlew installDebug               # install to a connected device/emulator
```

`mise.toml` provides Java, Gradle, and the Android SDK command-line tools. On a new machine, run `mise install`, then `mise exec -- sdkmanager "platform-tools" "platforms;android-36" "build-tools;35.0.0"`.

CI (`.github/workflows/build.yml`) runs `./gradlew assembleDebug testDebugUnitTest lintDebug` on every push/PR to `main` — run the same before considering work done. There is no separate ktlint/detekt step; `lintDebug` is the only static check.

Unit tests for `:app` live under `app/src/test`; unit tests for `:core` live under `core/src/test` — both run on the JVM via Robolectric (`isIncludeAndroidResources = true`, so Android resources are usable in tests). Instrumented tests (`connectedAndroidTest` on a device) are limited to Room migration tests, now under `core/src/androidTest` (run with `./gradlew :core:connectedDebugAndroidTest`; CI runs them on an emulator in the `migration-tests` job). Their schema JSON lives in `core/schemas/com.bugzapperlabs.mycasts.data.local.AppDatabase/` and must include every version from 1 up, since `MigrationTestHelper` looks files up by the database class's current package — most feature testing happens in the Robolectric unit tests instead.

## Architecture

Two-module Android app: `:app` (the phone UI, playback, feed ingestion, downloads) and `:core` (an Android library module holding the Room database, repositories, and settings, shared with the Wear OS module planned in issues #276/#277). Kotlin, Jetpack Compose UI, Hilt DI, Room for persistence, Media3 for podcast playback. Package root: `com.bugzapperlabs.mycasts`.

**Navigation**: One `NavHost` in `MainActivity`, routes are plain strings (`"articleList/{feedId}"`, `"reader/{feedId}/{itemId}"`, etc.) — see the `composable(...)` blocks in `MainActivity.kt` for the full route table. Each screen package (`feedlist`, `articlelist`, `reader`, `queue`, `settings`, `addfeed`, `feedproperties`) follows Screen (Compose) + ViewModel (Hilt `@HiltViewModel`), with the ViewModel exposing a `StateFlow` of UI state.

**Data layer** (`:core`): Room database (`data/local/AppDatabase.kt`, entities `Category`, `Feed`, `FeedItem`, `QueueEntry`) accessed through DAOs, wrapped by `data/repository/FeedRepository.kt` and `QueueRepository.kt` — screens/viewmodels go through the repositories, not the DAOs directly. Multi-statement writes that must not interleave or half-apply (queue reordering/insert-at-end, backup restore) are `@Transaction` methods on the DAO itself (`QueueDao`, `BackupDao`), not sequences of separate DAO calls from a repository. Schema changes require a bump to `AppDatabase`'s `version` plus a matching entry in `data/local/Migrations.kt` (exported schemas live in `core/schemas/`, used by the Room migration instrumented tests). App settings (playback speed defaults, font size, streaming toggle, etc.) live in `data/settings/AppSettings.kt` / `SettingsDataStore.kt`, backed by Jetpack DataStore rather than Room. `SettingsDataStore` setters log and drop a failed write (a full disk) instead of throwing; only `restore` throws (issue #318). `QueueRepository` triggers downloads through the `QueueDownloadTrigger` interface (also in `:core`) rather than depending on the download subsystem directly, since that stays `:app`-only (WorkManager-based, not needed by a streaming-only Wear OS build) — `:app`'s `EnclosureDownloadRepository` implements it, bound in `di/WorkModule.kt`.

**Backups**: `data/backup/AppBackup.kt` is the manual JSON backup/restore (it deliberately omits the PodcastIndex API key/secret; restore keeps the device's own). `res/xml/data_extraction_rules.xml` governs Android Auto Backup/device transfer (cloud backup includes only the database, so the settings DataStore that holds that secret and downloaded episodes stay off it). Because a restore brings back download records without the files or WorkManager jobs, `EnclosureDownloadRepository.reconcileDownloadRecords` runs on every launch (from `MainActivity`) and clears records whose file is missing or whose in-progress download has no job.

**Feed ingestion**: `data/feed/FeedFetcher.kt` + `FeedParser.kt` fetch and parse RSS/Atom, `FeedUpdateEngine.kt` reconciles parsed results into the database, `refresh/FeedRefreshWorker.kt` (WorkManager) runs this periodically — scheduled from `MainActivity.onCreate` via `refresh/FeedRefreshScheduler.kt`, using the interval from `SettingsDataStore`. Untrusted input is size-capped and parsed without external entities via `data/feed/BoundedReads.kt` (`stringLimited`, `readBytesLimited`, `NoExternalEntitiesResolver`); route any new network or file read through it. `data/opml/` handles OPML import/export. `data/directory/FeedDirectory.kt` backs offline feed-directory search.

**Playback**: `playback/PlaybackController.kt` is a `@Singleton` that owns the Media3 `MediaController` connection to `playback/PlaybackService.kt` (a `MediaSessionService`), and exposes a single `PlaybackUiState` `StateFlow` consumed by both the persistent mini-player (`MiniPlayerBar`/`MiniPlayerViewModel`, shown from `MainActivity` whenever something is loaded and the reader isn't already showing that exact episode) and the reader's in-page player. `PlaybackController` also persists the "current" episode and last resume position through `SettingsDataStore` so playback state survives process death, and clears it on explicit stop or on natural completion (`Player.STATE_ENDED`). `StartPositionMediaSourceFactory` makes each item's saved position its default start position, so a native auto-advance starts there without a seek (issue #319).

**Wear sync**: `sync/` in `:core` wraps the Wearable Data Layer (`WearSyncClient`). The Next Up queue goes phone to watch at `/queue`; each device writes its own latest playback position at the single path `/position` (one DataItem per device, not per episode, so nothing accumulates; `isPositionPath` also accepts the old `/position/<itemId>` paths, which `PlayServicesWearSyncClient` deletes once per launch).

**Watch downloads**: the watch downloads episodes itself from `enclosureUrl` (`wear/download/`, issue #324); no file moves from the phone. `WearQueueSyncApplier` copies an existing row and changes only the synced fields, so watch-only fields survive a sync; it writes with `@Upsert` and deletes episodes absent from the snapshot (issue #328). Add a newly synced field to that `copy`. `WearDownloadRepository.sync()` (issue #325) keeps the first 5 of Next Up downloaded (Wi-Fi and charging) and removes what is no longer wanted; call it after anything that changes the queue or the cellular setting.

**Widget**: `widget/UnreadWidget.kt` is a Glance app widget showing per-feed unread counts; refreshed on app launch and after scheduled feed refreshes. Tapping a feed in the widget launches `MainActivity` with `WIDGET_FEED_ID_EXTRA` set, which is read in `onCreate` to pick the nav start destination.

**DI**: `:core`'s `di/DatabaseModule.kt` and `di/SettingsModule.kt` provide the Room database/DAOs and DataStore respectively. `:app`'s `di/NetworkModule.kt` and `di/WorkModule.kt` provide the OkHttp client and WorkManager configuration.

## Manual UI verification

Don't drive the UI yourself via `adb shell input tap`/screenshots to verify a change — scripting taps through screenshot coordinates is very token-intensive and brittle. Instead: build, install, and launch the app on the connected device (`./gradlew :app:installDebug` -- not bare `installDebug`, which also installs `:wear` under the same applicationId and overwrites the phone app -- then `adb shell monkey -p com.bugzapperlabs.mycasts.debug -c android.intent.category.LAUNCHER 1` -- debug builds carry a `.debug` applicationId suffix so they can coexist with a release-signed install, see "Releases" below), and hand back a numbered list of test steps for the user to perform themselves and report results.

## Releases

Tag pushes matching `vMAJOR.MINOR.PATCH` (e.g. `v1.2.3`) trigger `.github/workflows/release.yml`,
which builds a signed release APK, derives `versionName`/`versionCode` from the tag
(versionCode = major*10000 + minor*100 + patch -- keep minor/patch under 100; both `:app` and `:wear` read the same `-PreleaseVersionName`/`-PreleaseVersionCode` properties), and publishes a
GitHub Release with the APK attached and an auto-generated changelog. `scripts/generate-release-keystore.sh`
creates the signing keystore (wraps `keytool`, prompts for passwords). Signing uses that keystore
stored (base64) in the `RELEASE_KEYSTORE_BASE64` secret, decoded to a temp file at build time;
`RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` are the matching secrets --
`scripts/set-release-secrets.sh /path/to/keystore.jks` pushes all four via the `gh` CLI. Tags are
append-only -- never delete and re-push a release tag. Release builds are R8-minified and resource-shrunk (`isMinifyEnabled`/`isShrinkResources`); add keep rules to the module's `proguard-rules.pro` only for something a smoke test of the minified build shows breaking. Local `assembleRelease` without these env
vars builds an unsigned APK (succeeds, just not signed). Debug builds use applicationId
`com.bugzapperlabs.mycasts.debug` (vs. the release build's `com.bugzapperlabs.mycasts`) so a debug
install and a release-signed install can coexist on the same device instead of colliding at
install time over a signing-certificate mismatch.

## Conventions

- Non-obvious behavior is explained with a comment referencing the GitHub issue that drove it (e.g. `// issue #66`) — follow this pattern for new work rather than writing prose-only comments; it lets a reader trace *why* back to the originating issue.
- `strings.xml` has translations tracked in parallel under `values-de/es/fr/it/` — any new user-facing string needs an entry in all four alongside `values/strings.xml`.
- Feature work in this repo is scoped to one (or a coordinated pair of) GitHub issue(s) per branch/PR, with commit/PR titles following `<Summary> (issue #N)`.
