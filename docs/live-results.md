# Live results: design

How One Meet gets a running meet (sessions, heats, results, scores) onto spectators' phones. This is the
plan behind TODO.md §10 "Live results" and §13 "Later: other platforms"; the phases at the end are tracked
there.

## Goals and constraints

- **The desktop app stays offline-first.** Publishing is optional, never blocks or slows the Run screen,
  and a dropped connection only delays updates.
- **One source of truth:** the meet file on the desktop. Phones only read.
- **Pool deck networks are bad.** Every upload is idempotent; a reconnect simply sends the latest state.
- **Privacy:** results of minors are public, but only what a printed heat sheet or results sheet shows.
- **One format for everyone:** the desktop publisher, the backend, the phone apps and the web viewer use
  the same Kotlin classes (`:live`), so they can't drift apart.

## Approach: publish documents, not edits

The desktop doesn't stream the change history (it holds birth dates and contacts, and records every
correction). After a change it rebuilds a public **projection** of the meet, split into a few JSON
documents, and uploads only the documents whose content changed.

```
One Meet (desktop) ──PUT changed documents──▶ backend ──▶ phones / web
   │                                            └── "documents X, Y changed" stream
   └── or the same API from a server built into the desktop app (pool Wi-Fi, no internet)
```

Consequences:

- Undo, corrections, renumbered or deleted events reach phones with no special code: the next projection
  simply differs (deleted documents are deleted).
- Retrying is safe, and there is no queue to replay after being offline.
- Each document is small (an event is a few KB), so one result is one small download per phone.

## The format (`:live`, `dev.onemeet.live`)

Kotlin data classes with kotlinx-serialization. Every document carries `format` (the format version,
currently 1). Readers ignore unknown fields, so adding fields doesn't need a new version; removing or
changing the meaning of one does.

| Document | Contents |
|---|---|
| `meet.json` | Name, dates, course, lanes; sessions (number, title, day, warm-up, start, event keys in order); every event's summary (key, number, round, title, status, heats swum of heats, estimated start, official); what's swimming now; when it was published |
| `events/<key>.json` | One event round: records to beat, heats with lanes (swimmer, age, team, seed), unseeded entries, results by result group (place, time, status, splits, DQ, records broken, standard achieved, points) |
| `scores.json` | Team standings for each score filter (all events, each gender, each age group) and whether the meet scores |
| `teams.json` | Teams with their swimmers (name, age) and the event keys each swims, for "follow a swimmer" |

An event's **key** is its number plus round: `12` for a timed final, `12P`, `12S`, `12F`, `12SO` for
prelims, semis, finals and a swim-off.

**Event status** is derived, never typed:
`NOT_SEEDED` → `SEEDED` → `SWIMMING` (some heats swum) → `DONE` (every seeded swimmer has a result) →
`OFFICIAL` (the referee's mark).

**Now swimming** = the heat after the last heat with a result, in swimming order (sessions in order, then
events not in a session). Before the first result there is none.

**Estimated starts** are the Sessions screen's timeline (the same as on heat sheets).

**Privacy rules** (enforced in the builder, tested):

- Published: names in the meet's name format, age, team code and name, seed times, results.
- Never published: birth dates, registration ids, team contacts, fees, check-in, watch times.
- DQ reasons are published only when the person going live chooses to (off by default); otherwise "DQ".
- Results are marked unofficial until the referee makes them official.

## Desktop side

- `LiveFeed.build(session, options)` (`composeApp` commonMain, `live/`) turns a `MeetSession` into
  `path → JSON` documents. Pure and deterministic (the publish time is passed in), unit-tested.
- `LiveUploader` (desktop) compares documents with what it last sent and writes only changed ones, then
  deletes documents that are gone. It remembers each successful write, so a failure part way resumes.
- `LivePublisher` (desktop) watches the meet's revision, waits ~1 s for quiet, builds off the UI thread,
  uploads, and retries with growing waits (2 s … 60 s) while the destination fails. It exposes a status:
  off / up to date / sending / failing (with the reason and how many documents wait).
- Destinations (`LiveSink`):
  - **Folder**: writes the documents and the viewer into a folder (a shared drive, a synced folder or a
    static web host).
  - **This computer's network** (`LiveServer`, the JDK's `jdk.httpserver`, no new library): serves the
    documents and a small web viewer to phones on the pool's Wi-Fi.
  - **Backend** (phase 2): HTTPS PUT with the meet's upload token.
