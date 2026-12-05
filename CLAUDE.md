# CLAUDE.md

Guidance for Claude Code (and humans) working in this repository.

> **Keep this file up to date.** Any change to the build, module layout, commands, conventions or
> gotchas listed here must update this file in the same commit. When you learn something non-obvious
> about the project (a pitfall, a decision, a workaround), add it here.
>
> **Keep the user guide up to date too.** Every user-visible change (new screen, menu item, shortcut,
> behaviour, error message) must update `userguide/content/` and `whats-new.md` in the same commit.
> See "User guide" below.

## What this is

One Meet is a swim meet manager meant to rival Hy-Tek Meet Manager. It should be lightweight, fast,
intuitive and user friendly. **It is a desktop app first**: it must install and run offline on any
Windows, macOS or Linux laptop. Mobile is out of scope for now.

- Roadmap and status: `TODO.md`. Tick items there when they are done, and add new ones you discover.
- User-facing overview and the procedure for changing the meet-file schema: `README.md`.

## Stack

- Kotlin 2.4 Multiplatform, Compose Multiplatform 1.12 (Desktop), Material 3
- SQLDelight 2.4 + SQLite (`sqlite-jdbc`) for persistence; kotlinx-serialization (JSON) for the change history
- kotlinx-coroutines-core: `:data` exposes it as `api` (`MeetRepository.revision` is a `StateFlow`)
- kotlinx-datetime 0.8. Use `LocalDate.day` and `month.number`; `dayOfMonth`/`monthNumber` are deprecated.
- Gradle 9.9 wrapper; all versions live in `gradle/libs.versions.toml`
- Compose libraries are declared by explicit Maven coordinates, not the deprecated `compose.*` accessors. Material 3 has its own version (`compose-material3`).

## Modules

