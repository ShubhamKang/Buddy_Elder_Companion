-- Email notifications.
-- email_messages is the email outbox: rows are written in the same transaction as the
-- business change and sent later by a dispatcher, one row per email to one address.
CREATE TABLE email_messages (
    id              UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    category        VARCHAR(20)   NOT NULL CHECK (category IN ('VERIFICATION', 'CARE_REMINDER', 'SOS')),
    recipient_email VARCHAR(254)  NOT NULL,
    recipient_name  VARCHAR(150),
    subject         VARCHAR(200)  NOT NULL,
    body            VARCHAR(4000) NOT NULL,
    related_id      UUID,
    status          VARCHAR(10)   NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts        INT           NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    last_error      VARCHAR(500),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    sent_at         TIMESTAMPTZ
);

CREATE INDEX idx_email_messages_due ON email_messages (status, next_attempt_at);

-- Emergency contacts can be alerted by email when the elder raises an SOS.
ALTER TABLE emergency_contacts ADD COLUMN email VARCHAR(254);

-- The old generic outbox only fed a log line (with the wrong recipient). Email replaces it.
DROP TABLE outbox_events;
