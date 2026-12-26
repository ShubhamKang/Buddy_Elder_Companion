# Buddy documents and photos: design

Status: awaiting approval. Size: project (new storage service, one migration, backend API, three screens).

## Intent

An admin should approve a buddy only after seeing evidence that the person is real and able to work:
an ID proof (Aadhaar or another government ID), a photo, and supporting papers such as a certificate or
police verification. Elders should also see the buddy's photo when choosing someone.

Today the admin sees a name, skills and a free-text note. Profile photos exist only in the user's own
browser, so no one else sees them.

## Goals

- A buddy uploads a profile photo, an ID proof and up to 5 supporting documents.
- The admin sees these next to the approve and reject buttons.
- ID proof and supporting documents are visible only to that buddy and to admins.
- Signed-in users see the buddy's photo in Nearby, on the buddy profile and on bookings.
- Storage is free to run and survives redeploys.

## Non-goals

- No automatic ID checking (no UIDAI lookup, no OCR), and no storing of the Aadhaar number as text.
- No virus scanning, image resizing or thumbnails, document expiry, or documents for elders.
- No account deletion. Deleting a user removes their rows but not their stored objects until that feature exists.

## Anti-goals

- A document reachable through a public or guessable link.
- An approved buddy with no photo or ID proof on file.

## Approaches considered

1. **Server disk (Docker volume).** Simplest, but free hosts wipe the disk on redeploy and it breaks with more than one server.
2. **S3-compatible storage (chosen).** SeaweedFS locally, any free S3-compatible service in production. One extra container and one dependency. MinIO was the first choice, but its community server stopped publishing images in 2025 and the repository was archived in April 2026, so SeaweedFS replaces it. The code only speaks the S3 API, so the server can be swapped again.
3. **Files inside PostgreSQL.** No new service, but free database tiers are small.

## Design

### Storage

`FileStorage` interface in package `storage`: `put(key, InputStream, size, contentType)`, `get(key)` returning
`StoredFile(InputStream, contentType, size)`, and `delete(key)`.

- `S3FileStorage`: AWS SDK v2 `S3Client` with a configurable endpoint and path-style access, so it works with SeaweedFS and
  other S3-compatible services. Creates the bucket at startup if it is missing.
- `InMemoryFileStorage`: used in the `test` profile.
- Settings: `app.storage.endpoint`, `bucket`, `region`, `access-key`, `secret-key`, from env vars
  `APP_STORAGE_ENDPOINT`, `APP_STORAGE_BUCKET`, `APP_STORAGE_REGION`, `APP_STORAGE_ACCESS_KEY`, `APP_STORAGE_SECRET_KEY`.
- `docker-compose.yml` gets a `seaweedfs` service (`chrislusf/seaweedfs:4.59`, `server -s3`, named volume, host port `S3_HOST_PORT`, default 8333)
  and the app gets the matching variables. Dev credentials are placeholders and the README says to change them.
- Object keys are `buddies/<buddyId>/<random uuid>` with no file name or extension.

### Data (migration V16)

`buddy_documents`: `id`, `buddy_id` (FK users, cascade), `type` (`PHOTO`, `ID_PROOF`, `SUPPORTING`), `label`
(optional, max 100, for example "Aadhaar card"), `storage_key` (unique), `content_type`, `size_bytes`, `created_at`.
A unique index on `(buddy_id, type)` for `PHOTO` and `ID_PROOF` allows one current file of each.

### API

| Endpoint | Who | What |
|---|---|---|
| `POST /api/v1/buddies/me/documents` (multipart: `type`, `label?`, `file`) | BUDDY | Upload. A new `PHOTO` or `ID_PROOF` replaces the old one and deletes the old object. Max 5 `SUPPORTING`. |
| `GET /api/v1/buddies/me/documents` | BUDDY | List own documents (metadata only). |
| `DELETE /api/v1/buddies/me/documents/{id}` | BUDDY | Delete a `SUPPORTING` document. Photo and ID proof are replaced, not deleted. |
| `GET /api/v1/buddies/{userId}/photo` | any signed-in user | Stream the photo, 404 if none. `Cache-Control: private, max-age=300`. |
| `GET /api/v1/documents/{id}/content` | owner or ADMIN | Stream the file. `Cache-Control: private, no-store`. Anyone else gets 404. |
| `BuddyVerificationResponse` (admin pending list) | ADMIN | Gains `documents` (metadata) so the screen can show them. |

An admin opening an `ID_PROOF` or `SUPPORTING` document writes an audit log entry, `BUDDY_DOCUMENT_VIEWED`.

### Upload rules

- JPEG, PNG or PDF, up to 5 MB (`spring.servlet.multipart.max-file-size=5MB`, request 6MB).
- The type is decided from the file's first bytes, not the name or the client's content type. `PHOTO` must be JPEG or PNG.
- Bad or unsupported file: 400. Too large: 413 (a new handler, since today the catch-all would return 500).
- `type` and `label` are validated; the label is never used in a path.

### Verification workflow changes

- Approving needs a `PHOTO` and an `ID_PROOF` on file, otherwise 409 "Photo and ID proof are required before approval". Rejecting is always allowed.
- Any upload by a `REJECTED` buddy sets the status to `PENDING`. Replacing the `ID_PROOF` of an `APPROVED` buddy also sets it to `PENDING`.
- Existing tests that approve buddies will upload a photo and ID proof first.

### Frontend

- **Buddy:** a documents page at `/buddy/documents`, linked from the dashboard's verification notice. It shows a checklist (photo, ID proof, supporting documents) with upload, replace and delete, the admin's note, and helper text suggesting the first 8 digits of an Aadhaar number can be hidden.
- **Photos:** `Avatar` accepts a `photoOf` buddy id and loads the photo with an authenticated request (an `<img>` tag cannot send the token), cached per id, falling back to initials. Used in Nearby, the buddy profile, the booking detail and the admin screen.
- **Admin:** the verification card shows the photo, the ID proof and supporting documents with a View button (opens the file in a new tab), and disables Approve with a reason when the photo or ID proof is missing.
- New UI text follows your UI rules: sentence case, no emoji, no exclamation marks, existing `ui-*` classes.

### Tests (written first)

- Backend: upload validation (type by content, wrong extension, too large, PDF as photo, sixth supporting document); access matrix (owner, other buddy, elder, admin, signed-out) for content and photo; replacing deletes the old object; approval rule; resubmission status changes; audit entry on admin view; one contract test run against both storage implementations, with `S3FileStorage` tested against an S3Mock Testcontainer.
- Frontend: documents page upload and errors, `Avatar` photo and fallback, admin card with and without documents.
- Both full suites stay green.

## Left to the builder

AWS SDK version and HTTP client choice, class and method names, exact component markup within the rules above.

## Calls I made (change any you disagree with)

- ID proof and supporting documents are not downloadable by elders or other buddies, ever.
- One file per type for photo and ID proof, up to 5 supporting.
- An admin viewing an ID document is audit-logged.
- Replacing the ID of an approved buddy sends them back to review.
