# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

An Android app showing Sydney / NSW bus departure times, built on Transport for NSW (TfNSW) GTFS data. Static schedule data is bundled as a prebuilt SQLite database (refreshed from GitHub Releases), and live delays come from the TfNSW GTFS-Realtime feed.

The repo has two independent Gradle projects:
- `Learning/` — the Android app (this is the project you build/run; root `build.gradle.kts` and `settings.gradle.kts` live here, *not* at the repo root).
- `tools/gtfs-converter/` — a standalone JVM program that downloads the TfNSW GTFS bundle and produces the Room-compatible `gtfs.db.gz` published to GitHub Releases.

## Version control: jj, not git

This repo is managed with [Jujutsu (`jj`)](https://jj-vcs.github.io/) on top of a git backend. Use `jj` commands (`jj st`, `jj diff`, `jj log`, `jj new`, `jj describe`), not `git` commands, for normal work. There is no "staging" — the working copy is itself a commit (`@`). Do not run `git commit`/`git add`.

- **Finish a change with `jj commit -m "…"`**, which describes it and starts the next in one step —
  not `jj describe` then `jj new`, where a second `jj new` leaves an empty, undescribed commit.
- **Push with `jj push [bookmark…]`** (`tools/dev/jj-push.nu`, behind a repo-level jj alias). It
  refuses undescribed or empty commits, a working copy with changes, a bookmark the tests wouldn't
  cover, and a JVM test run that failed or ran nothing; then it runs `jj git push`. With no
  bookmarks it pushes those at `@-`. Raw `jj git push` asks for permission (`.claude/settings.json`).
  It runs the JVM tests only: a change to Room or Android code also needs the device tests first.
- **After cloning, set the alias once.** jj never reads aliases from files inside a repo, so it
  lives in the repo-level config outside it:
  `jj config set --repo aliases.push '["util", "exec", "--", "bash", "-c", "exec nu \"$JJ_WORKSPACE_ROOT/tools/dev/jj-push.nu\" \"$@\"", "jj-push"]'`

## How to work here: improve the system, not just the code

This file is part of the development *system*. When working here surfaces a better way of working,
it goes into this file (as its own jj change) so the next session starts from it.

- **Check, don't predict.** If you don't know whether something fails, is slow, is unused or is safe,
  find out — run it, time it, grep it, read it — before saying so or building on it. A prediction
  is stated as one and then checked. (A claim that wall-clock fixtures failed on Sydney's
  clock-change days drove a plan before anyone ran them on that day; they passed.)
- **Friction is a signal, not an obstacle.** A slow loop, repeated rework or the same mistake twice
  means the system needs changing; don't work around it. Stop, find the root cause (Deming: the
  system produces the result — plan, do, study, act), remove the cause, and record the fix here.
  Device tests taking minutes per run was a sign that logic was living where only a device could
  reach it, not something to wait out.
- **For a problem worth it, spin off the `deming` agent** (`.claude/agents/deming.md`) with the
  facts — what happened, measurements, what was tried — and act on its root-cause analysis.
- **Prefer a fix that can't be forgotten.** In order: a tool or check that makes the mistake
  impossible or fails loudly (`jj push`, `jj commit`, a test), then a step tied to a named moment
  (before the next `@Test`, before `jj commit`), and a prose rule here only as the last resort. A
  slip that recurs after a prose rule means it needed one of the first two.
- **Before `jj commit`, re-read the change's diff for claims.** Every number and every "always",
  "never", "fails", "slow", "bug" or "few" in an added comment, test name or the description has a
  command that checked it, or is reworded as unmeasured.

## Commands

All app commands run from inside `Learning/`:

```bash
cd Learning
./gradlew assembleDebug          # build debug APK
./gradlew installDebug           # build + install on a connected device/emulator
./gradlew lint                   # Android lint
./gradlew test                   # JVM unit tests (app/src/test)
./gradlew connectedAndroidTest   # instrumented tests (needs device/emulator)

# run a single unit test
./gradlew test --tests "com.example.learning.ExampleUnitTest.someMethod"
```

