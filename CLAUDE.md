# CLAUDE.md

Project-specific guidance for this repository. The author's general rules — how to work, jj, vertical
module layout, TDD, what a test specifies, code style — live in `../CLAUDE.md` (the Programming
directory), which Claude Code loads alongside this file. This file says how they apply here.

## Overview

An Android app showing Sydney / NSW bus departure times, built on Transport for NSW (TfNSW) GTFS data. Static schedule data is bundled as a prebuilt SQLite database (refreshed from GitHub Releases), and live delays come from the TfNSW GTFS-Realtime feed.

The repo has two independent Gradle projects:
- `Learning/` — the Android app (this is the project you build/run; root `build.gradle.kts` and `settings.gradle.kts` live here, *not* at the repo root).
- `tools/gtfs-converter/` — a standalone JVM program that downloads the TfNSW GTFS bundle and produces the Room-compatible `gtfs.db.gz` published to GitHub Releases.

## Pushing: `jj push`

- **Push with `jj push [bookmark…]`** (`tools/dev/jj-push.nu`, behind a repo-level jj alias), run
  inside the dev shell (direnv, or `nix develop --command jj push …`) so Gradle finds its JDK. It
  refuses undescribed or empty commits, a working copy with changes, a bookmark the tests wouldn't
  cover, an unused import (ktlint), and a JVM test run that failed or ran nothing; then it runs `jj git push`. With no
  bookmarks it pushes those at `@-`. Raw `jj git push` asks for permission (`.claude/settings.json`).
  It runs the JVM tests only: a change to Room or Android code also needs the device tests first.
- **Push finished, tested changes unprompted**, moving the working bookmark and `main` to `@-`
  (fast-forward only — check `main@origin` is an ancestor; never force-push `main`).
- **After cloning, set the alias once.** jj never reads aliases from files inside a repo, so it
  lives in the repo-level config outside it:
  `jj config set --repo aliases.push '["util", "exec", "--", "bash", "-c", "exec nu \"$JJ_WORKSPACE_ROOT/tools/dev/jj-push.nu\" \"$@\"", "jj-push"]'`
- **For a problem worth a root-cause analysis, spin off the `deming` agent**
  (`.claude/agents/deming.md`) with the facts — what happened, measurements, what was tried.

## Commands

All app commands run from inside `Learning/`:

```bash
cd Learning
./gradlew assembleDebug          # build debug APK
./gradlew installDebug           # build + install on a connected device/emulator
./gradlew lint                   # Android lint
./gradlew testDebugUnitTest      # JVM unit tests, fast inner loop
./gradlew test                   # JVM unit tests, debug + release variants
./gradlew testDebugUnitTest --tests "com.example.learning.HomeViewModelTest"
./gradlew connectedDebugAndroidTest   # Room DB tests (needs device/emulator)
```

The converter has no wrapper of its own; borrow the app's:

```bash
Learning/gradlew -p tools/gtfs-converter test     # hermetic converter tests
cd tools/gtfs-converter && TFNSW_API_KEY=<key> gradle run    # build gtfs.db.gz locally
```

The dev scripts' own tests: `nu tools/dev/push-checks-test.nu`.

**Dev environment (Nix).** `flake.nix` provides a dev shell with Android Studio, the Android SDK, JDK 17 (sets `JAVA_HOME`, used by the Gradle CLI), and `kotlin-language-server`; `.envrc` (`use flake`) loads it via direnv. There is **no** `nix flake check` / hermetic build — Android + Gradle need network for dependency resolution, which the nix sandbox forbids.

