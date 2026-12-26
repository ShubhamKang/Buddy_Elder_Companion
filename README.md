# 🤝 Buddy Elder Companion

> "Uber for elder care": connects elderly people with verified helper companions (**Buddies**) for errands, company and safety.

A full-stack project: a **Spring Boot** REST + WebSocket backend and a **React** frontend. Everything runs on free, open-source components.

## Features

| Area | What it does |
|---|---|
| 🔐 Auth | JWT access tokens with rotating refresh tokens; `ELDER`, `BUDDY`, `ADMIN` roles |
| 📅 Bookings | Instant or scheduled requests to nearby buddies, or to one chosen buddy; lifecycle `REQUESTED → ACCEPTED → IN_PROGRESS → COMPLETED` (or cancelled/declined) |
| 📍 Nearby search | PostGIS radius search, nearest first |
| 💬 Chat & live tracking | STOMP over WebSocket; the buddy shares live location, the elder follows on a map |
| ⭐ Reviews | Only for completed bookings, with an aggregate buddy rating |
| 💳 Payments | Provider interface with a **sandbox** implementation, wallet ledger, idempotency keys, refunds |
| 🔔 Notifications | In-app for every event; email for verification decisions, care reminders and SOS alerts, through a retrying email outbox |
| 🆘 SOS | One-tap alert with location to emergency contacts and admins |
| 🛡️ Admin | Buddy verification workflow, user/booking views, audit log |
| ⏰ Care | Medication/appointment reminders and recurring care plans |

## Repository layout

```
backend/    Spring Boot 3.3 (Java 21), Flyway migrations, Testcontainers tests, Dockerfile
frontend/   React 18 (Create React App) talking to the REST + WebSocket API
docker-compose.yml   PostgreSQL+PostGIS, Redis (and the app, behind the "app" profile)
ROADMAP.md  Phase plan and architecture decisions
```

## Run it

**Prerequisites:** Docker, Node 18+, JDK 21+ (only to run the backend outside Docker).

```bash
# 1. Whole backend stack (Postgres + Redis + API on :8080)
docker compose --profile app up --build

# 2. Frontend (http://localhost:3000)
cd frontend
cp .env.example .env.local        # optional: add a Google Maps key
npm install
npm start
```

- **"port is already allocated"?** Another service on your machine is using a published port
  (commonly Postgres on 5432). Pick a different host port; the app talks to Postgres over Docker's
  internal network, so nothing else changes:
  ```bash
  POSTGRES_HOST_PORT=5433 docker compose --profile app up --build
  # also available: REDIS_HOST_PORT (6379), S3_HOST_PORT (8333), MAILPIT_HOST_PORT (8025),
  # MAILPIT_SMTP_HOST_PORT (1025) and APP_HOST_PORT (8080)
  ```
  If you change `APP_HOST_PORT`, point the frontend at it via `REACT_APP_API_BASE_URL` and
  `REACT_APP_WS_URL` in `frontend/.env.local`.
- API docs (Swagger UI): http://localhost:8080/swagger-ui.html
- Backend tests (need Docker for Testcontainers): `cd backend && ./mvnw test`
- Frontend tests: `cd frontend && npm test` (add `-- --watchAll=false` for a single run)

Register as an Elder or a Buddy in the app. A bootstrap admin is seeded by migration `V12`:
`admin@buddy.local` / `Admin@12345`. **Change this before any real deployment.**

## Configuration

