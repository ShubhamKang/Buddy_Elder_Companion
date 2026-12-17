# Book a specific buddy: implementation plan

> For agentic workers: execute task by task (superpowers:executing-plans). Steps use checkboxes.

**Goal:** An elder can send a booking to one chosen buddy; only that buddy sees and answers it; the elder can open it to everyone after a decline or while waiting.

**Architecture:** Two nullable columns on `bookings` (`requested_buddy_id`, `reopened_from_id`), no new status. `BookingService` gains visibility and ownership rules plus an `openToAll` action that creates a new undirected booking. Frontend sends `requestedBuddyId` and shows elder and buddy states on the detail screen.

**Tech stack:** Spring Boot 3.3 / JPA / Flyway / Testcontainers (backend), React 18 CRA with Testing Library (frontend).

**Spec:** `docs/superpowers/specs/2026-12-17-book-specific-buddy-design.md`

## Global constraints

- Never edit an applied migration; the new one is `V14__directed_bookings.sql`.
- `REJECTED` and `CANCELLED` stay terminal; no new `BookingStatus` value.
- Undirected booking behavior is unchanged, including `reject` (known issue, report only).
- New UI text: sentence case, no emoji, no exclamation marks, existing `ui-*` classes.
- Buddy eligibility: user role `BUDDY` (else 404 "Buddy not found") and a buddy profile with `available = true` (else 409 "That buddy is not available right now"). A buddy with no profile counts as not available. Verification status is not checked.
- Hidden access returns 404 "Booking not found", not 403.
- Every task ends with its tests green and the previous suites still green.
- Commits: the owner asked only for the design doc to be committed. Code stays uncommitted for review, so the "Commit" step in each task is skipped.

## Review focus

- Elder passes their own id, or an ELDER user's id, as `requestedBuddyId`: 404 "Buddy not found".
- Buddy A requests, buddy B calls `accept`, `reject` or `GET /{id}`: 404.
- `open-to-all` called twice: second call 409, only one new booking exists.
- `open-to-all` on a booking the caller does not own: 404.
- `open-to-all` on an undirected, accepted or completed booking: 409.

## File map

- Create `backend/src/main/resources/db/migration/V14__directed_bookings.sql`
- Modify `booking/Booking.java`, `BookingRepository.java`, `BookingService.java`, `BookingController.java`, `dto/CreateBookingRequest.java`, `dto/BookingResponse.java`
- Create `backend/src/test/java/com/buddy/eldercompanion/booking/DirectedBookingIntegrationTest.java`
- Modify `frontend/src/api/endpoints.js`, `pages/Book.jsx`, `pages/BookingDetail.jsx`, `pages/Bookings.jsx`
- Create `frontend/src/pages/Book.test.jsx`, `frontend/src/pages/BookingDetail.test.jsx`
- Modify `README.md`

---

### Task 1: Create a directed booking

**Interfaces**
- Produces: `CreateBookingRequest(..., UUID requestedBuddyId)` (last component, optional). `BookingResponse` gains `requestedBuddyId`, `requestedBuddyName`, `reopenedFromId` (appended, in that order). `Booking` gains `requestedBuddyId`, `reopenedFromId`.