- **Going live is a choice made on this computer, each time a meet is opened** (File → Go Live…). Nothing
  is stored in the meet file, so a copied meet file never starts publishing on another laptop. The last
  choices (destination, port, folder, DQ reasons) are remembered in this computer's preferences.

### The web viewer

A single self-contained page (`index.html`, no libraries) published with the documents. It reads
`meet.json`, shows sessions and events with their status, an event's heats and results, and team scores,
and re-reads every 10 s (only `meet.json` unless the open event changed). It is the reference reader of
the format until the apps exist, and stays useful afterwards for spectators without the app.

## Backend (phase 2, built)

A small Ktor service (`:server`, Ktor 3 on the CIO engine) sharing `:live`; the API is in `LiveApi.kt`:

- `POST /meets` → meet code (six letters/digits, no look-alikes) + upload token + the spectators' URL.
  A server can require an access key for this (`ONEMEET_CREATE_KEY`).
- `PUT`/`DELETE /meets/{code}/{path}` with `Authorization: Bearer <token>` and `X-OneMeet-Version`; a
  write older than the stored version is refused with 409 (the desktop treats that as done), an equal
  one is a harmless repeat. Only the live documents' paths, at most 2 MB each.
- `GET /meets/{code}/{path}` with ETags; `/meets/{code}/` is the viewer page (One Meet uploads it).
- `GET /meets/{code}/changes`: server-sent events (`changed`, a `LiveChange`), heartbeat every 20 s.
- `GET /meets?date=…`: meets swimming that day; `/` lists today's meets for spectators without a link.

Storage: one SQLite file (tokens as SHA-256 hashes); meets idle for 30 days are deleted. One instance
(change notifications are in memory). Running it: [results-server.md](results-server.md).

On the desktop, **The internet** destination registers the meet on first use and keeps the registration
(code, token, URL) in this computer's preferences per meet file and server, so the address survives
restarts; **New address…** forgets it and registers again (e.g. after the server purged the meet).
`HttpSink` versions are the clock in milliseconds, forced to rise.

## Apps (phase 3)

One Compose Multiplatform app for Android and iOS (`:mobileApp`), sharing `:live` and a client
(`LiveClient`: fetch with ETags, follow the change stream, fall back to polling every 15 s). `:core`
gets its iOS targets back. Screens: find a meet (code / QR / list), sessions → events with status, an
event's heats and results, team scores, followed swimmers and teams. A wasm build of the same UI can
replace the simple web viewer.

## Later (phase 4)

Follow a swimmer with push notifications (APNs / FCM from the backend: "swims in about 10 minutes",
"1:02.34, 3rd"), meet search by place and date.

## Phases

| Phase | Ships | Checked by |
|---|---|---|
| 1 (built) | `:live` format, `LiveFeed` builder, uploader and publisher, folder and local-network destinations, web viewer, File → Go Live… | Builder tests (content and privacy); uploader/publisher tests with a fake destination (changes only, deletes, failure and retry); a real HTTP test against `LiveServer`; UI test of the dialog |
| 2 (built) | Backend; publisher sends to it | Ktor test-server tests; desktop → backend end-to-end test (real server on a port) |
| 3 | Android and iOS app (read only); wasm viewer | Shared client/view-model tests; Compose UI tests; iOS build on the macOS CI runner |
| 4 | Follow a swimmer, push notifications, meet search | Server tests with fake push services |

## Open decisions

1. Who hosts the backend, and who pays. The server runs anywhere a container with a disk runs; nothing is
   deployed yet.
2. Store accounts: Apple Developer ($99/year, builds need macOS) and Google Play ($25 once); both need a
   privacy policy because the apps show minors' names and ages (phase 3).
3. Defaults for what's public: ages (on), DQ reasons (off), whether a team can ask to hide its swimmers.
4. Push notifications in the first app release or later.