| Module | Targets | Contents |
|---|---|---|
| `:core` | JVM, wasm | Pure domain logic: `model/` (incl. `Session`/`Schedule`), `time/`, `seeding/`, `results/`, `scoring/`, `validation/`. No I/O, no UI. |
| `:data` | JVM | SQLDelight schema (`src/commonMain/sqldelight`), `MeetRepository` (row ↔ domain mapping + change history), `history/Change` (history record format), `MeetFile` (open/create/copy/rebuild `.onemeet` files, `jvmMain`), `tools/MeetHistoryTool` (CLI). |
| `:composeApp` | JVM (`desktop`) | `commonMain`: `ui/` (screens, edit dialogs, form components, theme), `edit/` (`MeetEditor`, `MeetStore`, `Forms`), `reports/` (`Report` model, `Reports` builders), `MeetSession`, `SampleMeet`, `BackupSettings`. `desktopMain`: `Main.kt` (window, File/Edit/Window/Help menus), `MeetController`, `RepositoryStore`, `RecentMeets`, `Backups`, `BackupSettingsStore`, `PdfReport`, `UserGuide`. |
| `:userguide` | JVM | Markdown → static HTML user guide generator. Content in `userguide/content/`, theme in `userguide/theme/`. |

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
./gradlew :data:meetHistory --args="log /abs/path/meet.onemeet"   # change history: log | record <id> | show <n> | verify | restore <n|time> <out>
./gradlew :userguide:buildUserGuide              # user guide → userguide/build/site (fails on broken links)
# Re-render the app screenshots used by the guide (headless; absolute path required):
./gradlew :composeApp:desktopTest --tests '*Screenshots*' -Pscreenshots=$PWD/userguide/content/images/app
```

- A JDK 17+ is required. If `java` isn't found, point `JAVA_HOME` at a JDK. There may be no system JDK on the dev machine.
- The dev machine may have no display (`DISPLAY` unset), so `:composeApp:run` can't be used there. Compose UI tests and screenshots **do** work headless (see "Editing and UI tests" below), so check UI changes that way. Native things (menus, file dialogs, the window itself) can't be checked headless; say so when they change.
- GitHub Actions is **manual-only** (`workflow_dispatch`). Builds and tests are run locally. Run `./gradlew check` before every commit.
- **Releasing:** tag `vX.Y.Z` on main, push the tag, then run the CI workflow on that tag (Actions → CI → Run workflow → pick the tag). The installers get version X.Y.Z, and the `release` job publishes a GitHub Release with them attached. Not yet run for real.

### Checking the real app (when there is a display)

The dev machine sometimes has a display (GNOME on Wayland; X clients run on XWayland `:0`; no xdotool/scrot). Then native things can be checked for real:

1. `./gradlew :composeApp:createDistributable`, then `tools/run-isolated.sh <scratch dir> [meet]` (run in the background). It uses only the bundled Java modules and a throwaway home, so the user's real preferences, recent meets and backups are untouched.
2. Drive it with `java tools/UiDriver.java shot|click|keys|type …` (`java.awt.Robot`; screen capture and input both work). **Crop every shot to the app window** (`shot out.png x y w h`) so the user's other windows aren't captured, and **click inside the app before sending keys**, or they land in whatever window has focus (e.g. the user's terminal).
3. Read the PNGs. Turn every bug found this way into a headless UI test first.

## Conventions

- **All meet rules live in `:core`** as pure, deterministic functions over immutable data classes. The UI only displays what `:core` computes.
- **Every feature ships with unit tests.** `:core` tests go in `commonTest` and run on JVM and wasm. `:data` tests go in `jvmTest` and use `MeetFile.inMemory(...)` or temp directories. App logic tests go in `composeApp/src/desktopTest` or `commonTest`.
- Randomness, such as seeding tie-breaks by lot, is injected as a `Random` parameter so tests can pin it.
- "No time" (NT) is a `null` `SwimTime`, never a sentinel value. Times are stored as integer hundredths.
- IDs are `@JvmInline value class`es (`AthleteId`, `TeamId`, `EventId`, `EntryId`) wrapping strings.
- Package root: `dev.onemeet`.
- **The product is called One Meet** (it was Neo Meet until December 2026; it had only run on the dev machine, so nothing was migrated). Every identifier uses the new name: the `dev.onemeet` package, the `.onemeet` extension, `application_id` "ONEM", the installer `OneMeet` and its data folders, the preference nodes `dev/onemeet/…`. The old name is left only in SQL comments inside the frozen schema snapshots `databases/<N>.db` (never edit them) and in the GitHub repository's name (`neo-meet`).
- The product version lives in `gradle.properties` (`onemeet.version`). It's used for the installers, the guide footer and the app itself: the `generateBuildInfo` task writes `BuildInfo.VERSION` (commonMain, generated under `build/generated/buildInfo`). `-Ponemeet.version=…` overrides it everywhere; CI does that from a `v*` tag. MSI/DMG require MAJOR ≥ 1.
- **Crash log**: `CrashLog` (desktop) installs a default uncaught-exception handler in `main` that appends to `crash.log` in the data folder's `Logs` (kept under 1 MB) and leaves a marker; the next start shows "One Meet closed unexpectedly" once. Not yet seen with a real crash on a display.
- Help → About One Meet (`AboutDialog`, details from `aboutInfo` in `Main.kt`; macOS uses `Desktop.setAboutHandler`) shows it, with "Copy details" for support.
- Commits: the repo has a repo-local git identity. Work so far has been committed straight to `main` and pushed to `origin` (`git@github.com:nezero/neo-meet.git`).

## Editing and UI tests (`:composeApp`)

- **Every change goes through `MeetEditor`** (`edit/MeetEditor.kt`). It checks rules that span records (unique team code, unique event number per round, duplicate entries, relay vs individual), writes in **one** `MeetStore` transaction, then rebuilds `session` from the store, so the view always equals the file. Edits return `null` on success or a user-facing message; they never throw. Screens must not call the repository directly.
- `MeetStore` is an interface in `commonMain` because `commonMain` can't see `:data`. `RepositoryStore` (`desktopMain`) adapts `MeetRepository` to it.
- **Text-input validation lives in form classes** (`edit/Forms.kt`: `MeetForm`, `TeamForm`, `AthleteForm`, `EventForm`, `EntryForm`). They hold raw text and return `FormResult.Valid` or `Invalid(field → message)`. Unit-test them in `commonTest`. Dialogs (`ui/EditDialogs.kt`) only wire fields to forms.
- **Undo/redo** lives in `MeetEditor`: every successful `write(...)` stores an `Action(description, MeetDiff)` (`:core` `MeetDiff.between(before, after)`). Undo applies `diff.reversed()` through the store as a new action "Undo: …" (so the change history records it); redo applies the diff. Before applying it re-reads the store and checks `isAppliedTo`; on mismatch it refuses and clears both stacks. Apply order: delete results/entries → upsert parents→children → delete events/athletes/teams. New store writes must go through `write(...)` to be undoable. Deletions pass a `notice` → the "Undo" snackbar in `App`.
- **Undo survives reopening.** The stacks are stored in the meet file (`undo_action` table, `Undo.sq`; diffs as `history/StoredDiff` JSON, a stored format with the same rules as `Change`). `write(...)` pushes/trims/clears them through `MeetStore.pushAction/trimActions/clearActions` **inside the edit's transaction**, so stacks and data can't disagree. Undo-table writes are not logged in the change history. On construction `MeetEditor` loads them and drops both if the tops don't match the file (`isAppliedTo`). Tests that make several editors on one file see each other's stacks.
- **Several windows** (Window → New Window, `MeetWindow` in `Main.kt`). Every window shows the one open meet; window 1 uses `controller.editor`, the others `controller.newEditor()`. They stay in sync through `MeetRepository.revision` (`MeetStore.revision`), a `StateFlow` that goes up once per committed transaction that wrote anything (data or undo lists), announced in SQLDelight's `afterCommit`. `App` runs `editor.followChanges()`, which calls `refresh()`: if the revision moved, reload the snapshot **and the undo lists from the file**. Rules:
  - Every public edit, `undo`/`redo` and `isNextUndo` call `refresh()` first, so checks never use a stale session. `write` also re-reads inside its transaction if another writer slipped in, so an undo diff only holds its own edit.
  - The editor tracks its own commits (`ownTransaction` → `seenRevision`) so it doesn't reload after its own writes. New store writes must go through `write`/`ownTransaction`.
  - There is **one undo list per meet** (it's in the file): Undo in any window undoes the meet's last action. `isNextUndo` compares by value, so the deletion snackbar only undoes its own action.
  - Records that vanish in a `refresh` are remembered (`goneElsewhere`); saving one is refused ("… was deleted in another window …") so an open edit form can't re-create it. Otherwise the last save wins.
  - `OpenDialogs` is global, so a dialog in any window disables Undo/Redo in all of them. Errors show in every window.
- **Navigation & command palette**: each window has a `Navigator` (screen, pending `ScreenRequest`, palette open). Screens handle requests in `LaunchedEffect(navigator?.request)` via `navigator.take<T>()` (never during composition). `meetCommands` lists screens, add-actions and every record; `Main` adds window commands (File/Edit/Help). Ctrl+K: menu item plus an `onPreviewKeyEvent` on `App`'s root. New features that open a dialog from a screen should get a `ScreenRequest` and a palette command.
- `OpenDialogs.Track()` must be called by every dialog (FormDialog, ConfirmDialog, MessageDialog, RestoreBackupDialog do). Main disables Undo/Redo menu items while any dialog is open so a shortcut can't change the meet under a form.
- **Seeding** is stored on entries (`Entry.heat`/`lane`, schema v7; `Heat.of(entries)` reads it back). An event is seeded when any entry has a heat; `MeetSession.heats()` returns stored heats, else a preview (`seed`, deterministic per event). `MeetEditor.saveEntry` keeps an existing entry's heat/lane when the edit has none (dialogs don't know heats). Events with results can't be reseeded/cleared (`seedEvents` skips them). No unique (event, heat, lane) index: undo/redo updates entries one by one and would trip it.
- **Results** are typed on the Run screen (`ui/RunScreen.kt`): `parseResultInput` reads `5987`, `1:02.34`, `NS`, `DQ 1:02.34`…; `Result.asInput()` shows a saved one; `MeetEditor.saveResult/deleteResult` are undoable; places come from `:core` `Ranker` via `MeetSession.ranked`. Enter = `ImeAction.Next`, save and move focus (next lane → next heat → next event); focus loss also saves (saves are idempotent).
- **Watch times**: `Result.watches` (≤ 3, `watch_time` table, schema v10); `BackupTimes.official` = middle of three / average of two (truncated) / the one. On the Run screen a lane row saves **once when focus leaves the row** (tracked per box with `onFocusChanged`, checked in a `LaunchedEffect` keyed on "row focused", because moving focus between boxes passes through "nothing focused"); a time worked out from the watches is shown as a placeholder, not typed text, so it follows corrected watches.
- `MeetEditor.refresh()` does nothing while the editor's own write is running (`busy`): the commit's change notice can arrive inside the write (it does in UI tests), and reloading the undo lists then corrupted them.
- **Event scoring**: `Event.pointsFactor` (0 = doesn't score, 2 = double; schema v19) multiplies points in `TeamScores.standings` and `MeetSession.pointsOf`; `Scorer` itself is unchanged.
- **High-point awards**: `:core` `HighPoint.standings(units, rules, swimmer)` (individual `ScoringUnit`s; categories = gender × age group of the units, a mixed unit counts for both; each swimmer in the narrowest fitting one; ties by firsts, then seconds…); `MeetSession.highPoint()` uses the same scoring events as `teamStandings`. Scores screen "Show" chip, `ReportKind.HIGH_POINT`. Options on the meet (schema v25): `highPointRelays` (`HighPointRelays` NONE/SHARED/FULL; relay places never break ties) and `highPointAgeGroups` (empty = from the events); `ReportKind.HIGH_POINT_LABELS` (`ReportRequest.highPointPlaces`, ties included). `Reports.highPointNote(meet)` explains the counting on screen and paper.
- **Head to head** (dual/tri/quad meets): `:core` `HeadToHead.scores(units, rules, teams, filter)` re-places each pair's swims with `Ranker.replace` and scores them with `TeamScores.standings`; `HeadToHead.records`. `MeetSession.headToHead(filter)` over `dualTeams` (teams with entries, by code). Scores screen `ScoresView.HEAD_TO_HEAD` (2+ teams); the Team Scores report adds "Head to head" and "Dual meet records" tables with 3+ teams.
- **Team scores**: `Meet.scoring` is a `ScoringPreset` (`:core` scoring; stored by name, schema v8, unknown → default). `TeamScores.standings` sums `Scorer.scoreEvent` per event with a `ScoreFilter` (gender / age group); `MeetSession.teamStandings`/`pointsOf`. Scores screen + Team Scores report.
- **Positive check-in**: `Event.checkInRequired`, `Entry.checkedIn` (schema v13); `MeetSession.seed` leaves out `missingCheckIn` entries; `saveEntry` keeps an existing entry's check-in like its heat; `MeetEditor.setCheckedIn` (one action for many).
- **Official results**: `Event.official` (schema v15). `MeetEditor.setOfficial` (refused while a seeded swimmer has no result, `missingResults`); `officialLock` refuses result, scratch, move, entry-delete and seeding edits of an official event; `saveEvent` keeps the mark (the dialog doesn't know it). Results reports note "Unofficial results".
- **Seeding rules**: `Event.fastestHeatFirst` / `exhibitionsInSlowHeats` (schema v18) → `:core` `SeedingOptions` (a `Seeder.seed` parameter before the seed-time lambda, so trailing lambdas still work). `MeetSession.seed` applies them to timed finals and prelims only; `EventForm` drops them for other rounds. Schema v22 adds `circleHeats` (null = the seeding switch, 0 = never, N = Circle(N)) and `seedAgeGroups` (`Seeder.seedInGroups`, `MeetSession.byAgeGroup`; stored as `AgeGroup.listCode`), also first rounds only, and `excludedLanes`/`alternateLanes`, which apply to every round through `MeetSession.poolFor(event)` (`PoolConfig.forEvent`; finals/semis/swim-off seeding and their spot counts use it too). Moving a swimmer by hand still offers every pool lane.
- **Dual meet lanes** (schema v28): `Team.lanes` (`team.lanes`, comma-separated). Once any team has lanes, `MeetSession.seed` uses `Seeder.seedByTeam` for first rounds (each team's swimmers in its lanes, centre-out; teams without lanes take free lanes, then gaps); circle and age-group seeding are skipped. `TeamForm.validate(id, pool)` checks the lanes are in the pool; `MeetEditor.saveTeam` refuses a lane another team has.
- **Bonus heats and cut-offs** (schema v26): `Event.bonusHeat` (finals only): `seedFinals` puts the next placed swimmers after the finalists (one pool's worth) in heat 1 as **exhibition** entries and moves the finals up a heat; `MeetSession.hasBonusHeat` (heat 1 has exhibition entries) drives `heatLabel` ("Bonus heat", then "Final"/letters) and `ranked` uses `rankByFinal` so bonus swims come last, unplaced. `Event.cutoffTime` ("slower than", individual events): `EntryProblem.NotSlowerThanCutoff` when the converted seed is at or under it; finals/semis/swim-offs drop it.
- **Purge** (`MeetEditor.purge(eventIds, Purge)`, `PurgePlan` counts what goes; `PurgeDialog`, Events → Purge…, `ScreenRequest.Purge`): RESULTS (scratches too, heats stay), RESULTS_AND_SEEDING, ENTRIES; one action, purged events lose the official mark (it ignores `officialLock` on purpose).
- **Scratches** are `SCR` results (`MeetEditor.scratch/unscratch`): `MeetSession.seed` leaves scratched entries out; a deck scratch keeps its stored lane. Only real swims lock an event's heats (`MeetSession.hasSwum`, not `resultsFor().isNotEmpty()`). `MeetEditor.moveEntry` moves or swaps (late entries: empty lanes only).
- **Prelims/finals**: a finals event has the prelims' number and round FINAL (`MeetSession.finalsOf`); `Event.finalHeats` (1–3, schema v9) = A/B/C finals. `MeetEditor.createFinals` / `seedFinals` (`FinalsSelector`, `Seeder` with `minimumFirstHeatSize = 0`: the A final is the last heat). Finals with several heats rank by final (`Ranker.rankByFinal`); team scores skip prelims that have finals, and swim-offs. Semi-finals (round SEMI_FINAL, same number, `MeetSession.semisOf`) are two heats circle-seeded from the prelims (`MeetEditor.seedSemis`); with semis, `finalsSource` is the semis and finals take the fastest by time across them. A bubble tie (`MeetSession.finalsBubbleTie`) → `MeetEditor.createSwimOff` (round SWIM_OFF, same number); `seedFinals` then takes the remaining places in swim-off order.
- **Check meet**: `:core` `MeetCheck.check(snapshot)` returns `MeetProblem`s (pure, add new checks there with a test); `CheckMeetDialog` lists them and offers `MeetEditor.mergeAthletes` for duplicates.
- **Team contacts**: `Team.coach/email/phone` (schema v20; `TeamRecord` fields default to null, so new `team.save` JSON carries them and old JSON still decodes), `Team.contactLine` under the team's heading on invoices and entries by team.
- **Late entries**: `Meet.entryDeadline`, `Fees.perLateEntry`, `Entry.late` (schema v21). `MeetEditor(today = …)` (default `systemToday()`; tests inject it) marks **new** entries late after the deadline in `saveEntry` and `importEntries`; edits keep what the form says (the referee can waive). Pass `newId` by name: a trailing lambda now binds to `today`.
- **Entry grid**: `EntryGridDialog` (Athletes screen, `ScreenRequest.EntryGrid`, palette). `EntryGridForm` (event → seed text; blank = not entered), `MeetSession.gridEvents` (first-round individual events the swimmer fits, plus ones they're in) and `gridWarnings` (limits counted from the grid's rows), `MeetEditor.saveAthleteEntries` (adds, changes seed times, removes; one action; refuses to remove a swim with a result).
- **Fees**: `Meet.fees` (`:core` `Fees`, cents, schema v11); `Invoices.forTeam` counts every entry (scratches and exhibition too). Reports: Entries by Team, Invoices. Avoid `$` string templates inside shell heredocs (the shell or the tool's safety check can misread them); edit such Kotlin with the Edit tool.
- **Records**: `SwimRecord` (`:core`, a `set` name like "Meet"), `MeetSnapshot.records`/`MeetDiff.records`, table `swim_record` (schema v14), history `record.save`/`record.delete` (`SwimRecordRecord`). `MeetSession.recordsFor/recordsBrokenBy/brokenRecords`; `MeetEditor.saveRecord/deleteRecord/importRecords/updateBrokenRecords`; `RecordsCsv` read/write; `MastersRecords` reads Hy-Tek's Masters record files (course from the extension, set from the name); `RecordsDialog` (files via `CsvFiles.pickCsv(extensions)`, implemented in `Main`). Hy-Tek `.rec` isn't supported: its layout isn't published.
- **Timeline**: `:core` `Timeline.estimate` (heat = slowest seed, NT = 1:30/100, 30 s between heats, 60 s between events; `TimelineSettings`), `MeetSession.timeline(session)`; the Sessions screen shows the estimate and each event's start.
- **Athlete achievements**: `MeetSession.achievements(swim)` (time drop from the effective seed, hardest standard, records) and `standardsAchieved(athleteId)`, shown in the Athletes detail panel.
- **Time standards**: `TimeStandard` (`:core`, set name like "AAAA"; achieved at or under the time, `Standards`), `MeetSnapshot.standards`/`MeetDiff.standards`, table `time_standard` (schema v16), history `standard.save`/`standard.delete`. `MeetSession.standardsFor/standardsAchievedBy/seedStandard`; `StandardsCsv` (records columns minus holder/team/date, parsers shared in `RecordsCsv`); `StandardsDialog`. Records and standards share `SwimTimeDialog`, `RecordForm` (`validateStandard`) and `CsvFiles` (the file dialogs `Main` provides).
- **Combined events**: `Event.resultsByGender` / `resultAgeGroups` (schema v24, timed finals only; `Event.resultGroups` → `ResultGroup`s). Relays too: `Event.relayResultGroup(legs, masters)` (all four legs needed; oldest swimmer, or summed age in Masters; by gender → women's/men's/mixed groups). `EventSeries` gives the groups to relays only in an all-relay series. `MeetSession.rankedGroups` (`Ranker.rankInGroups`; swimmers in no group come last, unplaced), `ranked` flattens it (places are per group), `resultGroupOf`. Scoring goes through `ScoringUnit`s (`MeetSession.scoringUnits(event)`: one per group), which `TeamScores.standings` and `ScoreFilter` take; `pointsOf` scores each group. Records/standards use the swimmer's group (`swumAs`). Results report: a captioned table per group; labels name the group. `EventSeries.resultAgeGroups` gives each new event the groups within its ages (the Masters program uses it).
- **Meet types**: `:core` `MeetType` (schema v23, `meet_type`; `MeetType.of(name, masters)` reads old files) carries each type's typical rules; `MeetForm.withType` fills them into the form (OTHER changes nothing) and `validate` keeps the Masters flag and the MASTERS type together.
- **Masters**: `Meet.masters` (schema v17). Relay age groups are for the summed age: `Event.ageFits(age, masters)` (each relay swimmer ≥ `MASTERS_MIN_AGE`) and `Event.summedAgeProblem(legAges)`; used by `MeetSession.fitsRelay/relayWarnings` and `MeetCheck` (`MeetProblem.RelayAge`). `MeetForm` defaults the age-up date to Dec 31 for Masters.
- Entry limits (meet total, per day, per session, relays, events in all) are warnings too. Events in all (`Meet.maxEventsPerAthlete`, schema v27; high school: 4) count individual events and relay legs, each event number once (`:core` `Limits.eventsInAll`), in `EntryValidator` (`relayEvents`), `MeetSession.relayWarnings` and `MeetCheck` (`OverTotalLimit`). Day and session limits count only events that are in a session (the session gives the day); relay limits count legs, not alternate places.
- Eligibility problems on entries are **warnings, not errors** (the referee can allow exceptions). Hard rules (duplicates, wrong entry type) are refused by `MeetEditor`.
- **Sessions** (`:core` `Session`, `Schedule`; Sessions screen). A session owns its events as an ordered `eventIds` list (stored in `session_event`, `event_id UNIQUE`); events don't know their session. Rules:
  - The editor's `saveWithEvents` takes events out of other sessions **before** saving the session that gains them, or the unique index fails. `apply(diff)` does the same for undo/redo: first delete removed sessions and save each session that loses events with only the events it keeps, then (after events are upserted) save the rest.
  - Event `(number, round)` is unique, so renumbering (and undo/redo of any number change) first **parks** the events on unused numbers (`MeetEditor.parkEvents`), then saves the real ones.
  - Deleting an event removes it from its session through the database cascade (in replay too); the editor's diff still records the session change, so undo puts it back.
  - Times are `kotlinx.datetime.LocalTime`, typed via `parseTimeOfDay` (24-hour or AM/PM), shown as `HH:MM`. The form requires a day within the meet; `Schedule.warnings` flags sessions left outside after the meet dates change.
- **Several events at once:** `:core` `EventSeries.generate` makes the combinations (skips swims the meet has; `Event.sameSwimAs`), `EventSeriesForm` parses `8&U, 9-10` / `50 free, 200 IM` (`parseAgeGroup`, `parseSwim`), `MeetEditor.addEvents` saves them as one action. A `Swim` can be a relay (`200 medley relay`) whatever the series' type. `:core` `EventPrograms.of(type, course)` holds each meet type's typical program (`ProgramPart`s, course-aware distances); `EventSeriesForm.withProgram` fills one in. The pool-length rule lives in `Event.distanceProblem` so single and bulk adds agree.
- **Relays:** `Swimmer.Relay` has ordered `legs` (≤ 4) and `alternates` (≤ 4, `relay_alternate`, schema v5), never overlapping. Hard rules in `MeetEditor.saveEntry`: every swimmer on the relay's team, and on one relay per event. Age/gender are warnings (`MeetSession.relayWarnings`). `EntryForm` carries legs/alternates so editing a relay never drops them; the dialog's `RelaySwimmers` edits them.
- Deletes: deleting an athlete deletes their individual entries and removes them from relay legs and alternates; a team can only be deleted once it has no athletes (`teamDeleteBlocker`); deleting an event cascades. Confirm dialogs state the impact.
- Screens remember **ids**, not records, for selection (records are replaced on every reload). `Main.kt` wraps `App` in `key(editor)` so a different meet starts with fresh screen state.
- **UI tests** (`desktopTest/.../ui/EditingUiTest.kt`) run headless with `runComposeUiTest` and check the result in the meet file. Find nodes by test tag: nav rail `nav Events`; text fields use their label (`Team name`); chips `Label=Option` (`Gender=F`); dialog buttons `save`, `confirm`; inline error `formError`; row buttons `edit AQ` / `delete AQ`. Rows of a `LazyColumn` that are off-screen aren't in the tree: search or scroll first.
- Material 3 `AlertDialog` doesn't close on Escape on desktop. `FormDialog` handles Escape itself. Enter in a field saves via `KeyboardActions(onDone)`.
- **Screenshots** (`Screenshots.kt`) render the app headless at 1280×800 and crop dialogs. They only run with `-Pscreenshots=<dir>`. The guide's images in `userguide/content/images/app/` come from it: regenerate them when a screen the guide shows changes, and look at them (Read the PNGs) to check layout.

## Importing entries

- `:core` `io/`: `Hy3Reader` and `SdifReader` turn text into an `EntryFile` (plain imported records keyed as the file keys them); `EntryFiles.read` picks by the first record (`A1` = hy3, `A0` = SDIF, a header with `last_name` = CSV). `EntriesCsv` (individual lines, and relay lines with a `relay` letter and `leg1`–`leg4` names; a leg not in the file becomes a name-only `ImportedAthlete` with no birth date, which `EntryImport` matches by team + name) names the meet's event number, so its `ImportedEvent.byNumberOnly` makes `EntryImport` match by number, ignoring the swim; the loader reads `.csv` as UTF-8 (BOM dropped) when valid. Column positions are 1-based (`String.field(start, length)`). Sources: SDIF v3 spec (usms.org/admin/sdifv3f.txt) and the open-source SwimComm/hytek-parser for `.hy3` (seed times there are decimal seconds; F3 leg number per slot). Neither has been tried on real exports yet: keep the TODO until it has.
- `edit/EntryImport.plan(session, file)` matches against the meet (teams by code, swimmers by registration id or name + birth date, events by swim and then number, first round only) and returns an `ImportPlan` the dialog shows; `MeetEditor.importEntries` applies it as one action. Re-importing updates existing entries (keeping their heat).
- `EntryFileLoader` (desktop) reads files as ISO-8859-1 and opens `.zip` bundles.
- **Event schedules**: `:core` `io/HytekSchedule` reads Meet Manager's timing-console event list (`generic.sch`: `number;name;splits;gender F/M/X;min;max age (0;109 = none);distance;stroke A–E;I/R;round F/P`). The layout isn't published; it was inferred from two real files (`composeApp/src/desktopTest/resources/schedules/`). Real files leave ages at 0;109, so the age group comes from the name (`ageGroupIn`). `edit/EventImport.plan` skips numbers already in the meet and distances that don't fit the pool and notes a course mismatch or a relay of more than 4; `MeetEditor.importEvents` adds them as one action (File → Import Events…, palette).

## Reports and printing

- `reports/Reports.build(session, ReportRequest)` turns the meet into a `Report`: plain blocks (session/event `Heading`s, `Table`s with a caption, `Note`s), no page positions. Unit-test report **content** there (`ReportsTest`).
- `PdfReport` (desktop, Apache PDFBox) does the page layout and writes the PDF; **printing sends that same PDF** (`PDFPageable` + `PrinterJob`), so paper and PDF match. Layout rules: a session starts a new page; headings never end a page; a heat (captioned table) stays whole when it fits and a moved heat repeats its event title "(continued)"; uncaptioned lists (psych sheet) split with their titles repeated. `PdfReportTest` checks the text of real PDFs (`PDFTextStripper`; note it lists the footer third).
- **Web page and CSV**: `ReportHtml.write` (one self-contained page, inline CSS with light/dark) and `ReportCsv.write` (Section/Event/Group columns + the table's + Details; header repeated when columns change; notes dropped) from the same `Report`. `PrintDialog` has a "Save as" choice (`ReportFormat`); `Main.saveReport` writes the file (CSV with a UTF-8 BOM for Excel). The menu item is File → Print or Save….
- `Block.Labels` makes a report print only label sheets (`PdfReport.drawLabels`: Avery 5160 on Letter, L7160 on A4; no header/footer). Award labels: places 1..N per event.
- Report kinds: heat sheet, psych sheet, results (events with results only; session headings without content are dropped), results by team (`MeetSession.swimsOf`, a level-1 heading per team), standards achieved (hardest standard per valid individual swim, level-2 team headings), lane timer sheets (a level-1 heading per lane so each starts a page; `Table.writeIn` gives handwriting room; seeded events only).
- Fonts: Liberation Sans Regular/Bold (`desktopMain/resources/fonts`, SIL OFL; keep `LICENSE-LiberationSans.txt` with them), metric-compatible with Helvetica, embedded per document as a subset (`PDType0Font`). Characters without a glyph (checked in the font's Unicode cmap) print as "?" (CJK). Paper: Letter in Letter countries, else A4 (`defaultPageSize`).
- To look at a page, `Screenshots.heatSheetPage` renders page 1 to PNG (`PDFRenderer`).

## Automatic backups (`composeApp/desktopMain/Backups.kt`)

- `BackupStore` writes `VACUUM INTO` copies to the per-user app-data folder (`BackupStore.defaultRoot()`; not next to the meet, so a failed USB stick doesn't take the backups with it), one folder per meet (`<name>-<sha256 of path, 8 hex>`), files `<name> yyyy-MM-dd HH.mm.ss a<last action id>.onemeet`, newest 20 kept.
- "Changed since the last backup" = the newest backup's `a<id>` differs from `repository.lastBatchId()`; no other state is needed.
- `MeetController` backs up after opening, in `closeMeet()`, and via `backupIfChanged()` which `Main` calls every `backupSettings.intervalMinutes` on the UI thread. Failures are reported once per failing streak (separately for the second folder). Restoring copies the backup to a **new** file and opens it; never overwrite the open meet.
- **Backup settings** (`BackupSettings`: interval 1–60 min, keep 1–200, optional second folder) are per computer, stored in the OS preferences (`PreferencesBackupSettings`, node `dev/onemeet/backups`), edited in `BackupSettingsDialog` (File → Backup Settings). The second folder gets its own `BackupStore` rooted at `<folder>/OneMeet Backups`, checked independently (so it catches up after being reconnected). **Never create the chosen folder itself**: if it's missing (USB unplugged), fail instead, or a mount-point path would silently become a local folder.
- Tests must pass a temp-dir `BackupStore` (the controller's default is `null` = no backups) and an `InMemoryBackupSettings` (the default), so they never write to the real user folder or preferences (the preferences store's own test uses a throwaway node it removes).

## Open in two places (`MeetLock`, desktop)

- While a meet is open the controller holds a `MeetLock`: the hidden file `.Name.onemeet.lock` next to the meet (who/when) with an OS `FileLock` on a byte at `Long.MAX_VALUE - 1`, so the text stays readable on Windows. **Never lock the `.onemeet` file itself**: SQLite does its own locking, and on POSIX closing any other descriptor of the file drops SQLite's locks.
- `MeetController.open` sets `alreadyOpen` instead of opening when another copy holds the lock; `openAnyway`/`cancelOpen` resolve it. Reopening the open meet keeps its lock; Save As moves it. Crashes free the lock (the OS drops it) but may leave the file.
- In one JVM, a second lock throws `OverlappingFileLockException`, treated as "held", so tests can use two controllers. `MeetLockTest` also holds the lock from a real second process (`LockHolder`).

## Persistence rules (`:data`)

- One meet = one SQLite file (`*.onemeet`). Every write is committed immediately; there is no save step.
- The file header carries `application_id` = `0x4F4E454D` ("ONEM") and `user_version` = schema version. `MeetFile.open` rejects foreign files, refuses newer versions, and backs up before migrating.
- The rollback journal (`journal_mode=DELETE`) and `synchronous=FULL` are deliberate. Don't switch to WAL: the meet must stay a single self-contained file that can be copied safely.
- **Upserts use `INSERT … ON CONFLICT(id) DO UPDATE`, never `INSERT OR REPLACE`.** REPLACE deletes the row, which cascades and silently wipes child entries and results. A test guards this.
- Enums are stored by their `name` with `CHECK (… IN (…))` constraints. **Renaming or adding an enum constant is a schema change** and needs a migration.
- SQLDelight's generated row classes (`Team`, `Event`, `Entry`, `Result`, …) clash with core names. Import them with aliases (`import dev.onemeet.data.db.Team as TeamRow`).
- **Schema changes:** never edit `data/src/commonMain/sqldelight/databases/<N>.db`. Update the `.sq` CREATE statements, add `<N>.sqm`, run `generateCommonMainMeetDbSchema`, and commit the new `<N+1>.db`. `check` verifies the migration. Full steps are in README.
- **Change history (binlog).** Every write method of `MeetRepository` records a `Change` (`data/.../history/Change.kt`) in `change_log`, inside the same transaction, grouped per outermost transaction into a `change_batch` with a time and description. Rules:
  - **All writes go through `MeetRepository` write methods.** Never write tables with raw SQL (except migrations), or the history and `verifyHistory()` stop matching.
  - Give every user action a description: `repository.transaction("Delete athlete Ava Adams") { … }` (`MeetStore.transaction(description, …)` in the app). Nested transactions join the outer action. Read-only transactions create nothing.
  - `Change` JSON is a **stored format**: never rename/remove `@SerialName`s or properties; new properties need defaults. Records are separate from `:core` classes on purpose. Keep `Change.op` equal to the JSON `type` (a test checks it).
  - History is append-only (triggers). `MeetFile.rebuildAt/snapshotAt/restoreTo` replay it; `verifyHistory()` replays everything and compares with the tables. Tests that change the meet should end with `assertNull(file.verifyHistory())` where practical.
  - A meet without history (format 1) gets a baseline batch (`BASELINE_DESCRIPTION`) when first opened.
  - Each batch records its `origin` ("One Meet <version> on <computer>", schema v12) from `MeetRepository.origin`, which `MeetController` sets on open; replays keep the original origin. `ChangeDescriber` turns changes into words with names (taken from the whole history, so deleted records keep theirs); File → Change History (`HistoryDialog`, desktop) uses it, and `MeetController.restoreFromHistory` writes and opens a new file.
  - **Per-record history**: `MeetRepository.changesFor(id)` / `changesForAthlete(id)` (the athlete plus every entry ever saved with them as swimmer, leg or alternate); `RecordHistoryDialog` (desktop). Screens ask through `LocalRecordHistory` (`HistoryRequest`, set from `App(recordHistory = …)`; `null` hides the History buttons).
  - Deleted athletes' personal data stays in the history. Purging is a TODO; mention it when relevant.
- **SQLDelight JDBC gotcha:** on a *file* database the driver gives each statement its own connection unless it runs inside the driver's transaction (`MeetDb(driver).transaction { }`). Raw `BEGIN`/`COMMIT` via `driver.execute` does **not** make a transaction. Migrations and initialisation use the driver transaction for that reason.
- **Change notifications:** `MeetRepository.revision` goes up by one after each committed transaction that wrote something (rolled-back and read-only ones don't count; undo-list writes do). It's how windows stay in sync, so every write must run inside `transaction`/`logged`/`undoWrite`.
- Deleting a team or athlete that is still referenced throws `RecordInUseException`. Deleting an event or entry cascades to its entries, results and splits.

## Desktop packaging gotchas

- The installer bundles a **trimmed Java runtime** listed in `nativeDistributions.modules(...)` in `composeApp/build.gradle.kts`. After adding any JVM dependency or using a new JDK API, run `suggestRuntimeModules` and update the list. A missing module only shows up as a crash in the *installed* app (e.g. `java.prefs` for `RecentMeets`, `java.sql` for SQLite).
- To check without a display, run code against exactly the bundled modules:
  `java --limit-modules "$(grep MODULES composeApp/build/compose/binaries/main/app/OneMeet/lib/runtime/release | cut -d'"' -f2 | tr ' ' ',')" -cp "composeApp/build/compose/binaries/main/app/OneMeet/lib/app/*:<your classes>" <Main>`