**Gotchas.** The shell is zsh: an unquoted `$VAR` holding several paths is **not** split into
words, so pipe a file list (`grep -rlZ … | xargs -0 …`) rather than holding it. **`sed` is denied**
(`.claude/settings.json`): a line-number `sed` that misses still succeeds, and one shipped that way.
Edit files with the Edit tool, whose exact-text match fails loudly; unused imports go with
`ktlint --format` (`jj push` refuses them). Don't grep raw Gradle output for "Tests:" to decide
anything — an up-to-date test task runs nothing and prints nothing; use `--rerun`, or `jj push`,
which counts the result files. Measured (2026-11-28): JVM suite ~5 s warm (~30 s after a toolchain
change), the device tests 33–51 s (~63 s after one), a cold first build ~5 min. A loop much slower
than these is friction to fix.

**No device?** The dev shell's SDK includes the emulator and an API 35 image, so a throwaway headless
one works (needs `/dev/kvm`): `avdmanager create avd -n test -k 'system-images;android-35;google_apis_playstore;x86_64' -d pixel_6`,
then `emulator -avd test -no-window -no-audio -no-snapshot -gpu swiftshader_indirect`, wait for
`adb shell getprop sys.boot_completed` to read `1`, and run the connected tests.

## Secrets

`TRANSPORT_NSW_API_KEY` and the SDK path live in `Learning/local.properties` (gitignored — never commit it). The key is exposed to app code as `BuildConfig.TRANSPORT_NSW_API_KEY` via the secrets-gradle-plugin; the realtime repo (`realtime/GtfsRealtime.kt`) uses it to authenticate against the TfNSW realtime feed. The converter reads `TFNSW_API_KEY` from the environment instead.

## Architecture

### Module layout: where the app stands

