package com.buddy.eldercompanion.document;

import com.buddy.eldercompanion.admin.AuditLog;
import com.buddy.eldercompanion.admin.AuditLogRepository;
import com.buddy.eldercompanion.exception.ResourceNotFoundException;
import com.buddy.eldercompanion.storage.FileStorage;
import com.buddy.eldercompanion.storage.StoredFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Reading uploaded files. A buddy's photo is open to any signed-in user; every other document
 * is limited to its owner and to admins. Anyone else is told the file does not exist, and an
 * admin opening an ID proof or supporting document leaves an audit entry.
 */
@Service
public class DocumentAccessService {

    private static final Logger log = LoggerFactory.getLogger(DocumentAccessService.class);

    private final BuddyDocumentRepository repository;
    private final FileStorage storage;
    private final AuditLogRepository auditLogRepository;

    public DocumentAccessService(BuddyDocumentRepository repository, FileStorage storage,
                                 AuditLogRepository auditLogRepository) {
        this.repository = repository;
        this.storage = storage;
        this.auditLogRepository = auditLogRepository;
    }

    /** The buddy's profile photo. Only ever the PHOTO slot, never another document. */
    @Transactional(readOnly = true)
    public StoredFile photoOf(UUID buddyId) {
        BuddyDocument photo = repository.findByBuddyIdAndType(buddyId, DocumentType.PHOTO)
                .orElseThrow(() -> new ResourceNotFoundException("Photo not found"));
        return read(photo);
    }

    @Transactional
    public StoredFile open(UUID requesterId, boolean requesterIsAdmin, UUID documentId) {
        BuddyDocument doc = repository.findById(documentId)
                .filter(d -> requesterIsAdmin || d.getBuddyId().equals(requesterId))
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        StoredFile file = read(doc);
        // Photos are shown to everyone, so only the sensitive documents are worth an audit entry.
        if (requesterIsAdmin && doc.getType() != DocumentType.PHOTO) {
            auditLogRepository.save(AuditLog.builder()
                    .actorId(requesterId)
                    .action("BUDDY_DOCUMENT_VIEWED")
                    .targetType("BUDDY_DOCUMENT")
                    .targetId(doc.getId())
                    .detail("type=" + doc.getType() + " buddy=" + doc.getBuddyId())
                    .build());
        }
        return file;
    }

    private StoredFile read(BuddyDocument doc) {
        return storage.get(doc.getStorageKey()).orElseThrow(() -> {
            // The row exists but the object is gone: an operations problem, not something to show a client.
            log.error("Stored file missing for document {}", doc.getId());
            return new ResourceNotFoundException("File not found");
        });
    }
}
