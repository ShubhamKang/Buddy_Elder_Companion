# Book a specific buddy: design

Status: awaiting approval. Size: small-to-medium (backend, one migration, two screens, tests).

## Intent

An elder who picks a buddy (from Nearby or the buddy profile) should send the request to that buddy,
not to everyone nearby. Today the "Book" screen only writes "Preferred buddy: Name" into the notes
and the backend never learns who was chosen.

## Goals

- An elder can create a booking addressed to one buddy.
- Only that buddy sees it, is notified, and can accept or decline it.
- If the buddy declines, or the elder gives up waiting, the elder can open the request to all
  nearby buddies with one action.

## Non-goals

- No timeouts or automatic fallback, no scheduled job.
- No sending one request to several chosen buddies.
- No change to payments, chat, reviews or live tracking.
- No change to how undirected requests are created or accepted (declining is covered in the follow-up below).

## Approaches considered

1. **Request ends on decline.** Simplest, but the elder has to re-enter everything.
2. **Elder decides (chosen).** Decline or silence leaves the elder in control, with a button to ask everyone.
   No timers, no surprise strangers.
3. **Automatic fallback.** Needs a scheduler, and the elder may get a buddy they did not pick.

## Design

### Data (migration V14)

`bookings` gets two nullable columns:

- `requested_buddy_id` (FK to users, `ON DELETE SET NULL`, indexed): the buddy the elder asked for.
- `reopened_from_id` (FK to bookings, `ON DELETE SET NULL`): set on the new booking created by "ask other buddies".
  A unique index on it guarantees one reopen per original, even under double clicks.

No new status. `REJECTED` and `CANCELLED` stay terminal, so history is never rewritten.

### API

- `POST /bookings` accepts optional `requestedBuddyId`. The target must be a `BUDDY` user (else 404 "Buddy not found")
  with an available profile (else 409 "That buddy is not available right now"). Verification status is not required,
  matching how the open flow works today (my call).
- `GET /bookings/open` (buddy) returns `REQUESTED` bookings with no buddy where `requested_buddy_id` is null
  or equals the caller.
- `accept` and `reject` on a directed booking by any other buddy return 404, hiding that it exists.
- `GET /bookings/{id}` also lets the requested buddy read the booking.
- New `POST /bookings/{id}/open-to-all` (elder, owner only). Allowed when the booking is directed and
  `REQUESTED` or `REJECTED`. It creates a new undirected booking with the same details and
  `reopened_from_id` set. If the original was still `REQUESTED`, it is cancelled with reason
  "Opened to all buddies" in the same transaction. A second call returns 409. A non-directed booking returns 409.
- `BookingResponse` gains `requestedBuddyId`, `requestedBuddyName` and `reopenedFromId`.

### Notifications

- Directed booking created: the buddy gets `BOOKING_REQUESTED` ("New request for you").
- Directed booking declined: the elder gets `BOOKING_DECLINED` ("<name> declined your request").
- Undirected flow is unchanged.

### Frontend

- `Book`: sends `requestedBuddyId` from `?buddy=`, drops the notes hack, and replaces the old banner with
  "Sending this request to <name>" plus an "Ask any nearby buddy instead" link that clears the choice.
  API errors (unavailable, not found) show in the existing error banner.
- `BookingDetail`, elder: while pending, "Waiting for <name> to respond" and an "Ask other buddies" button.
  After a decline, "<name> declined this request" and the same button. The button opens the new booking.
- `BookingDetail` and booking lists, buddy: Accept and Decline show for requests addressed to them,
  with a "Requested you" label.
- New UI text follows the UI rules in your steering file: sentence case, no emoji, no exclamation marks,
  existing `ui-*` classes.

### Tests (written first)

- Backend integration tests for: valid and invalid targets, visibility in the open list, other buddy
  blocked on accept and reject, accept by the target, decline notifying the elder, open-to-all from
  `REJECTED` and from pending, double open-to-all, wrong owner, non-directed booking, buddy notification on create.
- Frontend tests for the `Book` request body and the elder states on `BookingDetail`.
- Full backend and frontend suites must stay green.

## Follow-up: declining an open request

`reject` on an undirected request used to move it to `REJECTED` for every buddy, and it did not check who
the buddy was. Now a buddy who declines an open request only hides it from their own list (table
`booking_declines`, migration V15). The request stays `REQUESTED` and open to everyone else, and the elder is
not notified. Declining a request that is already accepted still returns 409. Requests addressed to one
buddy behave as designed above.

## Left to the builder

Exact component markup and copy within the rules above, and class and method names.