**Every screen lives in its slice (2026-11-29).** Under `com.example.learning`, one way only (each
imports only those listed before it; `SliceDependenciesTest` fails otherwise, on a directory missing
from its list, and on a root file that isn't wiring):

- `designsystem` — the theme, `WonderHeader`, `BackHeader`, `LoadingScreen`, `EmptyScreen`
- `navigation` — `LatchedNavigationEvents`, used by every screen's ViewModel
- `platform` — the device seams (clock + `AGENCY_TIME_ZONE`, location + `LatLon`, foreground, files)
- `departures` — `TransitMode`, the undated timetable, `ServiceCalendar`, `departuresFrom`, GTFS
  time, `timeLabel`, `ModeRoundel`
- `trips` — a trip's stops: `TripsStore`, `TripsViewModel`, `TripsScreen`
- `stops` — globbed stops, `closestTo`; the stop picker (`PickStopStore`, its ViewModel and screen)
- `filters` — `TransitFilterOptions`, `applicableFilters`, `FilterSelection` (the committed and pinned
  filters, one per app), `FilterChipLabel`; the filter page (`FilterViewModel`, `FilterScreen`)
- `realtime` — the feed, its decoding, the merge onto departures
- `savedstops` — `SavedStopEntry` (the stored form), `SavedStop`; the saved-stops page
  (`SavedStopsStore`, its ViewModel and screen)
- `home` — the focused stop's departures: `HomeStore`, `HomeViewModel`, `HOMEScreen`
- `settings` — `SettingsSource`, the saved-stops JSON format
- `gtfsdb` — Room, database files, validation and bootstrap, the release download, the static
  repository and its fake: the app's half of the converter contract

The root holds only wiring (2026-11-29): `TransitInfo` (implements each slice's `…Store`),
`AppViewModelProvider` (with `homeViewModel`/`filterViewModel`, which tests call too), the app and
startup, `MainActivity` (routes and `HomeNavHost`). **How a screen joins its slice:** it takes
only what its slice or the ones beneath provide (`FilterViewModel` takes `FilterSelection` and a
flow). Where the implementation needs a slice above (the static DB in `gtfsdb`, `settings`), the
slice declares the interface and `TransitInfo`, the root's wiring, implements it
(`savedstops/SavedStopsStore`). The page takes its ViewModel and an `onNavigate(event)` callback, never
a `NavController` or a route; `HomeNavHost` builds the ViewModel inside the route's `composable { }`
(so it's scoped to that back-stack entry — the filter page's staging dies on Back) and maps each
event to a route. Its test moves with it. The state can't simply move down: reading a stop or a
saved stop needs `StaticGtfsSource`, which lives in `gtfsdb`, the top slice.
`tools/gtfs-converter/` is the model: a whole program whose only contract with the app is the
database it produces.

**Saved filter combos are stored by serial name**, so every `TransitFilterOptions` variant pins
its original `@SerialName`; `SavedStopsFormatTest` fails if a move or rename would lose them.

### Data flow (single direction)

```
Seams and data (platform, gtfsdb, realtime, settings)  →  TransitInfo (implements each slice's …Store)
    →  each slice's ViewModel  →  its screen  →  onNavigate  →  HomeNavHost (MainActivity)
```

- **`ApplicationRepos`** (`Application.kt`) is the manually-wired DI container, held by `LearningApplication`. There is no DI framework — dependencies are constructed by hand and passed down. `MainActivity` asks for location permission if it isn't already granted, then calls `repos.startup.start(locationGranted)` — on every creation, since `AppStartup` (application-scoped, idempotent) bootstraps only once. Without location the app still runs; the user searches for a stop. The UI shows `LoadingScreen` until `startup.loaded` flips true.
- **`TransitInfo`** (`TransitInfo.kt`) is the wiring that implements each slice's `…Store`, merging static schedule + realtime + location + settings into the `StateFlow`s the ViewModels consume. It owns the reactive pipeline: `currentMinute` ticks each minute; `closestBusStops`, `focusedBusStop`, `schedule` (the focused stop's undated timetable + `ServiceCalendar`), `filtersForBusStop` and `filterIndex` are all derived flows. Filters come from the whole timetable, never a page of departures. The realtime overlay is keyed by `(tripId, stopId)` and joined onto stitched departures as a nullable field (`StopTimesRecordWithRealtime`, via `withRealtime`) — null means "no realtime info yet", and only a trip's first (nearest) run gets it.
- **ViewModels** (one per screen, in its slice) are thin; they mostly re-expose their `…Store`'s flows and hold UI-local state (filter staging, search query). They're created via `AppViewModelProvider.Factory`.

### Navigation

Type-safe Compose Navigation with `@Serializable` route classes defined at the top of `MainActivity.kt` (`Home`, `Trips`, `PickStop`, `Filter`, `Saved`). `HomeNavHost` wires destinations and is the only
code that knows them; `NavController.resetTo()` is a helper for tab-style resets.

### Static GTFS database (Room)

- `gtfsdb/gtfsStaticDB.kt` defines all Room entities (matching GTFS files: agency, routes, calendar, calendar_dates, trips, stops, stop_times) plus `globbed_stops`, the DAO with hand-written join queries, and `GtfsDatabase`. Generated Room code lives under `app/build/generated/ksp/` (KSP).
- The DB is **not** built on-device. It ships prebuilt: each downloaded DB is its own numbered file in `files/gtfs/`, which Room opens in place. `GtfsDatabase.replaceWith` moves a fresh download in beside the current one, opens it, switches the instance, and closes and deletes the old one after a grace period (so in-flight reads finish); `getInstance` at startup opens the newest file and clears any others. The decisions — which file to open, which to remove, what to do with a pre-numbering download, what to name the next one — are plain functions in `gtfsdb/DatabaseFiles.kt`, tested on the JVM in `DatabaseFilesTest`; `GtfsDatabase` only carries them out. That Room opens, swaps and reads the files is tested on a device in `GtfsDatabaseSwapTest`. Schema version bumps use `fallbackToDestructiveMigration` (the DB is disposable, regenerated by the converter).
- **"Globbing"** groups physically-separate platform stops under one logical stop (e.g. all platforms of a train station). The converter derives `globbed_stops` from `parent_station`, then by parsing the place before the first comma — `"<Station Name>, Platform N"`, or `"<Place>, <Street>, Stand X"` when 2+ stops share the place — then identical full names (`createGlobbedStops`). Queries `COALESCE` the globbed id/name with the raw stop when a stop isn't globbed. `GlobbedStopRecord` is the app-level grouped representation.
- **Time handling**: GTFS times can exceed 24:00 (after-midnight services). All times are wall-clock `LocalDateTime`s in `AGENCY_TIME_ZONE` (Australia/Sydney, the feed's `agency_timezone`), never the phone's zone: the clock seam, realtime decoding and `ScheduledStopTime.on` all use it, and `on` counts offsets from GTFS's noon-minus-12h origin so the nights the clocks change come out right. A stop's timetable is held undated — `ScheduledStopTime`, one row per trip, timed by `parseGtfsOffset` as a `Duration` into its service day — and placed onto dates only on demand. `departuresFrom(from, calendar)` lazily stitches it into a time-ordered `Sequence<StopTimesRecord>` a calendar day at a time (each day = its own services' early rows + the previous days' past-24:00 rows, sorted), so `HomeViewModel` takes one page (`PAGE_SIZE`) and grows it as the list scrolls (`onScrolledTo`). Service dates come from the pre-materialised `service_dates` table (written by the converter, read via `GtfsDao.getAllServiceDates()` into a `ServiceCalendar`).

### Static DB sync and startup

`GtfsStaticRepository.syncGtfsDatabase` checks the latest GitHub Release of `CubeSeal/LearningAndroidApp`, compares `published_at` against a saved timestamp file, downloads the `.db.gz` asset, decompresses, verifies the SHA-256 embedded in the release notes, then calls `GtfsDatabase.replaceWith`. The release is produced daily by `.github/workflows/build-gtfs-db.yml` running the converter.

**Startup provisions then validates.** The DB is never bundled — it only arrives via `syncGtfsDatabase`. So `AppStartup` runs `bootstrapGtfs(validate, sync)`: if `validateGtfsDb` (schema + key invariants — tables non-empty, `service_dates` present) is already `Ok` the DB is trusted as-is; otherwise it force-downloads the latest release and re-validates. Only if it is *still* `Invalid` after that sync does it set `loadError`, so `MainActivity` shows an error screen and halts. The provision/validate decision lives in the pure `bootstrapGtfs` (tested in `BootstrapGtfsTest`); starting once, without location, and the error path are in `AppStartupTest`.

## Testing here

The general rules (TDD loop, what a test specifies, seams and fakes, humble objects) are in
`../CLAUDE.md`. This is how they apply to this codebase.

### Seams, fakes and device tests

- **The seams** are plain `interface`s (not `sealed`, so fakes can implement them): `StaticGtfsSource`, `RealtimeGtfsSource`, `LocationSource`, `SettingsSource`, `FileSource`, `ClockSource` (the minute tick; `FakeClockSource.advanceMinutes`), and `AppForegroundSource` (from `ProcessLifecycleOwner`; `FakeAppForegroundSource.moveToBackground()`/`moveToForeground()` — location and realtime only run in the foreground). Everything else is tested at its own API (`departuresFrom`, `bootstrapGtfs`, `toRealtimeTripInfo`). JVM tests use `FakeFileRepository`, never the disk.
- **Fakes live in `src/main`**, in the same file as their real counterparts (they ship in the release APK; `src/debug` is the escape hatch if that ever matters). `FakeAppContainer` stays in `Application.kt`.
- **Fakes compute from a world.** `FakeStaticGtfsSource(globbedStops, scheduledStopTimes, calendar)` derives every answer: `getGlobbedStopById` filters by id, `getGlobbedStopsByName` substring-matches, `getNClosestStops` ranks through `closestTo`, `getScheduledStopTimesByStop`/`getStopTimesByTripId` filter the stop-times. **Do NOT** bring back the old query-keyed maps (`stopsById`, `stopsByName`, `closest`, `stopTimesByStop`, `stopTimesByTrip`). To keep fake and real on one code path, `collateToGlobbedStopRecord`, `toScheduledStopTime`, `ScheduledStopTime.on(date)` and `closestTo` are top-level functions (in `gtfsdb`, `departures` and `stops`).
- **Determinism:** pin a fixed date and start `FakeClockSource` at it, so tests pass the same on the two days a year Sydney's clocks change. The one call-count assertion that is a behaviour: walking around doesn't re-download the realtime feeds (`FakeRealtimeSource.fetches`).
- **Device tests** (`src/androidTest/`, `@RunWith(AndroidJUnit4::class)`, Room built with `Room.inMemoryDatabaseBuilder` or on a file, given `ApplicationProvider`'s context) are only for what real SQLite through Room can show: the schema, real queries, opening and swapping database files. Keep them thin, with the decisions in JVM-tested Kotlin.
- **Harness traps:** `advanceUntilIdle()` doesn't run `backgroundScope` work (use `runCurrent()`), and `runTest`'s virtual time makes a `delay` grace period pass instantly.

### Humble objects: ViewModels own the UI

**ViewModels own all UI state and actions — composables are dumb renderers.** Tests drive ViewModels directly as plain JVM objects, never rendering Compose. **Persistent state = `StateFlow`; one-shot effects (snackbar, scroll-to-top) = `Channel(BUFFERED).receiveAsFlow()` exposed as `Flow`; navigation goes through `LatchedNavigationEvents`** (the same channel plus the latch that makes one gesture navigate once: `navigate`, or `navigateAfter` when an action must run first). Each screen collects these with `LaunchedEffect`; composables hold no decision state.

- **A test's only entry point is a ViewModel method; its only exits are a VM flow or an injected fake.** `TransitInfo` is wiring — construct it, hand it to the VMs, never read or call it again. Poking it skips logic that ships, such as the double-nav latch. (Calling `transitInfo.selectSavedStop` twice "works"; calling `SavedStopsViewModel.onSavedStopSelected` twice doesn't, because the first tap navigates away.)
- **Assert side effects at the fake, not the domain cache:** `fakeSettingsSource.savedStops` is what got persisted; `transitInfo.savedStops` is only the in-memory rebuild.
- **Cross-screen behaviour = two real ViewModels over one `TransitInfo`**, asserting on the destination's VM. Script the lifecycle beats the real screen emits (`onScreenResumed()` between two selections stands in for `ON_RESUME` after the round trip to Home) — part of the journey, not scaffolding to dodge the latch.
- **`TripsViewModel` takes typed args** (`tripId`, `stopId`, `date`), not a `SavedStateHandle`; `AppViewModelProvider.Factory` calls `toRoute()` and passes them, keeping it free of `Bundle`.

> **Do NOT** bring back: Robolectric, `ActivityScenario`, `createEmptyComposeRule`, `@Config(sdk=[34])` or `@RunWith(RobolectricTestRunner)` in `src/test/`; or any read or call of `TransitInfo` from a test.

**How VM tests are wired.** Each test class has **one `buildVm` helper returning a destructurable `TestDependencies`** — the VM plus every fake it was built over. The world is seeded from a shared default dataset (`standardDepartures`) and varied by parameter:

```kotlin
@get:Rule val rule = MainDispatcherRule()   // Dispatchers.Main = UnconfinedTestDispatcher

private data class TestDependencies(
    val vm: HomeViewModel,
    val gtfsStaticRepository: FakeStaticGtfsSource,
    val gtfsRealtimeRepository: FakeRealtimeSource,
    val locationRepository: FakeLocationSource,
    val settingsRepository: FakeSettingsSource,
)

private fun TestScope.buildVm(
    departures: List<StopTimesRecord> = standardDepartures,
    stops: List<GlobbedStopRecord> = listOf(stop),
    location: LatLon = stopLoc,
): TestDependencies { /* build fakes, TransitInfo(scope = backgroundScope), VM; return all */ }

@Test
fun test() = runTest(rule.dispatcher) {
    val (vm, _) = buildVm()
    vm.associatedStopTimes.test {           // Turbine
        assertEquals(2, awaitItem().size)
        vm.toggleFilterForBusStops(filter)
        assertEquals(1, awaitItem().size)
        cancelAndIgnoreRemainingEvents()
    }
}
```

Pass the same fake instance you assert on. Cross-VM tests build `TransitInfo` with the shared `buildTransitInfo` (`TestWiring.kt`), passing only the fakes they seed or assert on, and construct both VMs over it (see `HomeViewModelTest`'s `enabling following re-snaps to the closest stop`); every `buildVm` goes through it too, so a new seam is added in one place. `TransitInfo` takes `scope = backgroundScope` (cancelled at test end).

### Converter tests

The converter has its own hermetic tests: the input boundary is `GtfsRowSource` (`FileGtfsRowSource` in production, `InMemoryGtfsRowSource` in tests), and `buildDatabaseInto(conn, feeds)` builds into an in-memory `jdbc:sqlite::memory:` connection the test queries directly. Outside tests stays `main()`'s IO glue — the download and the `gh`-shelling release — checked by running it and inspecting the output DB.

## Code style here

Worked examples of the general style rules, to copy:

- **Behaviour on the type:** `TransitFilterOptions.typeRank`/`modeRank`/`filterLabel` replaced four free switch functions; `TransitMode` carries its own `rank` and `label`. The deliberate exception: `toFilterTab()` is an external `when` in `FilterViewModel.kt`, keeping a UI concept out of the domain file.
- **One protocol:** making `TransitFilterOptions` `Comparable` collapsed a `compareBy(…).thenBy{…}` chain in `HomeViewModel` and a `byLabel` comparator in `FilterPage.kt` to `.sorted()`.
- **Delete the redundant mechanism:** holding filter selection as shared state (now `FilterSelection`) deleted the `_filterSelection` `Channel` that used to carry it, whose buffering had been masking a bug; `syncKeepingCurrentOnFailure` replaced two try/catches.
- **Declaration order:** `FilterTabs.entries.filter { it in options }`; `TransitMode` lists `TRAIN` before `BUS` and carries an explicit `rank`.
- **Naming patterns:** a seam is `<Thing>Source`; a production implementation is named for its data's origin (`SystemClockSource`, `ProcessLifecycleForegroundSource`, `GtfsRealtimeRepository`) and its fake is `Fake<Interface>`; booleans read as predicates (`hasPermission`, `inForeground`, `pickupAllowed`); a fake's driver is a verb for the world changing (`advanceMinutes`, `changeLocation`, `goOffline`, `moveToBackground`). Android says foreground/background, GTFS says stop times and service dates, so the code does too.

## Conventions

- Domain/record data classes consumed by Compose are `@Immutable` and flat — joins and filtering are done in SQL (see DAO), not by nesting object graphs in Kotlin.
- All async work is coroutines + `Flow`. `TransitInfo` and repos expose `StateFlow`s started with `SharingStarted.Eagerly` or `WhileSubscribed`; screens collect with `collectAsStateWithLifecycle`.
- `testOptions.unitTests.isReturnDefaultValues = true` (`app/build.gradle.kts`) makes stubbed `android.*` calls (e.g. `Log`) return defaults in JVM tests.
- `.gitignore` ignores `/test/` (anchored) — the top-level GTFS sample-data dir only; an unanchored `test/` would also swallow `app/src/test`.
- `applicationId`/namespace is still the template default `com.example.learning`. `minSdk 24`, `compileSdk 36`, Java 11 with core library desugaring (for `java.time` on API 24).
- Dependencies are managed through the version catalog at `Learning/gradle/libs.versions.toml`.
