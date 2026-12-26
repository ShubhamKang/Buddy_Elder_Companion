# Email notifications: design

Status: awaiting approval. Size: project (new delivery pipeline, two providers, one migration, one screen change).

## Intent

Some events matter enough that the person should hear about them even when the app is closed. Today every
notification is only stored in the app and written to the log. This adds real email for three kinds of event,
picked by the owner:

1. **Verification decision.** The buddy learns they were approved or rejected, with the admin's note.
2. **Care reminders.** The elder gets medication and appointment reminders, and the "care plan due" notice.
3. **SOS.** Admins and the elder's emergency contacts get the alert with the elder's location.

Booking emails (requested, accepted, declined, completed) are deliberately left for a later release. They stay in-app.

## Goals

- Emails for the three categories above, and only those.
- Emergency contacts get an optional email address, used for SOS alerts.
- Delivery survives a provider outage: each email is retried on its own, and one bad address never blocks the others.
- Free to run on the hosts in the roadmap, including Render and Railway free plans, which block SMTP.
- Locally, every email can be seen in a browser inbox without a provider account.

## Non-goals

- Booking emails, SMS, push notifications.
- HTML email, branding and templates (plain text only).
- Per-user email preferences or unsubscribe links. These are transactional safety and account messages.
- Bounce or complaint webhooks, and verifying that users' addresses are real.
- Languages other than English.

## Anti-goals

- An SOS email that silently never leaves the server.
- An email that includes ID documents or links to them.
- Secrets (API key, SMTP password) or full email bodies in the logs.

## Approaches considered

1. **SMTP only.** Simplest, but Render's free tier has blocked ports 25, 465 and 587 since September 2025, and Railway
   disables SMTP on Free, Trial and Hobby plans. Emails would time out on the hosts the roadmap names.
2. **A provider's HTTPS API only (Brevo).** Works everywhere, but there is no local inbox and testing needs a real account.
3. **Both behind one interface, chosen by a setting (chosen).** SMTP for local development (Mailpit) and self-hosting,
   Brevo's HTTPS API (free tier, 300 emails a day) for free hosts. One Brevo account serves both.

## Design

### Delivery pipeline

- **`email_messages` table (migration V17)**, the email outbox. One row per email to one address: `id`, `category`
  (`VERIFICATION`, `CARE_REMINDER`, `SOS`), `recipient_email`, `recipient_name`, `subject`, `body`, `related_id`,
  `status` (`PENDING`, `SENT`, `FAILED`), `attempts`, `next_attempt_at`, `last_error` (max 500), `created_at`, `sent_at`.
  Index on `(status, next_attempt_at)`.
- **Enqueue in the same transaction** as the business change. If the change rolls back, no email is queued.
- **`EmailDispatcher`** runs every 10 seconds (`app.mail.dispatch-interval-ms`). For each due row it opens its own
  transaction, locks that one row with `FOR UPDATE SKIP LOCKED` (safe with several instances), sends it, and commits:
  - Success: `SENT`, `sent_at`.
  - Failure: `attempts + 1` and a retry after 1, 5, 15 and 60 minutes. After 5 failed attempts the row becomes
    `FAILED`, and the error is logged at `ERROR` level with the message id and category.
  - A permanent failure (the provider says the address is invalid) becomes `FAILED` at once.
- Delivery is at least once. If a send succeeds but the commit fails, the email can be sent twice.

### Senders

`EmailSender` interface: `send(OutgoingEmail)`, where `OutgoingEmail` holds `to`, `toName`, `subject` and `body`.
It throws `EmailDeliveryException(message, permanent)`. `app.mail.provider` picks one implementation:

| Provider | Class | Use |
|---|---|---|
| `log` (default) | `LogEmailSender` | Nothing configured. Logs category, masked recipient (`a***@example.com`) and subject. Never the body. |
| `smtp` | `SmtpEmailSender` | Spring `JavaMailSender` with `spring.mail.*`. Locally this is Mailpit; also any SMTP provider (Brevo, Gmail) on hosts that allow SMTP. |
| `brevo` | `BrevoEmailSender` | `POST https://api.brevo.com/v3/smtp/email` with the `api-key` header, 10 second timeout. 400 is permanent; 401, 403, 429 and 5xx are retried. |

