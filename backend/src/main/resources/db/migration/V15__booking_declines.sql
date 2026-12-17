-- A buddy who declines an open request (one not addressed to a specific buddy) only
-- hides it from their own list. The request stays open for every other buddy, so the
-- row below records who declined, one row per buddy and booking.
CREATE TABLE booking_declines (
    booking_id UUID        NOT NULL REFERENCES bookings (id) ON DELETE CASCADE,
    buddy_id   UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (booking_id, buddy_id)
);

CREATE INDEX idx_booking_declines_buddy ON booking_declines (buddy_id);
