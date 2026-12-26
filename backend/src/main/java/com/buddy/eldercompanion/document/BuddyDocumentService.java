package com.buddy.eldercompanion.document;

import com.buddy.eldercompanion.document.dto.BuddyDocumentResponse;
import com.buddy.eldercompanion.exception.BusinessRuleException;
import com.buddy.eldercompanion.exception.InvalidUploadException;
import com.buddy.eldercompanion.exception.PayloadTooLargeException;
import com.buddy.eldercompanion.exception.ResourceNotFoundException;
import com.buddy.eldercompanion.profile.BuddyProfileRepository;
import com.buddy.eldercompanion.profile.VerificationStatus;
import com.buddy.eldercompanion.storage.FileStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A buddy's own photo, ID proof and supporting documents: upload, replace, list and delete. */
@Service
public class BuddyDocumentService {

    public static final long MAX_BYTES = 5L * 1024 * 1024;
    public static final int MAX_SUPPORTING = 5;
    private static final int MAX_LABEL = 100;

    private static final Logger log = LoggerFactory.getLogger(BuddyDocumentService.class);

    private final BuddyDocumentRepository repository;
    private final FileStorage storage;
    private final BuddyProfileRepository profileRepository;

    public BuddyDocumentService(BuddyDocumentRepository repository, FileStorage storage,
                                BuddyProfileRepository profileRepository) {
        this.repository = repository;
        this.storage = storage;
        this.profileRepository = profileRepository;
    }

    @Transactional
    public BuddyDocumentResponse upload(UUID buddyId, DocumentType type, String label, MultipartFile file) {
        String cleanLabel = cleanLabel(label);
        byte[] bytes = readAndCheckSize(file);
        DetectedFileType detected = DetectedFileType.detect(bytes)
                .orElseThrow(() -> new InvalidUploadException("Only JPEG, PNG or PDF files are accepted"));
        if (type == DocumentType.PHOTO && !detected.isImage()) {
            throw new InvalidUploadException("A profile photo must be a JPEG or PNG image");
        }
        if (type == DocumentType.SUPPORTING
                && repository.countByBuddyIdAndType(buddyId, type) >= MAX_SUPPORTING) {
            throw new BusinessRuleException("You can keep at most " + MAX_SUPPORTING + " supporting documents");
        }

        // The key carries no file name or extension, so it reveals nothing about the file.
        String newKey = "buddies/" + buddyId + "/" + UUID.randomUUID();
        storage.put(newKey, new ByteArrayInputStream(bytes), bytes.length, detected.contentType());
        try {
            BuddyDocument saved = type.isSingleSlot()
                    ? replaceOrCreate(buddyId, type, cleanLabel, newKey, detected, bytes.length)
                    : repository.saveAndFlush(newDocument(buddyId, type, cleanLabel, newKey, detected, bytes.length));
            backToReviewIfNeeded(buddyId, type);
            return BuddyDocumentResponse.from(saved);
        } catch (DataIntegrityViolationException e) {
            storage.delete(newKey);
            throw new BusinessRuleException("Another upload of this kind is in progress. Please try again.");
        } catch (RuntimeException e) {
            storage.delete(newKey);
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public List<BuddyDocumentResponse> list(UUID buddyId) {
        return repository.findByBuddyIdOrderByCreatedAtAsc(buddyId).stream()
                .map(BuddyDocumentResponse::from).toList();
    }

    @Transactional
    public void delete(UUID buddyId, UUID documentId) {
        BuddyDocument doc = repository.findByIdAndBuddyId(documentId, buddyId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        if (doc.getType().isSingleSlot()) {
            throw new BusinessRuleException("Your photo and ID proof are replaced by uploading a new one, not deleted");
        }
        repository.delete(doc);
        deleteFileAfterCommit(doc.getStorageKey());
    }

    // ----- helpers -----

    /**
     * New evidence needs a fresh look: a rejected buddy who uploads goes back to the pending queue,
     * and an approved buddy who changes their ID proof does too. Other uploads leave the status alone.
     */
    private void backToReviewIfNeeded(UUID buddyId, DocumentType type) {
        profileRepository.findById(buddyId).ifPresent(profile -> {
            VerificationStatus current = profile.getVerificationStatus();
            boolean reopen = current == VerificationStatus.REJECTED
                    || (current == VerificationStatus.APPROVED && type == DocumentType.ID_PROOF);
            if (reopen) {
                profile.setVerificationStatus(VerificationStatus.PENDING);
                profileRepository.save(profile);
            }
        });
    }

    private BuddyDocument replaceOrCreate(UUID buddyId, DocumentType type, String label, String newKey,
                                          DetectedFileType detected, long size) {
        return repository.findByBuddyIdAndType(buddyId, type)
                .map(existing -> {
                    String oldKey = existing.getStorageKey();
                    existing.setStorageKey(newKey);
                    existing.setContentType(detected.contentType());
                    existing.setSizeBytes(size);
                    existing.setLabel(label);
                    existing.setCreatedAt(Instant.now());
                    BuddyDocument saved = repository.saveAndFlush(existing);
                    deleteFileAfterCommit(oldKey);
                    return saved;
                })
                .orElseGet(() -> repository.saveAndFlush(newDocument(buddyId, type, label, newKey, detected, size)));
    }

    private BuddyDocument newDocument(UUID buddyId, DocumentType type, String label, String key,
                                      DetectedFileType detected, long size) {
        return BuddyDocument.builder()
                .buddyId(buddyId).type(type).label(label).storageKey(key)
                .contentType(detected.contentType()).sizeBytes(size).build();
    }

    private byte[] readAndCheckSize(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidUploadException("The file is empty");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new PayloadTooLargeException("Files can be at most 5 MB");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String cleanLabel(String label) {
        if (label == null || label.isBlank()) {
            return null;
        }
        String trimmed = label.trim();
        if (trimmed.length() > MAX_LABEL) {
            throw new InvalidUploadException("The label can be at most " + MAX_LABEL + " characters");
        }
        return trimmed;
    }

    /** Removes the old file only once the database change is committed, so a rollback keeps it. */
    private void deleteFileAfterCommit(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    storage.delete(key);
                } catch (RuntimeException e) {
                    log.warn("Could not remove stored file {}: {}", key, e.getMessage());
                }
            }
        });
    }
}
