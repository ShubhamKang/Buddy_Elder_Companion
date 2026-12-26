package com.buddy.eldercompanion.document.dto;

import com.buddy.eldercompanion.document.BuddyDocument;
import com.buddy.eldercompanion.document.DocumentType;

import java.time.Instant;
import java.util.UUID;

/** What the API reveals about a document: never the storage key. */
public record BuddyDocumentResponse(
        UUID id,
        DocumentType type,
        String label,
        String contentType,
        long sizeBytes,
        Instant createdAt
) {
    public static BuddyDocumentResponse from(BuddyDocument d) {
        return new BuddyDocumentResponse(d.getId(), d.getType(), d.getLabel(), d.getContentType(),
                d.getSizeBytes(), d.getCreatedAt());
    }
}
