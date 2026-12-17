package com.buddy.eldercompanion.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Records that a buddy declined an open booking request, so it no longer shows in
 * that buddy's list. Rows are written by {@link BookingRepository#recordDecline} and
 * only read through the open-requests query.
 */
@Entity
@Table(name = "booking_declines")
@IdClass(BookingDecline.Key.class)
@Getter
@NoArgsConstructor
public class BookingDecline {

    @Id
    @Column(name = "booking_id", nullable = false, updatable = false)
    private UUID bookingId;

    @Id
    @Column(name = "buddy_id", nullable = false, updatable = false)
    private UUID buddyId;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @EqualsAndHashCode
    @NoArgsConstructor
    public static class Key implements Serializable {
        private UUID bookingId;
        private UUID buddyId;
    }
}