- [ ] Write `DirectedBookingIntegrationTest` with helpers `register(email, role)`, `userId(token)` (via `GET /auth/me`), `makeAvailable(token)` (`PUT /profiles/buddy/me` with `{"available":true}`), `createDirected(elderToken, buddyId)`. Tests: `directedBookingRecordsTheRequestedBuddy` (201, `requestedBuddyId` and `requestedBuddyName` set, status `REQUESTED`); `unknownBuddyIsRejected` (random UUID, 404); `elderCannotBeTheRequestedBuddy` (404); `unavailableBuddyIsRejected` (profile `available:false`, 409; buddy without profile, 409); `requestedBuddyIsNotified` (buddy's `/notifications` has one `BOOKING_REQUESTED`).
- [ ] Run `./mvnw -B -q test -Dtest=DirectedBookingIntegrationTest`; expect failures because the field does not exist.
- [ ] Add `V14__directed_bookings.sql`: `requested_buddy_id UUID REFERENCES users(id) ON DELETE SET NULL`, `reopened_from_id UUID REFERENCES bookings(id) ON DELETE SET NULL`, index on `requested_buddy_id`, unique index on `reopened_from_id`.
- [ ] Implement in `BookingService.create`: when `requestedBuddyId != null`, resolve with `UserRepository` and `BuddyProfileRepository`, enforce the eligibility rule above, set the field, publish `NotificationEvent(buddyId, "BOOKING_REQUESTED", "New request for you", "<elder name> asked for you.", bookingId)`. `toResponse` and `toPage` resolve `requestedBuddyName` from the same batched name lookup.
- [ ] Run the test class, then `./mvnw -B -q test`; all green.
- [ ] Commit: `Let an elder request a specific buddy`.

### Task 2: Visibility and access

**Interfaces**
- Consumes: Task 1 fields.
- Produces: `BookingRepository.findOpenFor(UUID buddyId, Pageable)`.

- [ ] Add tests: `onlyTheRequestedBuddySeesTheRequest` (open list contains it for the target, not for another buddy; an undirected booking is still in both lists); `otherBuddyCannotAcceptOrReject` (404 each); `otherBuddyCannotReadIt` (404 on `GET /{id}`) and `requestedBuddyCanReadItBeforeAccepting` (200); `requestedBuddyCanAccept` (status `ACCEPTED`, `buddyId` set).
- [ ] Run; expect failures.
- [ ] Implement a JPQL query: status `REQUESTED`, `buddyId` null, and (`requestedBuddyId` null or equals the caller). `listOpenRequests(UUID buddyId, Pageable)` uses it, and the controller passes the current user. In `accept` and `reject`, a directed booking whose `requestedBuddyId` differs from the caller throws `ResourceNotFoundException`. In `get`, also allow `requestedBuddyId` equal to the caller.
- [ ] Run the full backend suite; all green. Commit: `Show directed requests only to the requested buddy`.

### Task 3: Decline notice and open to all

**Interfaces**
- Produces: `POST /api/v1/bookings/{id}/open-to-all` (ELDER) returning `BookingResponse` (201); `BookingService.openToAll(UUID elderId, UUID bookingId)`.

- [ ] Add tests: `declineByTheRequestedBuddyNotifiesTheElder` (status `REJECTED`; elder has `BOOKING_DECLINED`); `openToAllAfterDeclineCreatesAnOpenBooking` (201, `requestedBuddyId` null, `reopenedFromId` equals original, same notes and address, visible to any buddy); `openToAllWhilePendingCancelsTheOriginal` (original `CANCELLED`, reason "Opened to all buddies"); `openToAllTwiceIsRejected` (409, exactly one booking with that `reopenedFromId`); `openToAllByAnotherElderIsNotFound` (404); `openToAllOnUndirectedOrAcceptedIsRejected` (409 each); `undirectedRejectBehaviorIsUnchanged` (undirected reject still gives `REJECTED` and no elder notification).
- [ ] Run; expect failures.
- [ ] Implement: in `reject`, when directed, publish `BOOKING_DECLINED` to the elder ("<buddy name> declined your request"). `openToAll`: `requireElderBooking`, 409 unless `requestedBuddyId != null` and status in `REQUESTED` or `REJECTED`, 409 if `existsByReopenedFromId`, cancel the original when still `REQUESTED`, then save a copy (type, notes, scheduledAt, address fields, no buddy fields) with `reopenedFromId`. Catch `DataIntegrityViolationException` from the unique index and return the same 409.
- [ ] Run the full backend suite; all green. Commit: `Let an elder open a declined request to all buddies`.

### Task 4: Book screen

**Interfaces**
- Consumes: Task 1 API. Produces: `bookingsApi.openToAll(id)` in `endpoints.js`.

- [ ] Write `Book.test.jsx` (mock `../api/endpoints` and `../api/profiles`, real router, mocked `useAuth` as an elder): `sendsTheRequestedBuddyId` (route `/book?buddy=b1&name=Ravi`, submit, `bookingsApi.create` called with `requestedBuddyId: 'b1'` and notes without "Preferred buddy"); `showsWhoTheRequestGoesTo` ("Sending this request to Ravi"); `canAskAnyNearbyBuddyInstead` (click the link, submit, body has no `requestedBuddyId`); `showsTheServerErrorWhenTheBuddyIsUnavailable` (create rejects with 409 message, message visible).
- [ ] Run; expect failures.
- [ ] Implement in `Book.jsx`: keep `buddyId` and `buddyName` in state from the query, send `requestedBuddyId`, remove the notes prefix, replace the banner text, add the clear link, no emoji in new text. Add `openToAll` to `bookingsApi`.
- [ ] Run the frontend suite and `CI=false npm run build`; green. Commit: `Send the chosen buddy from the Book screen`.

### Task 5: Booking detail and lists

- [ ] Write `BookingDetail.test.jsx` (mock `bookingsApi.get`, payments and reviews calls the page makes; mocked `useAuth`): `elderSeesWaitingStateForADirectedRequest` ("Waiting for Ravi to respond", "Ask other buddies" button); `elderSeesDeclinedStateAndCanAskOthers` (status `REJECTED`; "Ravi declined this request"; clicking calls `openToAll` and navigates to the new booking id); `requestedBuddySeesAcceptAndDecline` (buddy user whose id equals `requestedBuddyId`, status `REQUESTED`, buttons present); `otherStatesUnchanged` (undirected `REQUESTED` elder view still shows the "Finding a buddy" banner).
- [ ] Run; expect failures.
- [ ] Implement in `BookingDetail.jsx`: extend `buddyOpen` to include `b.requestedBuddyId === user.id`; elder banners and button for directed `REQUESTED` and `REJECTED`; in `Bookings.jsx` add a "Requested you" label for buddy rows where `requestedBuddyId` equals the user id.
- [ ] Run the frontend suite and `CI=false npm run build`; green. Commit: `Show directed request states to elders and buddies`.

### Task 6: Docs and final verification

- [ ] Update `README.md`: replace the "no book this specific buddy" limitation, describe the flow, add rate-limit config table rows (`APP_RATE_LIMIT_AUTH_MAX_REQUESTS`, `APP_RATE_LIMIT_AUTH_WINDOW_SECONDS`), a proxy note (`SERVER_FORWARD_HEADERS_STRATEGY=native`), and the new frontend CI workflow in the CI section.
- [ ] Run `./mvnw -B test` and, in `frontend`, `npm test` with `CI=true` plus `CI=false npm run build`; report counts.
