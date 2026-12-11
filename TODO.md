# One Meet — Feature Roadmap

This is the feature backlog for a lightweight, fast, intuitive alternative to Hy-Tek Meet Manager.
**One Meet is a desktop app first**: it must install and run on any Windows, macOS or Linux laptop,
fully offline. Mobile apps are limited to following a meet (live results, section 10); running a meet on mobile is out of scope for now (see section 13).
It covers the work of running a swim meet end to end: setup, entries, seeding, running the meet,
scoring, reports and data exchange.

Legend: `[x]` done · `[ ]` to do · **P0** needed to run a real meet · **P1** expected by most meets · **P2** advanced / differentiator

Every feature ships with unit tests in `commonTest`. Pure logic belongs in `:core`, and the UI stays thin.

---

## 0. Foundations
- [x] Kotlin Multiplatform project (`:core` for JVM / wasm, `:composeApp` desktop)
- [x] CI workflow (`./gradlew check` + installers); **currently manual-only**. Builds and tests run locally for now
- [ ] **P1** Re-enable automatic CI on push/PR
- [x] **P0** Persistence: SQLDelight + SQLite (`:data`), every core model incl. relay legs, results and splits
- [x] Schema versioning: `user_version` + committed schema snapshots, migrations verified in `check`, backup copy before upgrading, refuses files from newer versions
- [x] Integrity in the database: foreign keys, CHECK constraints, unique athlete-per-event / relay-letter / event number+round
- [x] Every write committed immediately (`synchronous=FULL`); failed multi-record writes roll back
- [x] **P0** One SQLite file per meet (`.onemeet`): new, open, open recent, save copy as, close; reopens the last meet on start
- [x] **P0** Editing screens write through `MeetRepository` and refresh the view (`MeetEditor`: cross-record rules, one transaction per edit, reload after every write)
- [x] **P0** New empty meet (File → New Meet…) that opens meet setup first
- [x] Headless Compose UI tests of the editing flows, and generated app screenshots
- [x] **P1** Repository change notifications (Flow) so several windows stay in sync: `MeetRepository.revision`, editors follow it; Window → New Window; one shared undo list; saving a record deleted in another window is refused
- [ ] **P2** Check several windows on a real display (Windows, macOS, Linux)
- [x] **P1** "Save As" that moves the working file (File → Save As…, Ctrl+Shift+S; the old file is kept as it was; history, undo and the current screen come along)
- [x] **P1** Warn when a meet file is already open in another One Meet instance (`MeetLock`: hidden `.Name.onemeet.lock` with an OS lock; "Open anyway" / Cancel)
- [x] **P0** Change history ("binlog") in every meet file: each write is logged in the same transaction as a versioned JSON change, grouped into described actions; replay rebuilds the meet at any action or time; append-only (triggers); `verifyHistory`; `:data:meetHistory` debugging tool
- [x] **P1** History screen in the app: browse actions (searchable), see what each changed in words, "restore to here" as a new file (File → Change History)
- [x] **P2** Per-record history view (every change to one athlete or entry): History on the athlete details and on entry rows
- [x] **P1** Record the app version (and computer name) on each history action (`change_batch.origin`, schema v12)
- [ ] **P1** Compact / purge history (privacy requests for deleted athletes, very long meets): a new file whose history starts with a baseline
- [x] **P0** Undo/redo for every edit: `MeetDiff` per action in `MeetEditor`, applied as a new recorded action ("Undo: …"); Edit menu + shortcuts, "Undo" prompt after deletions; refuses if the records changed since; last 100 actions per session
- [x] **P0** Automatic backups (on open, every 5 min if changed, on close) to the per-user app-data folder, newest 20 per meet; File → Restore from Backup (as a new file) and Open Backups Folder
- [x] **P1** Backup settings (File → Backup Settings): interval, number kept, a second backup folder (e.g. a USB stick or network drive) that catches up when reconnected
- [x] **P1** Keep undo/redo across reopening a meet: stacks stored in the file (`undo_action`, schema v3), written in the edit's transaction, dropped on open if they no longer match
- [ ] **P2** Check the second-folder picker on Windows and macOS (Linux checked: GTK-look JFileChooser works); consider a nicer picker
- [ ] **P2** Purge deleted athletes' personal data from the saved undo list together with the history purge
- [ ] **P1** Verify Ctrl+Z inside a text field undoes typing, not a meet change, on Windows and macOS (checked on Linux: the text field keeps Ctrl+Z)
- [x] **P1** Data integrity check (orphaned entries, duplicate athletes, swimmers in two lanes): Meet → Check meet (`MeetCheck`)
- [x] **P1** Preferences: name format (Last, First / First Last), default course and lanes, colour theme (File → Preferences, per computer). Time display left as it is (one format everywhere)
- [x] **P0** Keyboard-first operation: every action reachable without a mouse, command palette (Ctrl+K / Cmd+K), shortcut cheat sheet (Help → Keyboard Shortcuts opens the guide page)
- [ ] **P1** Multi-user / networked mode over the local network (e.g. a check-in desk laptop next to the timing laptop)
- [ ] **P2** Localisation (i18n of UI strings, date/number formats)

