package com.buddy.eldercompanion.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A request for help raised by an elder, optionally assigned to a buddy, moving
 * through the {@link BookingStatus} lifecycle. Location fields are a snapshot so
 * the booking stays stable even if the source address later changes.
 */
@Entity
@Table(name = "bookings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Booking {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "elder_id", nullable = false, updatable = false)
    private UUID elderId;

    @Column(name = "buddy_id")
    private UUID buddyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingType type;

    @Column(name = "service_notes")
    private String serviceNotes;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "address_line")
    private String addressLine;

    @Column
    private String city;

    @Column
    private Double latitude;

    @Column
    private Double longitude;

    /** The buddy the elder asked for; null when the request is open to all nearby buddies. */
    @Column(name = "requested_buddy_id")
    private UUID requestedBuddyId;

    /** The earlier directed booking this one was opened up from, if any. */
    @Column(name = "reopened_from_id")
    private UUID reopenedFromId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (status == null) {
            status = BookingStatus.REQUESTED;
        }
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