- Never change the Windows `upgradeUuid`. Windows uses it to upgrade installs in place.
- `composeApp` has a single target. JVM-only APIs (anything from `:data`, `java.*`) belong in `desktopMain`, not `commonMain`.
- Installers can only be built on their own OS.

## User guide (`:userguide`)

- A web user guide, written in Markdown, built by our own small generator (commonmark-java). There's no Python or Node toolchain.
- **Content:** `userguide/content/*.md`. Page order and sections are in `content/nav.txt` (`# Section`, then `file.md` or `file.md | Sidebar label`). Every `.md` must be listed exactly once, and `index.md` comes first. Put images under `content/images/`.
- **Writing style:** user-facing, task-oriented, short sentences. Document only what the app actually does today; mark planned things as planned. Callouts: a block quote starting with `> **Tip:**`, `**Note:**`, `**Warning:**` or `**Important:**`. Keys: `<kbd>Ctrl</kbd>`. Link to other pages as `page.md#heading-id`, never `.html`.
- **Checks:** the build fails on broken page links, missing anchors, missing images, pages left out of `nav.txt` and pages without a `# Title`. `RealGuideTest` runs the same checks during `check`.
- **Output:** relative-linked static HTML with offline search (`assets/search-index.js`, loaded with a `<script>` tag rather than fetched, so it works over `file://`), light/dark theme, and a mobile layout.
- **Context help:** each `Screen` has a `helpPage` ("run.html", "main-window.html#events"); F1 and the screen bar's Help open it (`UserGuide.openPage`). `UserGuideTest` checks every page and section exists, so renaming a guide heading means updating `helpPage`.
- **In the app:** `:composeApp` bundles the built site via the `userGuideSite` configuration → `syncUserGuide` → `appResources/common/userguide`. `UserGuide.open()` opens `index.html` in the browser: Help → User Guide (<kbd>F1</kbd>), and the link on the welcome screen.
- **Visual checks without a display:** use headless Chrome, e.g. `google-chrome --headless=new --no-sandbox --window-size=1400,1000 --screenshot=out.png file://$PWD/userguide/build/site/index.html`. Add `--force-dark-mode` for dark mode and `--window-size=390,844` for phones. Write screenshots to the scratchpad, not the repo.
- App screenshots: generate them with the `Screenshots` test (see Commands) into `content/images/app/`, and reference them as `images/app/<name>.png`.

