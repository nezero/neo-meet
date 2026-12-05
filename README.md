# One Meet

A fast, lightweight and easy-to-use swim meet manager. It covers the job Hy-Tek Meet Manager does:
meet setup, entries, seeding, running the meet, scoring, reports and results exchange. It is written
in Kotlin with Compose Multiplatform.

One Meet is a **desktop app**. It installs on any Windows, macOS or Linux laptop with a bundled Java
runtime (no separate Java install) and runs fully offline. Mobile is not a goal for now.

See [TODO.md](TODO.md) for the feature roadmap. The end-user guide is written in `userguide/content/`.
It's built with `./gradlew :userguide:buildUserGuide`, and the app opens it from Help → User Guide.

## Project layout

```
one-meet/
├── core/                     # Pure domain logic, no UI. Targets: JVM (+ wasm, kept for a future web viewer)
│   └── src/commonMain/kotlin/dev/onemeet/core/
│       ├── model/            # Meet, Event, Athlete, Team, Entry, Course, AgeGroup, PoolConfig
│       ├── time/             # SwimTime parsing/formatting, AgeCalculator, CourseConverter
│       ├── seeding/          # Seeder (standard / circle), FinalsSelector
│       ├── results/          # Result, Ranker (placing with ties)
│       ├── scoring/          # ScoringRules, Scorer, team standings
│       └── validation/       # EntryValidator (eligibility, limits, qualifying times)
├── data/                     # Persistence: SQLDelight schema (src/commonMain/sqldelight), MeetRepository, MeetFile
├── userguide/                # Web user guide: content/*.md + theme → static HTML (bundled into the app)
├── composeApp/               # Compose Desktop UI
│   └── src/
│       ├── commonMain/       # Screens and edit dialogs (ui/), MeetEditor and forms (edit/), MeetSession, sample data
│       └── desktopMain/      # Desktop entry point, File menu, MeetController, RepositoryStore
└── gradle/libs.versions.toml # Dependency versions
```

Design rules:
- **All meet logic lives in `:core`** as pure, deterministic functions over immutable data. Randomness, such as breaking seeding ties by lot, comes in through a `Random` parameter so tests can pin it.
- **Every `:core` feature ships with tests in `commonTest`**. Those tests run on the JVM and wasm targets.
- The UI stays thin: screens show what `:core` computes and don't add rules of their own. Every edit goes through `MeetEditor`, which writes to the meet file and refreshes the view.

## Requirements

- JDK 17 or newer (JDK 21 recommended) to build. End users need nothing: the installer includes its own runtime.
- Each installer must be built on its own OS. Run `./gradlew check` and `packageDistributionForCurrentOS` locally on each OS you ship. The GitHub Actions workflow (`.github/workflows/ci.yml`) can build all of them, or just one platform, but it is currently manual-only (Actions → CI → Run workflow, then choose the platform).

## Common tasks

```bash
./gradlew check                          # all tests on every available target
./gradlew :core:jvmTest                  # fast feedback loop for domain logic
./gradlew :composeApp:run                # launch the desktop app
./gradlew :userguide:buildUserGuide      # build the user guide into userguide/build/site
./gradlew :composeApp:createDistributable               # unpacked app with bundled runtime (any OS)
./gradlew :composeApp:packageDistributionForCurrentOS   # installer for this OS (msi+exe / dmg / deb+rpm)
```

## Meet files

Each meet is one SQLite file with the `.onemeet` extension. The file *is* the meet. Every change is
written straight to disk, and there is no "Save" step. To carry on a meet on another laptop, copy the file.

- The SQLite header holds `application_id` = `ONEM`, which lets the app reject other SQLite databases. `user_version` holds the schema version.
- The rollback journal is used instead of WAL. That keeps the meet in a single file with no `-wal`/`-shm` side files that could be left behind when the file is copied.
- Opening an older file upgrades it in place, after first saving a copy next to it as `name.v<old>.onemeet`. A file from a newer app version is refused, never modified.
- **Undo/redo** is computed per action as a `MeetDiff` (`:core`) and applied as a new recorded action. The undo and redo stacks are stored in the file (`undo_action`, schema v3, JSON `StoredDiff`) in the same transaction as each edit, so they survive reopening the meet. They are working state, not history: never recorded in `change_log`.
- **Sessions** (schema v4) are in `session`, with their events in swimming order in `session_event` (`event_id` is unique, so an event is in one session at most; deleting an event or session removes its row).
- **Automatic backups** go to the per-user app-data folder (`BackupStore`), not next to the meet, and optionally also to a second folder (File → Backup Settings; settings in the OS preferences).
- **Change history:** every write is also recorded in `change_batch` / `change_log` inside the file, in the same transaction, as versioned JSON (`dev.onemeet.data.history.Change`). Replaying it from an empty meet rebuilds the meet at any point. To inspect a file:
  `./gradlew :data:meetHistory --args="log /abs/path/meet.onemeet"` (also `record`, `show`, `verify`, `restore`; it works on a copy, so the file is never modified).

### Changing the schema

1. Never edit an existing `data/src/commonMain/sqldelight/databases/<N>.db`. These are snapshots of released file formats.
2. Edit the `CREATE` statements in `data/src/commonMain/sqldelight/dev/onemeet/data/db/*.sq` so they describe the new schema.
3. Add `data/src/commonMain/sqldelight/dev/onemeet/data/db/migrations/<N>.sqm` with the SQL that upgrades version N to N+1.
4. Run `./gradlew :data:generateCommonMainMeetDbSchema` to add the `<N+1>.db` snapshot, and commit it.
5. `./gradlew check` checks that the old snapshot plus your migrations equals the new schema.
6. If the change adds a field to a record, add it to the matching record in `data/.../history/Change.kt` **with a default value**, so older history still replays.

## Third-party software

The desktop app bundles, among its Kotlin/Compose libraries: Apache PDFBox (Apache License 2.0) for PDFs and printing, the SQLite JDBC driver (Apache License 2.0), and the Liberation Sans fonts (SIL Open Font License 1.1; see `composeApp/src/desktopMain/resources/fonts/LICENSE-LiberationSans.txt`).
