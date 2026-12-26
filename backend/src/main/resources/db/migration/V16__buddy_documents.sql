-- Buddy verification evidence: a profile photo, an ID proof and supporting documents.
-- The files live in object storage (storage_key); this table holds the metadata.
-- PHOTO and ID_PROOF are single slots per buddy; SUPPORTING can have several (limited in code).
CREATE TABLE buddy_documents (
    id           UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    buddy_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type         VARCHAR(20)  NOT NULL CHECK (type IN ('PHOTO', 'ID_PROOF', 'SUPPORTING')),
    label        VARCHAR(100),
    storage_key  VARCHAR(200) NOT NULL UNIQUE,
    content_type VARCHAR(50)  NOT NULL,
    size_bytes   BIGINT       NOT NULL CHECK (size_bytes > 0),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_buddy_documents_buddy ON buddy_documents (buddy_id);
CREATE UNIQUE INDEX uq_buddy_documents_single_slot ON buddy_documents (buddy_id, type)
    WHERE type IN ('PHOTO', 'ID_PROOF');