## 0b. Desktop distribution
- [x] Native installers configured: `.msi` / `.exe` (Windows), `.dmg` (macOS), `.deb` / `.rpm` (Linux), each with a bundled Java runtime
- [x] Trimmed runtime (only the JDK modules the app needs)
- [x] Windows per-user install (no admin rights needed on club/school laptops), stable upgrade UUID
- [x] CI job that builds installers on Windows x64, macOS arm64 + x64 and Linux x64 (manual-only for now)
- [x] `.onemeet` file association: double-click opens the meet (Windows/Linux arguments, macOS open-file event)
- [x] **P0** Release workflow: on a `v*` tag, attach installers to a GitHub Release (`release` job in ci.yml; CI is still manual-only, so run it on the tag)
- [x] **P0** App version from git tag (single source of truth) shown in an About dialog (`BuildInfo.VERSION` from `onemeet.version`; CI passes the `v*` tag)
- [ ] **P1** Windows code signing (no SmartScreen "unknown publisher" warning)
- [ ] **P1** macOS signing + notarization (no Gatekeeper block)
- [ ] **P1** Automatic update check with one-click download of the new installer
- [ ] **P1** ProGuard release build to shrink the app further; measure installer size in CI
- [ ] **P1** App icon and branding for all three platforms
- [ ] **P1** Portable mode: a zip that runs from a USB stick, with no install and data stored next to the app
- [ ] **P1** Linux AppImage or Flatpak for distributions other than Debian/Fedora
- [ ] **P1** Windows on ARM and Linux arm64 builds
- [x] **P1** Crash reporting to a local log file, plus a "copy diagnostics" button for support (`CrashLog`; notice and Copy details on the next start; About → Copy details)
- [ ] **P2** HiDPI / small-screen QA: usable at 1366×768 and on 4K displays at 200 %

## 0c. Laptop / deck workflow
- [x] **P0** Printing: heat sheets, lane timer sheets, results and labels straight to any system printer, plus PDF export (File → Print or Save; labels on Avery 5160 / L7160 sheets)
- [x] **P1** Embed a Unicode font in PDFs (Liberation Sans: Latin incl. Central European, Vietnamese, Greek, Cyrillic)
- [ ] **P2** CJK names in PDFs (needs a large font, or using one installed on the computer)
- [ ] **P1** Second window on another screen: announcer view, scoreboard or results display for a projector/TV
- [ ] **P1** Resilience: autosave every change, so a crash or lost power loses nothing; reopen the last meet on start
- [ ] **P1** Serial (USB-to-RS232) and network connections to timing consoles, with port auto-detection
- [ ] **P2** Battery-friendly: no background CPU use when idle

## 0d. User guide
- [x] Web user guide built from Markdown (`:userguide`), with offline search, light/dark theme and mobile layout
- [x] Build fails on broken links/anchors/images and on pages missing from the navigation
- [x] Bundled with the app; Help → User Guide (F1) and a link on the welcome screen
- [x] Pages: welcome, installing, first meet, meet files, main window, heat sheets & seeding, shortcuts, troubleshooting, what's new
- [x] Screenshots of the app in the guide, rendered headless by the `Screenshots` test
- [x] Pages: setting up a meet, entries
- [ ] **P1** Publish the guide online (e.g. GitHub Pages) as well as in the app
- [x] **P1** Context help: a "?" on each screen that opens the matching guide page (Help in the screen bar and F1; `Screen.helpPage`)
- [ ] **P2** Printable PDF version of the guide for meet officials

