-- Directed bookings: an elder can address a request to one buddy.
-- requested_buddy_id: the buddy the elder asked for (NULL means open to all nearby buddies).
-- reopened_from_id:   set on the new open booking created when the elder asks other buddies
--                     after a decline. The unique index allows at most one reopen per booking.
ALTER TABLE bookings
    ADD COLUMN requested_buddy_id UUID REFERENCES users (id) ON DELETE SET NULL,
    ADD COLUMN reopened_from_id   UUID REFERENCES bookings (id) ON DELETE SET NULL;

CREATE INDEX idx_bookings_requested_buddy ON bookings (requested_buddy_id);
CREATE UNIQUE INDEX uq_bookings_reopened_from ON bookings (reopened_from_id)
    WHERE reopened_from_id IS NOT NULL;