The GTFS converter is a separate project with its own wrapper-less Gradle setup:

```bash
cd tools/gtfs-converter
TFNSW_API_KEY=<key> gradle run    # downloads GTFS, builds gtfs.db.gz locally
```

### Dev environment (Nix)

`flake.nix` provides a dev shell with Android Studio, the Android SDK, JDK 17 (sets `JAVA_HOME`, used by the Gradle CLI), and `kotlin-language-server`; `.envrc` (`use flake`) loads it via direnv. The SDK path and `TRANSPORT_NSW_API_KEY` live in `Learning/local.properties` (gitignored — never commit it).

## Secrets

`TRANSPORT_NSW_API_KEY` in `local.properties` is exposed to app code as `BuildConfig.TRANSPORT_NSW_API_KEY` via the secrets-gradle-plugin. The realtime repo (`repos/GTFSRealtime.kt`) reads it to authenticate against the TfNSW realtime feed. The converter reads `TFNSW_API_KEY` from the environment instead.

## Architecture

### Module layout: vertical, not horizontal

The author's standing rule for every project: **group code by what it does, not by what kind of
thing it is.** From Gabriella Gonzalez's
[module organization guidelines](https://www.haskellforall.com/2021/05/module-organization-guidelines-for.html):
a *vertical* module holds one area of functionality whole — its types, logic, errors and
rendering — while a *horizontal* one holds one kind of code for everything (`Types`, `Constants`,
`Lib`). Her reasons, which hold here too: vertical modules can be split off as their own package or
program, a change lands in one module instead of touching every one, and the build only redoes what
depends on the change. Horizontal modules are so coupled that no subset is useful on its own.

**The test for a package: could it be lifted out as its own Gradle module or program** with only
its own code and the slices it imports? `tools/gtfs-converter/` is the model — a whole program
whose only contract with the app is the database it produces.

- **Name a package for a piece of the domain** (`departures`, `realtime`, `stops`), never for a
  kind of code (`repos`, `db`, `ui`, `models`, `types`, `utils`, `constants`, `helpers`).
- **A slice owns everything for its job:** its records, its `<Thing>Source` seam with the real
  implementation and the fake, its Room pieces, its ViewModel and its screen. Layering
  (data → ViewModel → composable, below) still holds — *inside* each slice, as files, not as
  top-level packages.
- **Slices depend on each other one way.** No cycles between packages; if two slices need each
  other, the shared part is a third slice or belongs to one of them.
- **Code shared by several slices is a slice of its own**, named for what it is — the platform
  seams (clock, location, foreground, files), the design system (theme, headers, loading/empty
  screens) — not a grab-bag `common`/`shared`.
- **Expose little.** What other slices don't use is `internal` or `private`.
- **The app root is the thin `main`:** `Application.kt` wiring, `AppStartup`, `MainActivity`'s
  navigation and `AppViewModelProvider` compose the slices and hold no domain logic of their own.
- Tests mirror the slice they test.

**Where the app stands (2026-11-28): horizontal.** Packages are `repos/`, `db/`, `ui/` and a root
holding every ViewModel, and the symptoms are the ones Gonzalez describes:
`repos/GTFSStatic.kt` mixes coordinates, transit modes, timetable stitching, stop ranking,
database validation, startup bootstrap, the GitHub release location and the repository;
`TransitInfo.kt` holds filters, saved stops and the realtime merge besides the pipeline; and
`repos/Settings.kt` imports `SavedStopEntry`/`TransitFilterOptions` from the root while the root
imports `repos` — a package cycle.

The slices it is heading toward (a proposal, to revise as moves show better seams):
`departures` (undated timetable, `ServiceCalendar`, `departuresFrom`, GTFS time),
`stops` (globbed stops, `closestTo`, search, the pick-stop screen), `realtime` (the feed, decoding,
the merge), `filters` (`TransitFilterOptions`, the filter screen), `savedstops`, `trips`,
`gtfsdb` (Room schema, database files, validation, release download — the app's half of the
converter contract), `platform` (the device seams) and `designsystem`; `TransitInfo` shrinks to
the orchestration that joins them.

**Move toward it as you go, not in one rewrite.** When a change touches misplaced code, the
refactor step moves that code into its slice; each move is its own behaviour-preserving jj change
with the tests green. New code goes straight into its slice — never into `repos/`, `db/` or `ui/`.

### Data flow (single direction)

```
Repositories (repos/, db/)  →  TransitInfo  →  ViewModels  →  Compose screens (ui/)
```

- **`ApplicationRepos`** (`Application.kt`) is the manually-wired DI container, held by `LearningApplication`. There is no DI framework — dependencies are constructed by hand and passed down. `MainActivity` asks for location permission if it isn't already granted, then calls `repos.startup.start(locationGranted)` — on every creation, since `AppStartup` (application-scoped, idempotent) bootstraps only once. Without location the app still runs; the user searches for a stop. The UI shows `LoadingScreen` until `startup.loaded` flips true.
- **`TransitInfo`** (`TransitInfo.kt`) is the domain layer that merges static schedule + realtime + location + settings into `StateFlow`s that ViewModels consume. It owns the reactive pipeline: `currentMinute` ticks each minute; `closestBusStops`, `focusedBusStop`, `schedule` (the focused stop's undated timetable + `ServiceCalendar`), `filtersForBusStop` and `filterIndex` are all derived flows. Filters come from the whole timetable, never a page of departures. The realtime overlay is keyed by `(tripId, stopId)` and joined onto stitched departures as a nullable field (`StopTimesRecordWithRealtime`, via `withRealtime`) — null means "no realtime info yet", and only a trip's first (nearest) run gets it.
- **ViewModels** (`HomeViewModel`, `PickStopViewModel`, `TripsViewModel`) are thin; they mostly re-expose `TransitInfo` flows and hold UI-local state (filter selection, search query). They're created via `AppViewModelProvider.Factory`.

### Navigation

Type-safe Compose Navigation with `@Serializable` route classes defined at the top of `MainActivity.kt` (`Home`, `Trips`, `PickStop`). `HomeNavHost` wires destinations; `NavController.resetTo()` is a helper for tab-style resets.

### Static GTFS database (Room)

- `db/gtfsStaticDB.kt` defines all Room entities (matching GTFS files: agency, routes, calendar, calendar_dates, trips, stops, stop_times) plus `globbed_stops`, the DAO with hand-written join queries, and `GtfsDatabase`. Generated Room code lives under `app/build/generated/ksp/` (KSP).
- The DB is **not** built on-device. It ships prebuilt: each downloaded DB is its own numbered file in `files/gtfs/`, which Room opens in place. `GtfsDatabase.replaceWith` moves a fresh download in beside the current one, opens it, switches the instance, and closes and deletes the old one after a grace period (so in-flight reads finish); `getInstance` at startup opens the newest file and clears any others. The decisions — which file to open, which to remove, what to do with a pre-numbering download, what to name the next one — are plain functions in `db/DatabaseFiles.kt`, tested on the JVM in `DatabaseFilesTest`; `GtfsDatabase` only carries them out. That Room opens, swaps and reads the files is tested on a device in `GtfsDatabaseSwapTest`. Schema version bumps use `fallbackToDestructiveMigration` (the DB is disposable, regenerated by the converter).
- **"Globbing"** groups physically-separate platform stops under one logical stop (e.g. all platforms of a train station). The converter derives `globbed_stops` from `parent_station`, then by parsing the place before the first comma — `"<Station Name>, Platform N"`, or `"<Place>, <Street>, Stand X"` when 2+ stops share the place — then identical full names (`createGlobbedStops`). Queries `COALESCE` the globbed id/name with the raw stop when a stop isn't globbed. `GlobbedStopRecord` is the app-level grouped representation.
- **Time handling**: GTFS times can exceed 24:00 (after-midnight services). All times are wall-clock `LocalDateTime`s in `AGENCY_TIME_ZONE` (Australia/Sydney, the feed's `agency_timezone`), never the phone's zone: the clock seam, realtime decoding and `ScheduledStopTime.on` all use it, and `on` counts offsets from GTFS's noon-minus-12h origin so the nights the clocks change come out right. A stop's timetable is held undated — `ScheduledStopTime`, one row per trip, timed by `parseGtfsOffset` as a `Duration` into its service day — and placed onto dates only on demand. `departuresFrom(from, calendar)` lazily stitches it into a time-ordered `Sequence<StopTimesRecord>` a calendar day at a time (each day = its own services' early rows + the previous days' past-24:00 rows, sorted), so `HomeViewModel` takes one page (`PAGE_SIZE`) and grows it as the list scrolls (`onScrolledTo`). Service dates come from the pre-materialised `service_dates` table (written by the converter, read via `GtfsDao.getAllServiceDates()` into a `ServiceCalendar`).

### Static DB sync

`GtfsStaticRepository.syncGtfsDatabase` checks the latest GitHub Release of `CubeSeal/LearningAndroidApp`, compares `published_at` against a saved timestamp file, downloads the `.db.gz` asset, decompresses, verifies the SHA-256 embedded in the release notes, then calls `GtfsDatabase.replaceWith`. The release is produced daily by `.github/workflows/build-gtfs-db.yml` running the converter.

## Testing

JVM unit tests run through Gradle inside the Nix dev shell (which provides JDK 17 + `JAVA_HOME`). There is **no** `nix flake check` / hermetic build — Android + Gradle need network for dependency resolution, which the nix sandbox forbids, so tests are run via the dev shell by design.

```bash
cd Learning
./gradlew testDebugUnitTest                                         # fast inner loop
./gradlew test                                                      # debug + release variants
./gradlew testDebugUnitTest --tests "com.example.learning.HomeViewModelTest"
./gradlew connectedDebugAndroidTest                                 # Room DB tests (needs device)
```

The dev scripts' own tests: `nu tools/dev/push-checks-test.nu`.

The shell is zsh: an unquoted `$VAR` holding several paths is **not** split into words, so pass
paths inline or use an array. Don't grep raw Gradle output for "Tests:" to decide anything — an
up-to-date test task runs nothing and prints nothing; use `--rerun`, or `jj push`, which counts the
result files. Measured (2026-11-28): JVM suite ~5 s warm (~30 s after a toolchain change), the
device tests 33–51 s (~63 s after one), a cold first build ~5 min. A loop much slower than these is friction to fix.

No device? The dev shell's SDK includes the emulator and an API 35 image, so a throwaway headless
one works (needs `/dev/kvm`): `avdmanager create avd -n test -k 'system-images;android-35;google_apis_playstore;x86_64' -d pixel_6`,
then `emulator -avd test -no-window -no-audio -no-snapshot -gpu swiftshader_indirect`, wait for
`adb shell getprop sys.boot_completed` to read `1`, and run the connected tests.

The **humble-object** regime below applies to the **app** (`Learning/`). The converter (`tools/gtfs-converter/`) has its **own hermetic tests** for the build pipeline: the input IO boundary is the `GtfsRowSource` interface (`FileGtfsRowSource` reads CSVs in production; `InMemoryGtfsRowSource` is the test fake), and `buildDatabaseInto(conn, feeds)` builds into an in-memory `jdbc:sqlite::memory:` connection the test queries directly — so the merge/prefix/glob behaviour is asserted state-based with no files. Run them with `Learning/gradlew -p tools/gtfs-converter test` (the converter has no wrapper of its own; borrow the app's). What stays **outside** tests is `main()`'s IO glue — the network download and the `gh`-shelling release — verified manually by running it (`TFNSW_API_KEY=<key> gradle run`) and inspecting the output DB.

### The TDD loop: red, green, **refactor**

Every change is red → green → refactor, and the refactor step is not optional: a change isn't
done, or described as a jj change, until it has had a refactor pass. (The `tdd` skill has the
general method; this is how it applies here.)

- **Test list first, then one test at a time.** Before any test, list the behaviours the change
  should have (and the existing ones it must not break), and show it when the change isn't trivial.
  The behaviour is the user's to specify: if the intent is unclear, ask rather than invent it. Then
  turn **one** item into a test and take it all the way round the loop before writing the next —
  writing several tests up front and making them pass in turn is the batching Beck warns against.
  Make it visible: before writing a test, say which item it is ("test 2 of 4: …"), and quote its
  red failure line before the next `@Test` is written. A guard test is its own loop too, checked
  red by breaking the code it guards.
- **Red, for the right reason.** Run the new test and read the failure: it should fail on the
  behaviour it specifies, not on setup. Prefer a behavioural red to a compile error — add the new
  parameter or type with no behaviour first, then watch the assertion fail. A test added to pin
  behaviour that already passes is checked by temporarily reverting the fix and seeing it go red.
  Expected values are worked out independently — by hand, as literals — never computed with the
  production code under test or copied from its output; that makes the test agree with whatever
  the code does.
- **Green, simply.** The smallest change that passes, with no tidying mixed in ("make it run,
  *then* make it right").
- **Refactor, across everything the change touched** — production code *and* tests, keeping every
  test green. Apply the code style philosophy below: delete the redundant mechanism (a second
  copy of logic you just wrote is the commonest smell — `syncKeepingCurrentOnFailure` replaced two
  try/catches), put behaviour on the type, name things per the naming rule, fold duplicated test
  fixtures into one helper (`realtimeForTrip100`), and fix any comments and `CLAUDE.md` text the
  change made stale. Carry it through code the change touched, not the whole codebase.
- **A refactor doesn't change behaviour or tests' meaning.** If it does (e.g. it starts letting
  cancellation through), that's a behaviour change: give it its own failing test first.
- **When a test fails unexpectedly, ask whether it's the code or the harness** before changing
  code — e.g. `advanceUntilIdle()` doesn't run `backgroundScope` work (use `runCurrent()`), and
  `runTest`'s virtual time makes a `delay` grace period pass instantly.

### What a test specifies

- **A test states a behaviour someone cares about, and its name says it** in the domain's words:
  `a trip opens scrolled to the stop you tapped`, not `scrollTarget points at the focused stop's row
  index`. No "operation" tests — `onX updates x`, `field defaults to false`, set-membership checks —
  that only restate an assignment; they pin the code's shape, so they break on refactors and catch
  nothing. One behaviour gets one test, not one per internal step of computing it.
- **Tests are deterministic.** No wall-clock time in a test or fixture (`LocalDateTime.now()`,
  `LocalDate.now()`): pin a fixed date and start `FakeClockSource` at it, so a test passes or
  fails the same way on any day — including the two a year Sydney's clocks change.
- **Counting calls on a fake is for a cost at a real boundary only** — "walking around doesn't
  re-download the realtime feeds" (`FakeRealtimeSource.fetches`) is a behaviour, because the call
  *is* the cost. Elsewhere assert what the user would see, not how many times something was asked.

### Seams, real things and device tests

Add a seam (a `<Thing>Source` interface with a fake) only where the real thing is **slow,
nondeterministic or unreachable on the JVM**: network, GPS, the clock, the app lifecycle, the
settings DataStore. Everywhere else test against the real thing — plain Kotlin at its own API
(`departuresFrom`, `bootstrapGtfs`, `toRealtimeTripInfo`). File reads and writes go through the
`FileSource` seam, and JVM tests use `FakeFileRepository` rather than touching the disk, so the suite
stays fast; only device tests that open real SQLite files write to disk.
Seams stay narrow, and a fake models its boundary's behaviour over a small world; it never
re-implements a library (SQL, Room, the file system). When logic would otherwise have to be
written twice — once in SQL, once in a fake — move it into one Kotlin function both call.

Device tests (`src/androidTest/`, `@RunWith(AndroidJUnit4::class)`, Room built with
`Room.inMemoryDatabaseBuilder` or on a file, given `ApplicationProvider`'s context) are for what only real SQLite
through Room can show: the schema, real queries, opening and swapping database files. Keep them
thin, with the decisions around them in JVM-tested Kotlin — they take minutes, so they can't drive
a red-green loop.

### Test boundary rule (humble-object regime)

**ViewModels own all UI state and actions — composables are dumb renderers.** The test drives ViewModels directly as plain JVM objects, never rendering any Compose UI. Robolectric is gone.

**Persistent state = `StateFlow`; one-shot effects (snackbar, scroll-to-top) = `Channel(BUFFERED).receiveAsFlow()` exposed as `Flow`; navigation goes through `LatchedNavigationEvents`, the same channel plus the latch that makes one gesture navigate once (`navigate`, or `navigateAfter` when an action must run first).** Each screen's composable collects these with `LaunchedEffect` and applies them to the NavController or local Compose state. Composables hold no decision state.

**A test's only entry point is a ViewModel method; its only exits are a VM flow or an injected fake.** `TransitInfo` is *wiring* — construct it, hand it to the VMs, then never read or call it again. Poking it skips VM logic that actually ships: the double-nav latch (`LatchedNavigationEvents`), `applyFilters`' pinning of the filter row. Calling `transitInfo.selectSavedStop` twice in a row "works"; calling `SavedStopsViewModel.onSavedStopSelected` twice does not, because on the real screen the first tap navigates away. Driving the domain layer directly hides that.

**Assert side effects at the fake, not the domain cache.** `fakeSettingsSource.savedStops` is what actually got persisted (`SavedStopEntry`, `combos: List<List<…>>`); `transitInfo.savedStops` is only the hydrated in-memory rebuild, so asserting there passes even if nothing reached the seam.

**Cross-screen behaviour = two real ViewModels sharing one `TransitInfo`.** A saved-stop tap landing on Home is tested by constructing both `SavedStopsViewModel` and `HomeViewModel` over the same `TransitInfo` and asserting on the *Home* VM's flows. **Script the lifecycle beats the real screen would emit** — `onScreenResumed()` between two selections stands in for the composable's `ON_RESUME` forwarding after the round trip to Home. That call is part of the user's journey, not scaffolding to dodge the latch.

> **Do NOT** (anti-patterns that must not come back):
> - Re-introduce Robolectric / `ActivityScenario` / `createEmptyComposeRule` in `src/test/` — the point of humble objects is that this is no longer needed.
> - Read or call `TransitInfo` from a test — no `transitInfo.someFlow.value`, no `transitInfo.selectSavedStop(…)`. Unconditional, not just inside Compose: go through the VM that owns the action and assert on a VM flow or the fake.
> - Add `@Config(sdk=[34])` / `@RunWith(RobolectricTestRunner)` anywhere in `src/test/`.

**How VM tests are wired.** Each test class has **one `buildVm` helper returning a destructurable `TestDependencies`** — the VM plus every fake it was built over, so a test can drive the fakes and assert on them without hand-rolling the wiring. The world is seeded from a shared default dataset (`standardDepartures`) and varied by parameter (`departures`, `stops`, `location`):

```kotlin
// MainDispatcherRule sets Dispatchers.Main to UnconfinedTestDispatcher — viewModelScope uses it.
@get:Rule val rule = MainDispatcherRule()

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
    val (vm, _) = buildVm()                 // destructure only what the test needs
    // StateFlow values are immediately available; use Turbine for flow assertions:
    vm.associatedStopTimes.test {
        assertEquals(2, awaitItem().size)
        vm.toggleFilterForBusStops(filter)
        assertEquals(1, awaitItem().size)
        cancelAndIgnoreRemainingEvents()
    }
}
```

Pass the same fake instance you assert on — don't build a second one inside the helper. For a side effect, destructure the relevant fake (`val (vm, _, _, _, fakeSettingsSource) = buildVm()`) and Turbine it. `buildVm` returns a single VM, so **cross-VM tests build `TransitInfo` themselves** with the shared `buildTransitInfo` (`TestWiring.kt`), passing only the fakes they seed or assert on (the rest default to an empty world), and construct both VMs over it (see `HomeViewModelTest`'s `enabling following re-snaps to the closest stop`). Every `buildVm` goes through it too, so a new seam is added in one place.

`TransitInfo` takes `scope = backgroundScope` (cancelled at test end — no resource leaks). `viewModelScope` uses `Dispatchers.Main` (set to `UnconfinedTestDispatcher` by the rule, so coroutines run eagerly without explicit advancement).

**Fakes live in `src/main`, not `src/test`.** `Fake*Source` classes are colocated in `repos/*.kt` alongside their real counterparts. They ship in the release APK; `src/debug` is the escape hatch if that ever matters. `FakeAppContainer` stays in `Application.kt` for the `AppContainer` seam (still selectable for any manual UI smoke testing).

The repo seams are plain `interface`s — `StaticGtfsSource`, `RealtimeGtfsSource`, `LocationSource`, `SettingsSource`, `ClockSource` (the minute tick; `FakeClockSource.advanceMinutes` moves time forward in tests), and `AppForegroundSource` (foreground/background from `ProcessLifecycleOwner`; `FakeAppForegroundSource.moveToBackground()`/`moveToForeground()` in tests — location and realtime only run in the foreground). Use plain interfaces, not `sealed interface`, so fakes can implement them.

**Fakes model behaviour over a dataset — they are NOT canned-response lookup tables.** A fake is seeded with a small *world* (`FakeStaticGtfsSource(globbedStops, scheduledStopTimes, calendar)` — a list of real stops, a list of real undated stop-times, and the calendar of days their services run) and each method **computes** its answer from that world exactly as production would: `getGlobbedStopById` filters by id, `getGlobbedStopsByName` does a name-substring match, `getNClosestStops` ranks through `closestTo` (the same function the real repository uses, over every stop it reads once per database), `getScheduledStopTimesByStop` and `getStopTimesByTripId` filter the stop-times list (the latter placing them on the asked-for date). This is a deliberate move for strict TDD:

> **Do NOT** seed a fake with maps keyed by the exact query params it will be asked (the old `stopsById` / `stopsByName` / `closest` / `stopTimesByStop` / `stopTimesByTrip` shape). That makes a method a one-line `map[key]` return, so the test only asserts "the fake gives back what I stuffed in" — it's tautological, exercises no real logic (distance sort, name search, id join), and silently couples the test to the query shape. Seed a **realistic dataset** and let the fake derive answers, so the test drives genuine behaviour and can't cheat.

To keep the fake honest, the conversion helpers `collateToGlobbedStopRecord`, `toScheduledStopTime`, `ScheduledStopTime.on(date)` and the ranking `closestTo` are **top-level functions** in `GTFSStatic.kt` (lifted out of the real repository's private methods), so the real repo and the fake collate GTFS rows into domain records through the same code path rather than two hand-kept-in-sync copies.

**TripsViewModel takes explicit typed args** (`tripId`, `stopId`, `date`) rather than a `SavedStateHandle` — `AppViewModelProvider.Factory` calls `savedStateHandle.toRoute()` and passes the parsed values. This keeps `TripsViewModel` free of Android `Bundle` deps and fully JVM-testable.

**Startup provisions then validates.** The DB is never bundled — it only arrives via `syncGtfsDatabase` (downloads the latest GitHub release). So `AppStartup` runs `bootstrapGtfs(validate, sync)`: if `validateGtfsDb` (schema + key invariants — tables non-empty, `service_dates` present) is already `Ok` the DB is trusted as-is; otherwise it force-downloads the latest release and re-validates. Only if it is *still* `Invalid` after that sync does it set `loadError`, so `MainActivity` shows an error screen and halts. The provision/validate decision lives in the pure `bootstrapGtfs` seam (tested in `BootstrapGtfsTest`); starting once, without location, and the error path are in `AppStartupTest`.

- `testOptions.unitTests.isReturnDefaultValues = true` (`app/build.gradle.kts`) makes stubbed `android.*` calls (e.g. `Log`) return defaults instead of throwing in JVM tests.
- `.gitignore` ignores `/test/` (anchored) — the top-level GTFS sample-data dir only; an unanchored `test/` would also swallow `app/src/test`.

## Code style philosophy

These are the author's standing preferences. They routinely override "smaller diff" and "that's how
it was already written" — a refactor is expected to carry them through the code it touches, not just
add to it. The `TransitFilterOptions` filter hierarchy is the worked example of all five.

**Metadata and behaviour live on the type, not in an external `when`.** A free
`(SealedType) -> X` function that switches over the variants is a dispatch table that has to be kept
in sync with the type by hand. Prefer an abstract member overridden on each variant, so the value is
declared next to the data it reads. `TransitFilterOptions.typeRank` / `modeRank` / `filterLabel`
replaced four such free functions (`filterTypeRank`, `filterModeRank`, `filterLabel`,
`filterCategoryOf`); `TransitMode` carries its own `rank` and `label` on the enum constant. Only
break this to keep a layer clean — `toFilterTab()` is a deliberate exception, an external `when` in
`FilterViewModel.kt` so a UI concept stays out of the domain file.

**One protocol, trivial call sites.** Implement the standard interface once and every ad-hoc helper
built at a call site dies. Making `TransitFilterOptions` `Comparable` collapsed
`compareBy(filterTypeRank, filterModeRank).thenBy { … }.thenBy { … }` in `HomeViewModel` *and* a
private `byLabel` comparator in `FilterPage.kt` to `.sorted()` in both places. When adding a key to
such a protocol, check it fully subsumes what the call sites were doing — a partial `compareTo`
silently drops ordering the old comparators had.

**Delete the redundant mechanism.** Where two things compute the same result, one goes; don't
relocate machinery, remove it. Filter selection moving into `TransitInfo` deleted the
`_filterSelection` `Channel` and its collector, because `selectSavedStop` could then just call
`applyFilters`. Two mechanisms for one piece of state is also a correctness smell: the channel was
load-bearing by accident, its buffering masking that `HomeViewModel.init` cleared the filters a
saved-stop combo had just applied.

**Structure over prose.** Comments earn their place by saying *why*, not restating *what* the code
now shows. Encoding the filter hierarchy as ranks made the doc blocks describing that hierarchy
redundant, so they were deleted rather than kept in sync. Deleted comments stay deleted — don't
reintroduce them when renaming the thing they described.

**Declaration order is the source of truth for anything ordered.** Derive ordered collections by
filtering the declaration (`FilterTabs.entries.filter { it in options }`), never from the incidental
encounter order of a `Set` or a `groupBy`'s keys. Enum constants are ordered deliberately —
`TransitMode` lists `TRAIN` before `BUS` — and carry an explicit `rank` rather than leaning on
`ordinal`, so the ordering survives someone reordering the constants.

**Names err towards too descriptive, never too terse or cute.** A name that is both terse and
descriptive is ideal; when the two pull apart, take the longer, plainer one. Use the platform's or
the domain's own word rather than an invented one: Android says foreground/background, so the seam
is `AppForegroundSource.inForeground`, not "visibility"; GTFS says stop times and service dates, so
the code does too. Then fit the patterns the codebase already has:

- A seam is a `<Thing>Source` interface (`ClockSource`, `LocationSource`, `AppForegroundSource`).
- A production implementation is named for where its data comes from (`SystemClockSource`,
  `ProcessLifecycleForegroundSource`, `GtfsRealtimeRepository`); its fake is `Fake<Interface>`.
- Boolean state reads as a predicate (`hasPermission`, `inForeground`, `pickupAllowed`).
- A fake's driver is a verb for the world changing (`advanceMinutes`, `changeLocation`,
  `goOffline`, `moveToBackground`), not a setter.

## Conventions

- Domain/record data classes consumed by Compose are annotated `@Immutable`. Keep them flat — joins and filtering are done in SQL (see DAO) rather than by nesting/mutating object graphs in Kotlin.
- All async work is coroutines + `Flow`. `TransitInfo` and repos expose `StateFlow`s started with `SharingStarted.Eagerly` or `WhileSubscribed`; ViewModels collect with `collectAsStateWithLifecycle`.
- `applicationId`/namespace is still the template default `com.example.learning`. `minSdk 24`, `compileSdk 36`, Java 11 with core library desugaring (needed for `java.time` on API 24).
- Dependencies are managed through the version catalog at `Learning/gradle/libs.versions.toml`.