## 1. Meet setup
- [x] Meet model: name, dates, course, pool, age-up date, individual entry limit
- [x] Courses SCY / SCM / LCM with SDIF course codes
- [x] Pool lane configuration: lane count, 0- or 1-based numbering, excluded lanes
- [x] **P0** Meet setup screen (create / edit / validate)
- [x] **P1** Date entry in the local format and a date picker (`DateStyle` preference, `DateField` with Material 3 `DatePickerDialog`)
- [ ] **P0** Meet types / rule presets: USA Swimming age group, Senior, High School (NFHS), College (NCAA), Masters, Para, YMCA, international (World Aquatics). Done: `MeetType` (schema v23) with Age group, Senior, High school, College, Masters filling in scoring, limits and Masters; to do: Para (classes), YMCA, international. The NFHS four-events-in-all limit: done (`Meet.maxEventsPerAthlete`, schema v27). College dual meet scoring preset: done. Typical event program per type: done (`EventPrograms`, filled into Add several events)
- [x] **P0** Sessions: session number, day, start time, warm-up times, events in a session, reorder events (Sessions screen; schema v4)
- [x] **P1** Renumber events in session order (one click, undoable)
- [ ] **P2** Drag and drop to reorder events in a session, and to move them between sessions
- [x] **P1** Entry limits per session and per day, plus relay-only limits (warnings; schema v6)
- [x] **P1** Entry fees (per individual event, relay, athlete surcharge, team fee) and entry deadlines (fees schema v11; deadline, late flag and late fee schema v21)
- [x] **P1** Masters settings: age-up on Dec 31, relay age groups by summed age (72-99, 100-119…) (meet type Masters, schema v17)
- [ ] **P1** Multiple meet locations or pools (e.g. separate diving well)
- [x] **P2** Meet templates: clone an earlier meet's events and settings into a new meet (File → New Meet from This One; `MeetTemplate`)

## 2. Event management
- [x] Event model: number, gender (Girls/Boys/Women/Men/Mixed), age group, distance, stroke, relay, round, qualifying time
- [x] Hy-Tek-style event titles ("Girls 11-12 100 Yard Freestyle")
- [x] **P0** Event editor: add / edit / delete with validation (distance fits the pool, unique number per round, live event title)
- [x] **P0** Event bulk create ("add 8&U, 9-10, 11-12, 13-14 for 50/100 of every stroke"): `EventSeries`, Events → Add several events at once
- [x] **P0** Rounds: timed finals, prelims → finals, prelims → semis → finals, with automatic finals events (Create finals [with semi-finals], Seed semi-finals, Seed finals)
- [x] **P0** Final formats: A final only; A/B; A/B/C (places by final; schema v9 `final_heats`)
- [x] **P2** Bonus heats (a separate heat for swimmers outside the finals): `Event.bonusHeat` (schema v26), seeded by `seedFinals` as exhibition swims in heat 1
- [x] **P1** Combined events: several age groups or genders swim together, scored separately (timed finals; `Event.resultsByGender`/`resultAgeGroups`, schema v24)
- [x] **P2** Combined relays (Masters relays placed by summed-age group; oldest swimmer outside Masters; `Event.relayResultGroup`)
- [ ] **P2** Combined prelims/finals (groups in finals)
- [x] **P1** Per-event seeding rules: heats order (fast→slow vs slow→fast), circle-seeded heats count, lane exclusions (schema v18, v22)
- [ ] **P1** Per-event qualifying and bonus time standards, cut-off ("slower than") times. Done: time standard sets (schema v16, Meet → Time standards, CSV) shown on the Run screen, results, heat and psych sheets; per-event qualifying time; "slower than" cut-offs (`Event.cutoffTime`, schema v26, an entry warning); to do: bonus standards
- [x] **P1** Event-level scoring overrides (non-scoring events, double points) (`Event.pointsFactor`, schema v19)
- [ ] **P2** Diving events: 1 m / 3 m, number of dives, judges count, DD tables, diving scoring sheets
- [ ] **P2** Para classifications (S/SB/SM 1-14), multi-class events, points-based results

