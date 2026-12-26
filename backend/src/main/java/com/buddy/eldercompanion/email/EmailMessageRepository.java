package com.buddy.eldercompanion.email;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmailMessageRepository extends JpaRepository<EmailMessage, UUID> {

    /**
     * Locks the oldest email that is due. Rows locked by another dispatcher are skipped, so two
     * instances never send the same email. Must run inside a transaction.
     */
    @Query(value = """
            SELECT * FROM email_messages
            WHERE status = 'PENDING' AND next_attempt_at <= :now
            ORDER BY next_attempt_at
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<EmailMessage> lockNextDue(@Param("now") Instant now);

    List<EmailMessage> findByRelatedIdOrderByCreatedAtAsc(UUID relatedId);
}
