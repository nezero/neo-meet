# CLAUDE.md

Guidance for Claude Code (and humans) working in this repository.

> **Keep this file up to date.** Any change to the build, module layout, commands, conventions or
> gotchas listed here must update this file in the same commit. When you learn something non-obvious
> about the project (a pitfall, a decision, a workaround), add it here.

## What this is

Neo Meet is a swim meet manager meant to rival Hy-Tek Meet Manager. It should be lightweight, fast,
intuitive and user friendly. **It is a desktop app first**: it must install and run offline on any
Windows, macOS or Linux laptop. Mobile is out of scope for now.

- Roadmap and status: `TODO.md`. Tick items there when they are done, and add new ones you discover.
- User-facing overview and the procedure for changing the meet-file schema: `README.md`.

## Stack

- Kotlin 2.4 Multiplatform, Compose Multiplatform 1.12 (Desktop), Material 3
- SQLDelight 2.4 + SQLite (`sqlite-jdbc`) for persistence
- kotlinx-datetime 0.8. Use `LocalDate.day` and `month.number`; `dayOfMonth`/`monthNumber` are deprecated.
- Gradle 9.9 wrapper; all versions live in `gradle/libs.versions.toml`
- Compose libraries are declared by explicit Maven coordinates, not the deprecated `compose.*` accessors. Material 3 has its own version (`compose-material3`).

## Modules

| Module | Targets | Contents |
|---|---|---|
| `:core` | JVM, wasm | Pure domain logic: `model/`, `time/`, `seeding/`, `results/`, `scoring/`, `validation/`. No I/O, no UI. |
| `:data` | JVM | SQLDelight schema (`src/commonMain/sqldelight`), `MeetRepository` (row ↔ domain mapping), `MeetFile` (open/create/copy `.neomeet` files, `jvmMain`). |
| `:composeApp` | JVM (`desktop`) | `commonMain`: screens, theme, `MeetSession`, `SampleMeet`. `desktopMain`: `Main.kt` (window, File menu), `MeetController`, `RecentMeets`. |

`:core` keeps its wasm target so that a web results viewer can be added later without a rewrite.

## Commands

```bash
./gradlew check                                  # every test + SQLDelight migration verification
./gradlew :core:jvmTest                          # fastest loop for domain logic
./gradlew :data:jvmTest
./gradlew :composeApp:desktopTest
./gradlew :composeApp:run                        # launch the app (needs a display)
./gradlew :composeApp:createDistributable        # unpacked app + bundled runtime
./gradlew :composeApp:packageDistributionForCurrentOS
./gradlew :composeApp:suggestRuntimeModules      # after adding any JVM dependency (see below)
./gradlew :data:generateCommonMainMeetDbSchema   # after adding a schema migration
```

- A JDK 17+ is required. If `java` isn't found, point `JAVA_HOME` at a JDK. There may be no system JDK on the dev machine.
- The dev machine may have no display (`DISPLAY` unset), so the GUI can't be launched there. Keep logic in plain classes (e.g. `MeetController`) so it can be unit-tested headless. Say clearly when a UI change was not checked visually.
- GitHub Actions is **manual-only** (`workflow_dispatch`). Builds and tests are run locally. Run `./gradlew check` before every commit.

## Conventions

- **All meet rules live in `:core`** as pure, deterministic functions over immutable data classes. The UI only displays what `:core` computes.
- **Every feature ships with unit tests.** `:core` tests go in `commonTest` and run on JVM and wasm. `:data` tests go in `jvmTest` and use `MeetFile.inMemory(...)` or temp directories. App logic tests go in `composeApp/src/desktopTest` or `commonTest`.
- Randomness, such as seeding tie-breaks by lot, is injected as a `Random` parameter so tests can pin it.
- "No time" (NT) is a `null` `SwimTime`, never a sentinel value. Times are stored as integer hundredths.
- IDs are `@JvmInline value class`es (`AthleteId`, `TeamId`, `EventId`, `EntryId`) wrapping strings.
- Package root: `dev.neomeet`.
- Commits: the repo has a repo-local git identity. Work so far has been committed straight to `main` and pushed to `origin` (`git@github.com:nezero/neo-meet.git`).

## Persistence rules (`:data`)

- One meet = one SQLite file (`*.neomeet`). Every write is committed immediately; there is no save step.
- The file header carries `application_id` = `0x4E454F4D` ("NEOM") and `user_version` = schema version. `MeetFile.open` rejects foreign files, refuses newer versions, and backs up before migrating.
- The rollback journal (`journal_mode=DELETE`) and `synchronous=FULL` are deliberate. Don't switch to WAL: the meet must stay a single self-contained file that can be copied safely.
- **Upserts use `INSERT … ON CONFLICT(id) DO UPDATE`, never `INSERT OR REPLACE`.** REPLACE deletes the row, which cascades and silently wipes child entries and results. A test guards this.
- Enums are stored by their `name` with `CHECK (… IN (…))` constraints. **Renaming or adding an enum constant is a schema change** and needs a migration.
- SQLDelight's generated row classes (`Team`, `Event`, `Entry`, `Result`, …) clash with core names. Import them with aliases (`import dev.neomeet.data.db.Team as TeamRow`).
- **Schema changes:** never edit `data/src/commonMain/sqldelight/databases/<N>.db`. Update the `.sq` CREATE statements, add `<N>.sqm`, run `generateCommonMainMeetDbSchema`, and commit the new `<N+1>.db`. `check` verifies the migration. Full steps are in README.
- Deleting a team or athlete that is still referenced throws `RecordInUseException`. Deleting an event or entry cascades to its entries, results and splits.

## Desktop packaging gotchas

- The installer bundles a **trimmed Java runtime** listed in `nativeDistributions.modules(...)` in `composeApp/build.gradle.kts`. After adding any JVM dependency or using a new JDK API, run `suggestRuntimeModules` and update the list. A missing module only shows up as a crash in the *installed* app (e.g. `java.prefs` for `RecentMeets`, `java.sql` for SQLite).
- To check without a display, run code against exactly the bundled modules:
  `java --limit-modules "$(grep MODULES composeApp/build/compose/binaries/main/app/NeoMeet/lib/runtime/release | cut -d'"' -f2 | tr ' ' ',')" -cp "composeApp/build/compose/binaries/main/app/NeoMeet/lib/app/*:<your classes>" <Main>`
- Never change the Windows `upgradeUuid`. Windows uses it to upgrade installs in place.
- `composeApp` has a single target. JVM-only APIs (anything from `:data`, `java.*`) belong in `desktopMain`, not `commonMain`.
- Installers can only be built on their own OS.

## Known approximations / open decisions

- `CourseConverter` uses approximate factors, not an official conversion table (tracked in TODO.md).
- The UI is read-only. Editing screens should write through `MeetRepository` and then rebuild `MeetSession`.
- "New meet" and "Save Copy As" refuse to overwrite an existing file, even after the OS dialog confirmed the replace.
