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
One Meet (desktop) ──PUT changed documents──▶ results server(s) ──▶ CDN ──▶ phones / web
   │                   (one uploader per copy)     (SQLite or S3/R2)       (re-read meet.json every 5 s)
   └── or a server built into the desktop app (pool Wi-Fi, no internet), or a folder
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
| `meet.json` | Name, dates, course, lanes; sessions (number, title, day, warm-up, start, event keys in order); every event's summary (key, number, round, title, status, heats swum of heats, estimated start, official); what's swimming now; when it was published; `docs`: every other document's fingerprint |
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
`meet.json`, shows sessions and events with their status, an event's heats and results, and team scores.
Every 5 s it re-reads `meet.json` (`max-age=2` on a results server) and redraws only if it changed; other
documents are read as `<path>?v=<fingerprint>` from `meet.json`'s `docs`, a new address whenever the
document changes, so a cache or CDN in front can never hand out an old copy and the documents themselves
can be cached. The same works on every destination (folder, local network, results server). It is the
reference reader of the format until the apps exist, and stays useful afterwards for spectators without
the app.

## Backend (phases 2 and 2b, built)

A small Ktor service (`:server`, Ktor 3 on the CIO engine) sharing `:live`; the API is in `LiveApi.kt`:

- `POST /meets` → meet code (six letters/digits, no look-alikes) + upload token + the spectators' URL +
  `publishTo` (the server's copies, below). A server can require an access key for this
  (`ONEMEET_CREATE_KEY`).
- `PUT`/`DELETE /meets/{code}/{path}` with `Authorization: Bearer <token>` and `X-OneMeet-Version`; a
  write older than the stored version is refused with 409 (the desktop treats that as done), an equal
  one is a harmless repeat. Only the live documents' paths, at most 2 MB each. The reply's
  `X-OneMeet-New-Meet: true` says the server had no `meet.json` for the meet before.
- `GET /meets/{code}/{path}` with ETags (a query string is ignored); `/meets/{code}/` is the viewer page
  (One Meet uploads it). `meet.json` is cacheable for 2 s, everything else for 5 s.
- `GET /meets?date=…`: meets swimming that day (default today); `/` lists today's meets for spectators
  without a link.

### Scaling and outages (phase 2b)

The data is small (a big meet is a few MB), written by one laptop per meet, and can always be rebuilt
from the meet file; the load is reads by spectators. So:

- **Storage** is behind `DocumentStore`: `SqliteStore` (one file, one machine) or `S3Store` (any
  S3-compatible object storage: Cloudflare R2, Backblaze B2, AWS S3, MinIO; objects
  `meets/<code>/<path>` with the version in metadata, `days/<date>/<code>` markers for listing).
  `S3Client` is our own SigV4 client on `java.net.http` (no AWS SDK). With object storage the server
  instances are stateless, so any number can run; `CachedStore` keeps reads for 2 s per instance.
- **Reads scale through a CDN** in front: `meet.json` is the only document readers poll, and the rest are
  fetched by fingerprint. R2 charges nothing for egress, the main cost at this load. The in-memory
  change stream (SSE) of phase 2 is gone: it couldn't work across instances.
- **Tokens aren't stored**: a meet's upload token is HMAC-SHA256(`ONEMEET_SECRET`, code), and a meet exists
  on a server once a document is uploaded. Every copy of the server that shares the secret therefore
  accepts the same meet.
- **Copies with other providers**: a server lists every copy (`ONEMEET_PUBLISH_TO`, e.g. one deployment on
  each of two providers, each with its own storage); `CreatedMeet.publishTo` tells One Meet, which runs an
  independent publisher per copy (its own uploader, retries and status), so an outage at one never holds
  up the other, and a copy that comes back is caught up by its publisher's retries. Spectators' address
  (`ONEMEET_PUBLIC_URL`, your own domain) points at whichever copy is up: a DNS change. Server-side
  replication was rejected: writing to a second bucket "best effort" leaves gaps after an outage, and
  failing writes when either bucket fails defeats the point.
- **A server that lost a meet** (purged, restored from an old backup, a fresh copy) answers
  `X-OneMeet-New-Meet: true` to an upload after One Meet had sent it `meet.json`; `HttpSink` then throws
  `DestinationEmptied` and the uploader sends everything again.
- Known gap: an `S3Store` write reads the stored version, then writes; two instances writing the same
  document at the same moment could race. One Meet sends a meet's documents one at a time, so this needs a
  retried upload to land late, and the next change corrects it.

Meets idle for 30 days are deleted. Running it: [results-server.md](results-server.md).

On the desktop, **The internet** destination registers the meet on first use and keeps the registration
(code, token, URL, copies) in this computer's preferences per meet file and server, so the address survives
restarts; **New address…** forgets it and registers again. `HttpSink` versions are the clock in
milliseconds, forced to rise.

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
| 2b (built) | Object storage, stateless tokens, copies with several providers, polling by fingerprint | One store contract run on SQLite and a fake S3 server that checks signatures; AWS's SigV4 examples; desktop → two servers end-to-end, one stopped and restarted |
| 3 | Android and iOS app (read only); wasm viewer | Shared client/view-model tests; Compose UI tests; iOS build on the macOS CI runner |
| 4 | Follow a swimmer, push notifications, meet search | Server tests with fake push services |

## Open decisions

1. Who hosts the backend, and who pays. Recommended: two stateless deployments on different providers,
   each with S3-compatible storage (R2 first), behind your own domain and a CDN. Nothing is deployed yet.
2. Store accounts: Apple Developer ($99/year, builds need macOS) and Google Play ($25 once); both need a
   privacy policy because the apps show minors' names and ages (phase 3).
3. Defaults for what's public: ages (on), DQ reasons (off), whether a team can ask to hide its swimmers.
4. Push notifications in the first app release or later.
