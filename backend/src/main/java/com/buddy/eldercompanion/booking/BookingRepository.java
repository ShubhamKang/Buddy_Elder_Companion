package com.buddy.eldercompanion.booking;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    Page<Booking> findByElderId(UUID elderId, Pageable pageable);

    Page<Booking> findByBuddyId(UUID buddyId, Pageable pageable);

    /**
     * Unassigned requests a buddy may answer: those open to everyone plus those
     * addressed to this buddy. Requests addressed to someone else are excluded.
     */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.status = com.buddy.eldercompanion.booking.BookingStatus.REQUESTED
              AND b.buddyId IS NULL
              AND (b.requestedBuddyId IS NULL OR b.requestedBuddyId = :buddyId)
            """)
    Page<Booking> findOpenFor(@Param("buddyId") UUID buddyId, Pageable pageable);

    Optional<Booking> findByIdAndElderId(UUID id, UUID elderId);

    Optional<Booking> findByIdAndBuddyId(UUID id, UUID buddyId);

    boolean existsByReopenedFromId(UUID reopenedFromId);

    boolean existsByIdAndElderId(UUID id, UUID elderId);

    boolean existsByIdAndBuddyId(UUID id, UUID buddyId);
}
