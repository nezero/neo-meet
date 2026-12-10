# Running a One Meet results server

The results server (`:server`) lets One Meet publish a meet's live results to an address anyone can open
(File → Go Live… → The internet). It's one small JVM service. It keeps documents in a SQLite file (one
machine) or in S3-compatible object storage (as many instances as you like, on any provider).
Design and API: [live-results.md](live-results.md) and `live/src/commonMain/kotlin/dev/onemeet/live/LiveApi.kt`.

## Build

```bash
./gradlew :server:installDist          # → server/build/install/onemeet-server (bin/onemeet-server)
./gradlew :server:test
```

Run it directly (Java 17+):

```bash
PORT=8080 ONEMEET_DB=/var/lib/onemeet/live.db ONEMEET_PUBLIC_URL=https://live.example.org \
  ONEMEET_CREATE_KEY=choose-a-long-random-key server/build/install/onemeet-server/bin/onemeet-server
```

Or as a container (`server/Dockerfile` copies the installed app onto a Java 21 runtime). Not yet built
with a real Docker: the dev machine has no container runtime.

```bash
./gradlew :server:installDist
docker build -t onemeet-server server
docker run -p 8080:8080 -v onemeet-data:/data \
  -e ONEMEET_PUBLIC_URL=https://live.example.org -e ONEMEET_CREATE_KEY=... onemeet-server
```

## Settings (environment)

| Variable | Default | Meaning |
|---|---|---|
| `PORT` | 8080 | Port to listen on (HTTP). Put HTTPS in front: a hosting platform's, or a reverse proxy. |
| `ONEMEET_SECRET` | kept in the SQLite file | Upload tokens are worked out from it (HMAC), at least 16 characters. **Required with object storage**, and the **same on every instance and every copy**. Changing it locks every live meet out (One Meet then says to choose New address). |
| `ONEMEET_PUBLIC_URL` | taken from each request | The address spectators use, e.g. `https://live.example.org`. Set it behind a proxy or CDN, or meet links show the internal address. |
| `ONEMEET_CREATE_KEY` | none | When set, publishing a **new** meet needs this key (One Meet's "Access key"). Set it on any public server, or anyone can publish. |
| `ONEMEET_KEEP_DAYS` | 30 | Meets not updated for this many days are deleted (checked every 6 hours), so swimmers' names aren't kept for ever. |
| `ONEMEET_PUBLISH_TO` | none | Comma-separated addresses of **every copy** of this server (see below), the same list on each. One Meet uploads to each one. Empty = only the server One Meet registered with. |
| `ONEMEET_DB` | `onemeet-live.db` (`/data/onemeet-live.db` in the container) | The SQLite file, when not using object storage. Keep it on a persistent volume. |
| `ONEMEET_S3_BUCKET` | none | Use object storage, in this bucket. |
| `ONEMEET_S3_ENDPOINT` | none | e.g. `https://<account-id>.r2.cloudflarestorage.com`, `https://s3.us-west-004.backblazeb2.com`, `https://s3.us-east-1.amazonaws.com`. Addressed path-style (`<endpoint>/<bucket>/<key>`). |
| `ONEMEET_S3_REGION` | `auto` | `auto` for R2; the bucket's region elsewhere (signatures include it). |
| `ONEMEET_S3_ACCESS_KEY`, `ONEMEET_S3_SECRET_KEY` | none | A key that can read, write, delete and list in that bucket only. |

## Storage

- **SQLite** (default): one file, one instance. Fine for a club or a region. Needs a persistent disk
  (a VM, Fly.io with a volume); platforms without one (plain Cloud Run) lose the data.
- **Object storage** (`ONEMEET_S3_BUCKET`): the instances keep nothing, so any number can run behind a
  load balancer and they can scale to zero. Cloudflare R2 is the best value here: the data is tiny
  (a big meet is a few MB) and R2 doesn't charge for downloads, which is where the cost of a crowd is. Any
  S3-compatible store works (Backblaze B2, AWS S3, MinIO).
  - Layout: `meets/<code>/<path>` (the documents, version in `x-amz-meta-onemeet-version`) and
    `days/<yyyy-mm-dd>/<code>` (empty markers, for the list of meets on a day).
  - The bucket stays **private**: spectators read through the server (and the CDN in front of it).
  - Each instance keeps documents it read in memory for 2 s, so a crowd doesn't turn into storage reads.
  - Not yet tried against real R2/B2/AWS: checked against a fake S3 server that verifies signatures, and
    AWS's published signing examples.

## Hosting for scale and outages

- **Put a CDN in front** (Cloudflare, CloudFront, Fastly…) on `ONEMEET_PUBLIC_URL`. Documents are sent with
  `Cache-Control: public, max-age=2` (`meet.json`) or `max-age=5` (the rest) and ETags. The viewer polls
  only `meet.json` and fetches the others as `<path>?v=<fingerprint>`, so **the cache key must include the
  query string** (the default on the CDNs above). Don't cache `PUT`/`DELETE`/`POST`.
- **Copies with two providers** survive an outage of either:
  1. Run two deployments, A and B, on different providers, each with its own storage (e.g. A on R2, B on B2
     or its own SQLite disk).
  2. Give both the same `ONEMEET_SECRET`, `ONEMEET_PUBLIC_URL=https://live.example.org`, `ONEMEET_CREATE_KEY`
     and `ONEMEET_PUBLISH_TO=https://a.live.example.org,https://b.live.example.org`.
  3. Clubs type either address (or the public one) into One Meet. One Meet uploads to A and B separately:
     if one is down it keeps publishing to the other and catches the first up when it's back.
  4. Point `live.example.org` (DNS or the CDN's origin) at A; switch it to B during an outage at A.
- A copy that lost a meet (purged, restored from an old backup) gets the whole meet again from One Meet on
  its next change, under the same address.
- Health check: `GET /health` → `ok`.
- Backups: optional. Losing the data only loses live pages, which One Meet sends again. For SQLite:
  `sqlite3 live.db ".backup out.db"`.

## Security notes

- A meet's upload token is HMAC-SHA256 of its code with `ONEMEET_SECRET`; nothing is stored. Keep the secret
  secret: with it anyone can publish to any meet. One Meet keeps each meet's token in the computer's user
  preferences.
- Uploads are limited to the live results documents (`LiveApi.isDocumentPath`), 2 MB each.
- Every document is public to anyone with the meet's address (six letters and digits). The front page
  lists the meets live today.
- Published content is only what printed heat sheets and results show (One Meet enforces it; see
  `LiveFeed` and its `nothingPrivateIsPublished` test).
- No rate limiting yet: put the CDN's in front of `POST /meets` and the uploads if the server is public.
