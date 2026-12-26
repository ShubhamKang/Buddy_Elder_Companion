# Buddy documents and photos: implementation plan

> Execute task by task (superpowers:executing-plans), test first. Steps use checkboxes.

**Goal:** Buddies upload a photo, ID proof and supporting documents; admins review them before approving; elders see buddy photos.

**Architecture:** `FileStorage` interface (S3-compatible implementation, in-memory for tests), a `buddy_documents` table, upload and streaming endpoints with owner/admin access rules, approval gated on photo and ID proof, and frontend pages that load files with an authenticated request.

**Tech stack:** Spring Boot 3.3, AWS SDK v2 S3, SeaweedFS (compose), Adobe S3Mock (Testcontainers), React 18 with Testing Library.

**Spec:** `docs/superpowers/specs/2026-12-26-buddy-document-uploads-design.md`

## Global constraints

- Allowed files: JPEG, PNG, PDF, up to 5 MB; type from the first bytes. `PHOTO` is JPEG or PNG only.
- Bad file 400, too large 413, other people's documents 404, never a public link.
- Object keys are `buddies/<buddyId>/<random uuid>`, no file names.
- Approving needs `PHOTO` and `ID_PROOF` (409 "Photo and ID proof are required before approval"). Upload by a `REJECTED` buddy, or replacing the `ID_PROOF` of an `APPROVED` buddy, sets status `PENDING`.
- Admin opening an `ID_PROOF` or `SUPPORTING` document writes audit action `BUDDY_DOCUMENT_VIEWED`.
- Never edit an applied migration; new one is `V16__buddy_documents.sql`.
- New UI text: sentence case, no emoji, no exclamation marks, existing `ui-*` classes.
- Code is committed on `feature/buddy-document-uploads`; pushing needs the owner's go-ahead.

## Review focus

- File with a `.jpg` name but PDF content, and a PDF sent as `PHOTO`: 400.
- Sixth supporting document: 409. Zero-byte file: 400.
- Another buddy, an elder or a signed-out caller asking for a document: 404 or 401, never the bytes.
- Replacing a photo leaves no orphaned object in storage.
- Approving a buddy with only a photo: 409.

## Tasks

1. **Storage module.** `storage` package: `FileStorage`, `StoredFile`, `InMemoryFileStorage` (test profile), `S3FileStorage` (+ bucket auto-create), `StorageProperties`; pom dependencies; `application.yml` and compose `seaweedfs` service. Tests: one abstract `FileStorageContractTest` (put/get, missing key, delete, overwrite) run by `InMemoryFileStorageTest` and by `S3FileStorageIntegrationTest` against an S3Mock Testcontainer.
2. **Upload API.** V16 migration, `BuddyDocument` entity and repository, `DocumentType`, `FileSniffer` (type from bytes), `BuddyDocumentService` (upload, replace, list, delete), `BuddyDocumentController`, 413 handler. Tests in `BuddyDocumentIntegrationTest`: validation matrix and replace-deletes-old-object.
3. **Reading files.** `GET /buddies/{userId}/photo` and `GET /documents/{id}/content` with the access rules and cache headers, admin audit entry. Tests: access matrix, headers, audit.
4. **Verification rules.** Approval gate, status resets on upload, `documents` in `BuddyVerificationResponse`. Update existing tests that approve buddies. Tests: gate, resets, response shape.
5. **Frontend data layer and photos.** `documentsApi`, `useAuthedBlob` hook with cache, `Avatar` `photoOf` prop used in Nearby, buddy profile, booking detail. Tests: hook and Avatar fallback.
6. **Buddy documents page** at `/buddy/documents`, link from the dashboard notice. Tests: checklist, upload, error, delete.
7. **Admin card.** Documents with View, Approve disabled with reason. Tests: with and without documents.
8. **Docs and verification.** README (storage config, compose, privacy notes), full backend and frontend suites, strict build.