## 3. Teams, athletes and relays
- [x] Team model (code, name, LSC) and Athlete model (names, gender, birth date, registration id)
- [x] Competition age on the meet age-up date (including the 29 February rule)
- [x] Relay entry model (letter, up to four distinct legs)
- [x] Athlete search by name or team (case-insensitive)
- [x] **P0** Athlete and team editors: add / edit / delete (unique team codes; moving an athlete moves their entries; deleting removes their entries)
- [x] **P1** Merge duplicate athletes (from Check meet; `MeetEditor.mergeAthletes`)
- [x] **P0** Relay editor: create relays, assign legs and alternates, change leg order after check-in (entry dialog; schema v5 `relay_alternate`)
- [x] **P1** Relay eligibility checks (age group of every leg, Masters summed age, mixed relay 2F+2M) (entry dialog and Check meet)
- [ ] **P1** Athlete detail page: entries, results, best times, achieved standards. Done: details panel with every swim (seed, heat/lane, result, place, points, time drop, standards and records achieved); to do: best times (need a times database)
- [ ] **P1** Registration verification (registration id format, membership status from an imported registration file)
- [x] **P2** Team contacts (coach name, email, phone) for invoices and reports (schema v20)

## 4. Entries
- [x] Entry model with seed time, seed course, NT, exhibition flag
- [x] Eligibility validation: age, gender, duplicate entry, individual entry limit, qualifying time (cross-course)
- [x] **P0** Entry editor per event: add / edit / remove individual and relay entries, eligible-athlete picker, live eligibility warnings (warn, don't block)
- [x] **P0** Entry grid: fast keyboard entry of athletes × events with live validation (Athletes → Entry grid: one swimmer at a time, a seed-time box per event)
- [x] **P1** Add or remove a swimmer from an event in the athlete's details (Add to event…, Remove); joining or leaving a seeded, unswum event clears its seeding (also in the entry grid)
- [x] **P0** Import entries from Hy-Tek Team Manager files (`.hy3`, `.cl2`/SDIF, `.zip` entry bundles): File → Import Entries; matching, update on re-import
- [x] **P1** Import events from Hy-Tek Meet Manager's timing-console event list (`generic.sch`): File → Import Events (`HytekSchedule`, `EventImport`); age groups from the names; tested on two real files
- [ ] **P1** Check the importers against real Team Manager / SDIF exports (built from the SDIF v3 spec and the hytek-parser layouts; no real files tested yet)
- [x] **P0** Scratches (before seeding, and deck scratches after seeding): Scratch/Unscratch on entries, SCR on the Run screen
- [ ] **P2** "Scratch rule" penalties (missed check-in/declared false start bars an athlete from later events)
- [x] **P1** Late entries and deck entries after seeding (insert into empty lanes or reseed)
- [ ] **P1** Proof-of-time / seed time verification against an imported times database
- [ ] **P1** Bonus events (athletes who made a standard in another event)
- [x] **P1** Entry reports: entries by team, entries by event (psych sheet), athletes over entry limit (Check meet), invoices
- [ ] **P1** Import entries from CSV and spreadsheet templates. Done: individual and relay entries from CSV (`EntriesCsv`, by event number); to do: an .xlsx template
- [ ] **P2** Online entry portal export/import

## 5. Seeding
- [x] Standard seeding: fastest heat last, minimum first-heat size (borrowing from heat 2)
- [x] Centre-out lane assignment for any lane count, 0-based pools, excluded lanes
- [x] Circle seeding of the top N heats
- [x] Seed-time ties and NT ordering broken by lot (deterministic for a given random seed)
- [x] Mixed-course seed times converted to the meet course before seeding
- [x] Finals selection from prelims, with swim-off detection for ties at the cut-off
- [x] Finals entries seeded from prelim times (A final full, B final before it)
- [x] **P0** Seeding screen: seed one, many, or all events; reseed; lock seeded heats (stored heat/lane per entry, schema v7)
- [x] **P0** Manual adjustments: move a swimmer to another lane or heat (or a new heat), swap lanes (Move… on the heat sheet)
- [x] **P1** Positive check-in (deck seeding): seed only athletes who checked in before the deadline (per event; schema v13)
- [x] **P1** Seed heats slowest-first vs fastest-first, alternate lanes, seed by age group within the event (per event, schema v22)
- [x] **P1** Swim-off events created from detected ties (finals bubble: Create swim-off; Seed finals then uses its order)
- [x] **P1** Exhibition / non-conforming swimmers seeded into the slowest heats (per event)
- [x] **P1** High school dual-meet seeding (lanes assigned by team, not by time): `Team.lanes` (schema v28), `Seeder.seedByTeam`
- [ ] **P2** Timeline estimation: per-heat durations, session end time, "running X minutes behind". Done: estimated event starts and session length/end (`:core` `Timeline`, fixed 30 s / 60 s gaps); to do: "running behind" (needs result timestamps), adjustable gaps

## 6. Running the meet (Run module)
- [x] Result model: time, status (OK / DQ / DNF / DFS / NS / SCR), cumulative splits, DQ reason
- [x] Placing: ties share a place, exhibitions unplaced, invalid swims grouped by status
- [x] **P0** Run screen: current event/heat, lane grid, keyboard quick-entry of times (`5987` → 59.87), NS/DNF/DFS/SCR/DQ with reason, live places
- [ ] **P0** DQ entry with rule-book codes (USA Swimming, NFHS, NCAA, World Aquatics) and descriptions. Done: World Aquatics infraction sheet (13 Mar 2026) with rule numbers in the DQ drop-down, grouped by section, typed rule numbers expand (`DqReasons`, `DqCode`); to do: USA Swimming / NFHS / NCAA code tables and loading a Meet Manager DQ code file per meet (need real files)
- [ ] **P0** Advance heat / event, results publishing per event, "official" flag. Done: official flag (schema v15) locks results, "Results official, next event", unofficial note on printed results; to do: publishing per event (needs web results / exports)
- [ ] **P0** Backup times: buttons and watches; choose the official time from pad/buttons/watch per rule book. Done: up to three watch times per swim (Run screen → Watch times), official = middle of three / average of two (schema v10); to do: buttons and pads (with a timing console)
- [ ] **P0** Timing console interface: Colorado Time Systems (System 6 / Gen7), Daktronics OmniSport, Omega ARES/Quantum, Swiss Timing; serial and network
- [ ] **P1** Splits and reaction times captured from the console
- [ ] **P1** Relay take-off judging: pad exchange times, early take-off detection and auto-DQ suggestion
- [ ] **P1** Scoreboard output (CTS / Daktronics / Omega), including athlete names and team codes
- [x] **P1** Record-breaking and time-standard flags shown immediately on time entry (Run screen)
- [x] **P1** Automatic creation and seeding of finals once prelims are official (Seed finals: needs every prelims result; reports bubble ties)
- [ ] **P2** Video replay / touchpad-dispute workflow notes per heat
- [ ] **P2** Announcer view (current heat, lanes, names, records to watch)

## 7. Scoring
- [x] Individual and relay points tables, with presets (16-place, 8-place, dual meet)
- [x] Points split evenly between tied swimmers
- [x] Max scorers per team (individual and relay); non-scoring swimmers don't take a scoring place
- [x] Team standings with tied ranks
- [x] **P0** Team score screen: by gender, by age group, combined; live update as results arrive (Scores screen, Team Scores report, scoring preset in meet setup, schema v8)
- [x] **P1** High-point individual awards by age group (with tie-breaking rules): `:core` `HighPoint`, Scores screen, High-Point Awards report
- [x] **P2** High-point options: count relay points, choose the age groups, top-N award labels (`Meet.highPointRelays`/`highPointAgeGroups`, schema v25; `ReportKind.HIGH_POINT_LABELS`)
- [x] **P1** Dual / tri / quad meet scoring (head-to-head team pairs): `HeadToHead`, Scores screen "Head to head", Team Scores printout; college dual meet preset (9-4-3-2-1, relays 11-4-2)
- [ ] **P1** Diving scores counted into team totals
- [ ] **P2** Para points scoring (World Para Swimming points tables)
- [ ] **P2** Custom scoring formulas (e.g. FINA/World Aquatics points)

## 8. Records and time standards
- [x] **P1** Records database: meet, pool, team, LSC, national; by course, gender, age group, event (record sets in the meet file, schema v14; Meet → Records)
- [ ] **P1** Import records (Hy-Tek `.rec`, CSV) and export updated records after the meet. Done: CSV import/export, Masters records files (INAT/IWRL `.scy/.scm/.lcm`); to do: Hy-Tek `.rec` (layout not published: needs a real sample file)
- [x] **P1** Record-broken report and automatic record updates (with approval): Records window, "Update records", results notes
- [ ] **P1** Time standards database (AAAA…B, JO cuts, sectionals); import from `.st2` / CSV
- [x] **P1** Achieved-standards report per athlete (Standards Achieved printout)
- [ ] **P2** Record certificate printing

## 9. Reports and printing
- [x] **P0** Psych sheet (entries ranked by seed time per event)
- [ ] **P0** Heat sheet / meet program (by session, in 1 to 3 columns, with records and time standards). Done: by session, one column, records and seed-time standards, estimated start time per event; to do: 2–3 columns
- [x] **P0** Lane timer sheets (a page per lane, seeded heats, three watch columns)
- [ ] **P0** Results (by event, by session, by team) with splits, DQ descriptions and exhibition marks. Done: by event for the meet or a session, DQ reasons, exhibition marks, by team (Results by Team printout); to do: splits
- [ ] **P0** Team scores report
- [ ] **P1** Award labels (by place, age group), with Avery label templates
- [ ] **P1** Meet summary, entries and check-in sheets, scratch sheets, DQ report, invoices
- [x] **P1** Print preview: every page before printing or saving (Print or save → Preview…; drawn from the printed PDF)
- [x] **P1** Print any per-event report for a single event (Print or save → One event; Print results… on the Run screen, Print… on the Events screen)
- [x] **P1** Export any report as PDF, HTML or CSV (`ReportFormat`, `ReportHtml`, `ReportCsv`; Print or Save → Save as)
- [ ] **P2** Report designer (choose columns, headers and logos)

## 10. Data exchange
- [ ] **P0** SDIF v3 (`.sd3` / `.cl2`) import and export — the governing-body results interchange format
- [ ] **P0** Hy-Tek `.hy3` entries/results import and results export back to team management software
- [ ] **P1** Registration file import (athlete roster, ids, birth dates)
- [ ] **P1** HTML results export compatible with common results-hosting sites
- [ ] **P1** Live results (design: `docs/live-results.md`), in phases:
  - [x] Phase 1: published format (`:live`), `LiveFeed` builder, uploader and publisher (changed documents only, retries), local-network web server and folder destinations, phone web viewer, File → Go Live… and the rail's Live indicator. Not yet tried on a real display, a real phone or a real pool network
  - [x] Phase 2: results server (`:server`, Ktor + SQLite: upload tokens, versions, ETags, change stream (replaced in 2b), meet list, access key, purge after 30 days; `docs/results-server.md`) and File → Go Live… → The internet (registration kept per meet file, New address…). Not yet deployed anywhere (needs a hosting decision), the Docker image not built (no container runtime on the dev machine)
  - [x] Phase 2b: scaling and surviving a provider's outage. The server keeps documents in SQLite (one machine) or S3-compatible object storage (`S3Store`: R2, B2, AWS, MinIO; any number of instances, a 2 s in-memory read cache); upload tokens are worked out from a shared secret (HMAC), so every copy of the server accepts a meet; a server lists its copies (`ONEMEET_PUBLISH_TO`) and One Meet publishes to each independently; a server that lost a meet is sent everything again; the viewer re-reads meet.json every 5 s and other documents by fingerprint (`?v=`), so a CDN can sit in front (the in-memory change stream is gone). Not yet tried against real object storage (checked with a fake S3 server that verifies signatures, and AWS's signing examples) or deployed
  - [ ] Results server: rate limiting, an admin view to remove a meet, a deployment recipe (e.g. Fly.io / Cloud Run + R2) and CI building the image
  - [ ] Live results: instant updates again (a shared message system such as Redis), if 5 s turns out to be too slow
  - [x] Phase 3a: the spectators' app shared code (`:spectator`, Compose Multiplatform on JVM and wasm): find a meet by link or code (recent meets, "Live today"), events by session with "Now swimming", an event's results and heats, team scores, follow swimmers (kept on the device) with their heat, lane and result; `LiveClient` (ETag, fingerprints) and `MeetFollower` (5 s, keeps data through outages). Tested against a real results server; wasm build checked in Chrome. Not yet on a phone
  - [x] Phase 3b, Android: `:androidApp` (shared UI, system Back, share a meet link to the app, edge to edge, phone storage, launcher icon; release build R8-shrunk to 1.4 MB). Checked with Robolectric (the activity following a meet on a real results server, Back) and lint. Not yet run on a real phone or emulator, not signed
  - [ ] Phase 3b, iOS: built and run in the simulator (December 2026, `tools/ios-check.sh` on a Mac with Xcode 27.2, an iOS 18.3 simulator: the Kotlin tests pass and the app follows a test meet without crashing). iOS targets for `:live`/`:spectator` (Ktor Darwin engine, NSUserDefaults store, AVFoundation QR scanning; the Kotlin compiles on Linux and `check` keeps it compiling), the SwiftUI shell `iosApp/` (XcodeGen), and the CI job `ios` (simulator tests, app build, screenshots following a test meet). To do: look over its screenshots, run the CI job `ios` once, scan a QR code and follow a meet on a real iPhone (needs signing)
  - [x] QR codes: the Live results dialog shows one of the address (choose which with two networks); the Android app scans it (CameraX + ZXing, no Play services; camera asked for on first use). Checked by decoding the dialog's rendered pixels and synthetic camera frames, and Robolectric (permission refused, cancel); not yet with a real camera
  - [ ] Spectators' app: open meet links directly (app links once the results server's domain is known), release signing and store listings (needs store accounts and a privacy policy), a CI job that builds the APK
  - [ ] Spectators' app: dates in the phone's format (shown ISO now), team view (all of a team's swims), notifications (phase 4)
  - [ ] Phase 4: follow a swimmer with push notifications (APNs / FCM), meet search by place and date
  - [ ] "now swimming" from the Run screen's selected heat rather than the last result; estimated starts recalculated from the actual progress
- [ ] **P2** Real-time feed API (JSON/WebSocket) for mobile apps and broadcasts (live results phase 2 covers apps; broadcasts/scoreboards still to do)
- [ ] **P2** Lenex (`.lef` / `.lxf`) import/export for international meets

## 11. Utilities
- [x] Course conversion SCY ↔ SCM ↔ LCM (approximate factors; distance-freestyle equivalents)
- [ ] **P1** Replace the default conversion factors with the governing body's published table, with meet-level overrides
- [x] **P1** Purge results / entries / seeding for an event, session or meet (`MeetEditor.purge`, Events → Purge…)
- [ ] **P1** Renumber events, merge meets, copy entries between meets
- [ ] **P2** Audit log of every change (who, when, before/after) for meet referee review

## 12. Quality and UX goals (non-functional)
- [ ] Cold start under 2 s on a five-year-old laptop; every screen interaction under 50 ms with 2,000 athletes and 10,000 entries (benchmark suite)
- [ ] Installer under 80 MB; memory use under 400 MB for a large meet
- [ ] Works fully offline; network features are optional
- [ ] Accessible: full keyboard operation, screen-reader labels, high-contrast theme
- [ ] Onboarding: a sample meet, inline help, sensible defaults for every meet type
- [ ] Property-based / fuzz tests for seeding, ranking and file parsers
- [ ] Golden-file tests for every importer/exporter and report
- [ ] UI tests for critical flows (enter time → place → score)

## 13. Later: other platforms
`:core` stays multiplatform (JVM + wasm), so these remain possible without a rewrite.
- [ ] Web (wasm) read-only viewer for live results / heat sheets on spectators' phones (live results phase 3; a plain web viewer ships with phase 1; the `:spectator` wasm build runs but is ~13 MB, so it isn't published yet)
- [ ] Android tablet app for deck-side entry and check-in; needs the Android SDK in CI
- [ ] iOS / iPadOS app; needs the iOS targets back in `:core` and a macOS CI runner
