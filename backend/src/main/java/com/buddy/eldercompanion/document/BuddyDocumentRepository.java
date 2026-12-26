package com.buddy.eldercompanion.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BuddyDocumentRepository extends JpaRepository<BuddyDocument, UUID> {

    List<BuddyDocument> findByBuddyIdOrderByCreatedAtAsc(UUID buddyId);

    Optional<BuddyDocument> findByBuddyIdAndType(UUID buddyId, DocumentType type);

    Optional<BuddyDocument> findByIdAndBuddyId(UUID id, UUID buddyId);

    List<BuddyDocument> findByBuddyIdInOrderByCreatedAtAsc(Collection<UUID> buddyIds);

    boolean existsByBuddyIdAndType(UUID buddyId, DocumentType type);

    long countByBuddyIdAndType(UUID buddyId, DocumentType type);
}