| Variable | Where | Purpose |
|---|---|---|
| `APP_SECURITY_JWT_SECRET` | backend | Base64 JWT signing key. A dev default exists; **always override in production** |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | backend | PostgreSQL connection |
| `REDIS_HOST`, `REDIS_PORT` | backend | Redis connection |
| `APP_CORS_ALLOWED_ORIGINS` | backend | Comma-separated browser origins allowed to call the API |
| `APP_STORAGE_ENDPOINT` | backend | S3-compatible server that holds photos and documents (default `http://localhost:8333`, the `seaweedfs` service) |
| `APP_STORAGE_BUCKET`, `APP_STORAGE_REGION` | backend | Bucket (default `buddy-documents`, created if missing) and region (default `us-east-1`) |
| `APP_STORAGE_ACCESS_KEY`, `APP_STORAGE_SECRET_KEY` | backend | Storage credentials. The dev defaults (`buddy` / `buddy-secret`) match `docker/seaweedfs-s3.json`; **change both before any real deployment** |
| `APP_MAIL_PROVIDER` | backend | `log` (default, writes one short line per email), `smtp` or `brevo`. See [Email](#email) |
| `APP_MAIL_FROM`, `APP_MAIL_FROM_NAME` | backend | Sender address (required for `smtp` and `brevo`) and name (default `Buddy`) |
| `APP_PUBLIC_URL` | backend | Web app address used for links in emails (default `http://localhost:3000`) |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | backend | SMTP server, for `APP_MAIL_PROVIDER=smtp` |
| `APP_MAIL_BREVO_API_KEY` | backend | Brevo API key, for `APP_MAIL_PROVIDER=brevo`. Keep it in your host's secret settings |
| `APP_RATE_LIMIT_AUTH_MAX_REQUESTS` | backend | Max login, register and refresh calls per client address per window (default `20`) |
| `APP_RATE_LIMIT_AUTH_WINDOW_SECONDS` | backend | Length of that window in seconds (default `60`) |
| `SERVER_FORWARD_HEADERS_STRATEGY` | backend | Set to `native` behind a reverse proxy so the real client address is used for rate limiting. Leave unset otherwise, because `X-Forwarded-For` can be forged |
| `REACT_APP_API_BASE_URL` | frontend | Backend base URL (default `http://localhost:8080`) |
| `REACT_APP_WS_URL` | frontend | WebSocket endpoint (default `http://localhost:8080/ws`) |
| `REACT_APP_GOOGLE_MAPS_API_KEY` | frontend | Optional; map picker and reverse geocoding. Keep it in `.env.local` and restrict it by referrer in Google Cloud |

## Booking a specific buddy

From Nearby or a buddy's profile, an elder can send a request to that buddy only. The buddy is notified and
is the only one who sees the request and can accept or decline it. If the buddy declines, or the elder does not
want to wait, **Ask other buddies** turns it into an open request for everyone nearby. That creates a new booking
and keeps the original in the history. Without a chosen buddy, a request goes to all nearby buddies as before; a buddy who declines such an open request only hides it
from their own list, and it stays open for everyone else.

## Verification documents and photos

A buddy uploads a profile photo, an ID proof (Aadhaar or another government ID) and up to 5 supporting documents
from **Verification documents** in the buddy dashboard. An admin sees them on the verification card and can approve
only when a photo and an ID proof are on file. A rejected buddy who uploads again, or an approved buddy who replaces
their ID proof, goes back to the pending queue.

- Files are JPEG, PNG or PDF up to 5 MB, identified by their content and not their name, and stored under random
  names in an S3-compatible bucket. Locally that is the `seaweedfs` service in `docker-compose.yml`; in production use
  any S3-compatible service (Cloudflare R2, Supabase Storage, Garage, AWS S3) through the `APP_STORAGE_*` settings.
  MinIO was dropped because its community server is no longer published.
- ID proofs and supporting documents can be read only by their owner and by admins, are never cached, and every admin
  view is written to the audit log (`BUDDY_DOCUMENT_VIEWED`). Anyone else gets 404. Profile photos are visible to
  signed-in users, so elders see them when choosing a buddy.
- There is no virus scanning and no automatic ID check: the admin judges the documents. Deleting a user does not yet
  remove their stored files, because account deletion is not built.

## Email

The app emails three kinds of event. Everything else, including bookings, is in-app only.

| Email | Sent to |
|---|---|
| Verification approved or not approved, with the admin's note | The buddy |
| Medication and appointment reminders, and care plans that are due | The elder |
| SOS alert with the time, the note, the location and a map link | Every admin, and every emergency contact that has an email address |

Emails are queued in the same database change that triggers them and sent every 10 seconds. A failed email is
retried after 1, 5, 15 and 60 minutes, then marked failed and logged as an error. Times are shown in India time.

- **Locally:** `docker compose --profile app up` sends every email to Mailpit. Read them at http://localhost:8025.
  With the backend running outside Docker, start `docker compose up mailpit` and set `APP_MAIL_PROVIDER=smtp`,
  `APP_MAIL_FROM=alerts@buddy.local`, `SPRING_MAIL_HOST=localhost`, `SPRING_MAIL_PORT=1025`,
  `SPRING_MAIL_SMTP_AUTH=false` and `SPRING_MAIL_STARTTLS=false`.
- **Free hosting (Render, Railway):** their free plans block SMTP, so use `APP_MAIL_PROVIDER=brevo` with a Brevo API key
  (free tier: 300 emails a day). `APP_MAIL_FROM` must be a sender address verified in Brevo.
- **Other hosts:** `APP_MAIL_PROVIDER=smtp` works with any SMTP provider, including Brevo's SMTP relay.
- The app does not start if the chosen provider is missing a setting.
- The seeded admin `admin@buddy.local` cannot receive mail. Give your admin account a real address, or SOS emails to
  admins will fail.

## Operations

- Every response carries an `X-Correlation-Id` header (a valid one sent by the client is reused), and log lines
  include it, so a report can be matched to the server logs.
- Login, register and refresh are rate limited per client address and return `429` with `Retry-After`. The limiter
  is in memory, so with several backend instances each one counts separately.
- The API sends `Content-Security-Policy`, `Referrer-Policy`, `X-Content-Type-Options` and `X-Frame-Options`
  headers, plus `Strict-Transport-Security` on HTTPS. Swagger UI is excluded from the CSP so it keeps working.

## Notes and limitations

- Login is **email + password** (phone OTP would need a paid SMS provider).
- Payments run in **sandbox mode**; no real money moves. A real gateway can be added behind the `PaymentProvider` interface.
- Account deletion has no backend endpoint yet.

## CI

GitHub Actions runs two workflows on every pull request:

- `.github/workflows/backend-ci.yml` builds the backend, runs the Testcontainers suite and builds the Docker image when `backend/` changes.
- `.github/workflows/frontend-ci.yml` installs with `npm ci`, runs the tests and builds the app when `frontend/` changes. The build fails on lint warnings.