## Known approximations / open decisions

- `CourseConverter` uses approximate factors, not an official conversion table (tracked in TODO.md).
- Undo/redo is kept in the meet file (last 100); the change history is permanent. Neither is purged of deleted athletes' data yet.
- Several windows are covered by headless tests only. On the last try the display was locked (Robot captured black at 0×0), so a real two-window run is still to do.
- Checked on Linux (real display): menus and accelerators work; **Ctrl+Z in a focused text field undoes the typing and never reaches the Edit menu** (even with nothing left to undo in the field), so a meet change can't be undone by accident while typing. The second-folder picker is Swing `JFileChooser` with the GTK look (works; looks dated). Windows and macOS (native folder dialog) are still unchecked.
- Keyed `LazyColumn`s keep their scroll position on the first visible key: a filtered list must scroll to the top when its filter changes (`LaunchedEffect(query) { listState.scrollToItem(0) }`), or clearing a search leaves the list mid-way.
- **Dates** are typed and shown in the `DateStyle` preference (`:core` `time/DateStyle`: ISO, MONTH_FIRST, DAY_FIRST; year-first text always parses; default from the computer's country in `OsAppPreferences`). It's global state like the theme: `DateSetting.style` (set by `Main`), read by `Problems.date` and the forms' `of(...)`, and `LocalDate.shown()` for display. **Never show a `LocalDate` with `toString()`** in the UI or reports; use `shown()`. Tests that change `DateSetting.style` must restore it. Date boxes use `DateField` (calendar button, tag `pick <label>`; picker OK is `pickDate`). Stored files and CSV imports keep ISO. `:core` can't see the setting, so its messages with dates take a formatter: `Schedule.warnings(…, date)`, `MeetProblem.describe(date)` (`message` stays ISO, used in test tags).
- Keyed `LazyColumn`s also keep their place when an item is inserted **above** the first visible one (e.g. adding a prelim of event 1): it's just off-screen. The Events screen therefore scrolls to the selected event when the selection changes (a saved or bulk-added event is selected); an event added elsewhere (another window, or code in a test) isn't, so tests scroll with `performScrollToIndex(0)` (tag `eventList`).
- New meets default to today, named after the file, with the course and lanes from the preferences (SCY, 8 by default; `MeetController.emptyMeet`).
- **Preferences** (`AppPreferences`: `NameFormat`, `ThemeChoice`, default course and lanes, `DateStyle`) are per computer like backup settings: `OsAppPreferences` (node `dev/onemeet/preferences`) in `Main`, `InMemoryAppPreferences` by default (tests). File → Preferences (`PreferencesDialog`). The theme goes through the global `ThemeSetting.choice` that `OneMeetTheme` reads; the name format through `MeetEditor.nameFormat` → `MeetSession(snapshot, nameFormat)`, so show athletes with `session.nameOf(athlete)` / `swimmerName`, not `sortName` (sort by `sortName` still). Change descriptions and messages keep `displayName`.
- **Next meet**: `:core` `MeetTemplate.from` copies settings, events (official mark dropped), sessions, records and standards, moving dates by the start-date shift (an age-up of Dec 31 stays Dec 31); `MeetController.createFromTemplate`, `NextMeetDialog` (File → New Meet from This One).
- "New meet", "Save As" and "Save Copy As" refuse to overwrite an existing file, even after the OS dialog confirmed the replace.
- **Save As** (`MeetController.saveAs`) = `saveCopyAs` (VACUUM INTO) + `load` of the new file, so it reuses open's path: the old file gets a last backup in `closeMeet`, the new one its own backup folder, and both stay in recent. The old file is deliberately **not deleted**. Every window gets a new editor (they're keyed on the editor/file); `Main` keeps each window's screen in `shownScreen` (`App(initialScreen, onScreenChange)`) so the view doesn't jump. File dialogs start in the open meet's folder.