Settings:
- `APP_MAIL_PROVIDER`, `APP_MAIL_FROM` (required unless `log`), `APP_MAIL_FROM_NAME` (default `Buddy`), and `APP_PUBLIC_URL` (used for links, default `http://localhost:3000`).
- SMTP: `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`.
- Brevo: `APP_MAIL_BREVO_API_KEY`.

The app refuses to start if the chosen provider is missing its settings, so a misconfiguration is visible at once.

### What is sent

`EmailNotifications` builds and enqueues every email, so all wording lives in one place. Subjects and bodies are
plain text. Subjects have line breaks removed, to prevent header injection.

| Category | Trigger (existing code) | To | Content |
|---|---|---|---|
| Verification | `AdminService.decideVerification` | The buddy's account email | Approved: you can now take requests, plus a link to the dashboard. Rejected: the admin's note, plus a link to `/buddy/documents` to upload new documents. |
| Care reminder | `CareService.sweep`, for each due reminder | The elder's account email | Medication or appointment, the reminder message and its time. |
| Care plan | `CareService.sweep`, for each due plan | The elder's account email | The plan title and that it is due today. |
| SOS | `SosService.raise` | Every admin, and every emergency contact with an email | The elder's name and phone, the time, the note, the coordinates and a Google Maps link. "Location not available" when there is none. Asks the contact to call the elder or emergency services (112). |

In-app notifications stay exactly as they are.

### Emergency contacts

- `emergency_contacts` gains an optional `email` column (V17). The request DTO validates it with `@Email`, max 254 characters.
  The response includes it.
- On the SOS screen, the add-contact form gets an optional Email field, and the contact list shows the email when present.
- The SOS response's `contactsNotified` count is unchanged.

### Retiring the old outbox

The current `outbox_events` table, `OutboxDispatcher` and `NotificationSender` only write to the log, and they pass
the booking ID where the recipient should be. The email outbox replaces them. They are removed, and V17 drops
`outbox_events`, which only holds delivery records for those log lines. `NotificationIntegrationTest`'s outbox test
is replaced by the email dispatcher tests.

### Local development

`docker-compose.yml` gets a `mailpit` service (`axllent/mailpit`, pinned). It exposes SMTP on 1025 and its web inbox
on `MAILPIT_HOST_PORT` (default 8025). The `app` service uses `APP_MAIL_PROVIDER=smtp` and `SPRING_MAIL_HOST=mailpit`.

### Tests (written first)

- **Wording and recipients:** integration tests check the queued rows for each category.
  - A rejection carries the note and the documents link.
  - SOS reaches admins and contacts with an email, skips contacts without one, and includes the map link.
  - A rolled-back change queues nothing.
  - Booking events queue nothing.
- **Dispatcher:** tests use a fake sender.
  - Success, retry timing, giving up after 5 attempts, and a permanent failure.
  - One failing address does not stop the next.
  - A row that is not yet due is skipped.
- **Senders:**
  - `SmtpEmailSender` against GreenMail, an in-process SMTP server.
  - `BrevoEmailSender` against `MockRestServiceServer`: request shape, `api-key` header, and how errors map.
  - Start-up fails when settings are missing.
- **Frontend:** the SOS contact form sends the optional email and the list shows it.
- **By hand:** the full stack with Mailpit, raising an SOS and checking the inbox through Mailpit's API.

## Left to the builder

Class names inside the pipeline, the exact email wording within the table above, and HTTP client details.

## Calls I made (change any you disagree with)

- `outbox_events` is dropped rather than kept unused. It only ever fed the log.
- Plain text only, English only.
- 5 attempts over about 80 minutes before an email is marked failed.
- The seeded admin address `admin@buddy.local` cannot receive mail. SOS emails to it fail until a real admin address is set (the README will say so).
- Users' account emails are used as they are. Nothing checks that they are real.
