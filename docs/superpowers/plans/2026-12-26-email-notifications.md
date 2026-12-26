# Email notifications: implementation plan

> Execute task by task (superpowers:executing-plans), test first. Steps use checkboxes.

**Goal:** Emails for verification decisions, care reminders and SOS alerts, delivered reliably on free hosts.

**Architecture:** An `email_messages` outbox written in the business transaction; a dispatcher that sends each row in its own transaction with retries; an `EmailSender` interface with log, SMTP and Brevo implementations chosen by `app.mail.provider`; one `EmailNotifications` component that writes all wording.

**Tech stack:** Spring Boot 3.3, spring-boot-starter-mail, Spring `RestClient`, GreenMail and `MockRestServiceServer` in tests, Mailpit in compose.

**Spec:** `docs/superpowers/specs/2026-12-26-email-notifications-design.md`

## Global constraints

- Emails only for `VERIFICATION`, `CARE_REMINDER`, `SOS`. Booking events queue nothing.
- Retry after 1, 5, 15, 60 minutes; `FAILED` after 5 attempts; permanent failures fail at once.
- Plain text; subjects without line breaks; no secrets or bodies in logs; recipient masked in the log sender.
- V17: `email_messages`, `emergency_contacts.email`, drop `outbox_events`.
- Start-up fails when the chosen provider lacks its settings.
- New UI text: sentence case, no emoji, no exclamation marks.

## Review focus

- A rolled-back business change must not leave a queued email.
- An SOS with no location must still send, saying the location is not available.
- Two dispatcher runs at once must not send the same row twice (row lock, skip locked).
- A contact email with a line break or a bad format is rejected at input (400).
- Brevo returning 401 must be retried, not marked failed for good.

## Tasks

1. **Pipeline.** V17, `EmailMessage` entity and repository, `EmailOutbox.enqueue`, `EmailDispatcher`, `EmailSender`, `OutgoingEmail`, `EmailDeliveryException`, `LogEmailSender`; remove `OutboxDispatcher`, `OutboxEvent`, `OutboxEventRepository`, `NotificationSender` and the outbox write in `NotificationService`. Tests: `EmailDispatcherIntegrationTest` with a fake sender (success, retry timing, give up, permanent, isolation, not due, rollback leaves nothing).
2. **Senders and configuration.** `SmtpEmailSender`, `BrevoEmailSender`, `MailProperties`, `MailConfig` choosing by provider and validating settings. Tests: `SmtpEmailSenderTest` (GreenMail), `BrevoEmailSenderTest` (`MockRestServiceServer`), `MailConfigTest` (missing settings fail start-up).
3. **What is sent.** `EmailNotifications`; calls from `AdminService`, `CareService`, `SosService`; contact email in entity, DTOs and validation. Tests: `EmailContentIntegrationTest` per category, contact email validation, booking events queue nothing.
4. **SOS screen.** Optional email in the add-contact form and the list. Tests in `Sos.test.jsx`.
5. **Docs and verification.** Compose `mailpit`, README settings and SOS/verification email notes, run by hand with Mailpit, full suites and strict build.
