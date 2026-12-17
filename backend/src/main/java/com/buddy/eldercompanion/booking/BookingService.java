package com.buddy.eldercompanion.booking;

import com.buddy.eldercompanion.booking.dto.BookingResponse;
import com.buddy.eldercompanion.booking.dto.CreateBookingRequest;
import com.buddy.eldercompanion.common.PageResponse;
import com.buddy.eldercompanion.exception.BusinessRuleException;
import com.buddy.eldercompanion.exception.ResourceNotFoundException;
import com.buddy.eldercompanion.notification.NotificationEvent;
import com.buddy.eldercompanion.profile.BuddyProfileRepository;
import com.buddy.eldercompanion.user.Role;
import com.buddy.eldercompanion.user.UserDirectory;
import com.buddy.eldercompanion.user.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Orchestrates the booking lifecycle. Each transition validates both that the
 * move is legal (per {@link BookingStatus}) and that the acting user is allowed
 * to perform it (elder vs buddy). Responses carry the elder/buddy display names.
 */
@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final UserDirectory userDirectory;
    private final UserRepository userRepository;
    private final BuddyProfileRepository buddyProfileRepository;

    public BookingService(BookingRepository bookingRepository,
                          ApplicationEventPublisher eventPublisher,
                          UserDirectory userDirectory,
                          UserRepository userRepository,
                          BuddyProfileRepository buddyProfileRepository) {
        this.bookingRepository = bookingRepository;
        this.eventPublisher = eventPublisher;
        this.userDirectory = userDirectory;
        this.userRepository = userRepository;
        this.buddyProfileRepository = buddyProfileRepository;
    }

    // ----- Elder actions -----

    @Transactional
    public BookingResponse create(UUID elderId, CreateBookingRequest request) {
        if (request.type() == BookingType.SCHEDULED) {
            if (request.scheduledAt() == null || request.scheduledAt().isBefore(Instant.now())) {
                throw new BusinessRuleException("Scheduled bookings require a future scheduledAt");
            }
        }
        if (request.requestedBuddyId() != null) {
            requireRequestableBuddy(request.requestedBuddyId());
        }
        Booking booking = Booking.builder()
                .elderId(elderId)
                .requestedBuddyId(request.requestedBuddyId())
                .status(BookingStatus.REQUESTED)
                .type(request.type())
                .serviceNotes(request.serviceNotes())
                .scheduledAt(request.type() == BookingType.SCHEDULED ? request.scheduledAt() : null)
                .addressLine(request.addressLine())
                .city(request.city())
                .latitude(request.latitude())
                .longitude(request.longitude())
                .build();
        Booking saved = bookingRepository.save(booking);
        if (saved.getRequestedBuddyId() != null) {
            eventPublisher.publishEvent(new NotificationEvent(
                    saved.getRequestedBuddyId(), "BOOKING_REQUESTED", "New request for you",
                    userDirectory.name(elderId) + " asked for you.", saved.getId()));
        }
        return toResponse(saved);
    }

    @Transactional
    public BookingResponse cancel(UUID elderId, UUID bookingId, String reason) {
        Booking booking = requireElderBooking(elderId, bookingId);
        transition(booking, BookingStatus.CANCELLED);
        booking.setCancelReason(reason);
        return toResponse(bookingRepository.save(booking));
    }

    /**
     * Turns a request addressed to one buddy into an open request for everyone nearby.
     * A new booking is created, so the original keeps its history; if the original is
     * still waiting for an answer it is cancelled. Each booking can be reopened once.
     */
    @Transactional
    public BookingResponse openToAll(UUID elderId, UUID bookingId) {
        Booking original = requireElderBooking(elderId, bookingId);
        boolean reopenable = original.getRequestedBuddyId() != null
                && (original.getStatus() == BookingStatus.REQUESTED || original.getStatus() == BookingStatus.REJECTED);
        if (!reopenable) {
            throw new BusinessRuleException("Only a waiting or declined request for a specific buddy can be opened to all");
        }
        if (bookingRepository.existsByReopenedFromId(bookingId)) {
            throw new BusinessRuleException("This request was already opened to all buddies");
        }
        if (original.getStatus() == BookingStatus.REQUESTED) {
            transition(original, BookingStatus.CANCELLED);
            original.setCancelReason("Opened to all buddies");
            bookingRepository.save(original);
        }
        Booking copy = Booking.builder()
                .elderId(elderId)
                .reopenedFromId(bookingId)
                .status(BookingStatus.REQUESTED)
                .type(original.getType())
                .serviceNotes(original.getServiceNotes())
                .scheduledAt(original.getScheduledAt())
                .addressLine(original.getAddressLine())
                .city(original.getCity())
                .latitude(original.getLatitude())
                .longitude(original.getLongitude())
                .build();
        try {
            return toResponse(bookingRepository.saveAndFlush(copy));
        } catch (DataIntegrityViolationException e) {
            // A concurrent request won the race; the unique index allows one reopen only.
            throw new BusinessRuleException("This request was already opened to all buddies");
        }
    }

    // ----- Buddy actions -----

    @Transactional
    public BookingResponse accept(UUID buddyId, UUID bookingId) {
        Booking booking = requireBookingAnswerableBy(buddyId, bookingId);
        if (booking.getBuddyId() != null) {
            throw new BusinessRuleException("Booking already assigned to a buddy");
        }
        transition(booking, BookingStatus.ACCEPTED);
        booking.setBuddyId(buddyId);
        Booking saved = bookingRepository.save(booking);
        eventPublisher.publishEvent(new NotificationEvent(
                saved.getElderId(), "BOOKING_ACCEPTED", "Your booking was accepted",
                "A buddy accepted your booking request.", saved.getId()));
        return toResponse(saved);
    }

    /**
     * A buddy declines a request. For a request addressed to this buddy, the booking is
     * rejected and the elder is told, so they can ask others. For an open request, it only
     * disappears from this buddy's list and stays available to everyone else.
     */
    @Transactional
    public BookingResponse reject(UUID buddyId, UUID bookingId) {
        Booking booking = requireBookingAnswerableBy(buddyId, bookingId);
        if (booking.getRequestedBuddyId() == null) {
            if (!booking.getStatus().canTransitionTo(BookingStatus.REJECTED) || booking.getBuddyId() != null) {
                throw new BusinessRuleException(
                        "Illegal transition: " + booking.getStatus() + " -> " + BookingStatus.REJECTED);
            }
            bookingRepository.recordDecline(bookingId, buddyId);
            return toResponse(booking);
        }
        transition(booking, BookingStatus.REJECTED);
        Booking saved = bookingRepository.save(booking);
        String buddyName = userDirectory.name(buddyId);
        eventPublisher.publishEvent(new NotificationEvent(
                saved.getElderId(), "BOOKING_DECLINED", buddyName + " declined your request",
                "You can ask other nearby buddies instead.", saved.getId()));
        return toResponse(saved);
    }

    @Transactional
    public BookingResponse start(UUID buddyId, UUID bookingId) {
        Booking booking = requireBuddyBooking(buddyId, bookingId);
        transition(booking, BookingStatus.IN_PROGRESS);
        booking.setStartedAt(Instant.now());
        return toResponse(bookingRepository.save(booking));
    }

    @Transactional
    public BookingResponse complete(UUID buddyId, UUID bookingId) {
        Booking booking = requireBuddyBooking(buddyId, bookingId);
        transition(booking, BookingStatus.COMPLETED);
        booking.setCompletedAt(Instant.now());
        Booking saved = bookingRepository.save(booking);
        eventPublisher.publishEvent(new NotificationEvent(
                saved.getElderId(), "BOOKING_COMPLETED", "Your booking is complete",
                "Your care session has been completed. You can leave a review.", saved.getId()));
        return toResponse(saved);
    }

    // ----- Queries -----

    @Transactional(readOnly = true)
    public BookingResponse get(UUID userId, UUID bookingId) {
        Booking booking = requireBooking(bookingId);
        if (!booking.getElderId().equals(userId)
                && !userId.equals(booking.getBuddyId())
                && !userId.equals(booking.getRequestedBuddyId())) {
            // Hide existence from unrelated users.
            throw new ResourceNotFoundException("Booking not found");
        }
        return toResponse(booking);
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> listForElder(UUID elderId, Pageable pageable) {
        return toPage(bookingRepository.findByElderId(elderId, pageable));
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> listForBuddy(UUID buddyId, Pageable pageable) {
        return toPage(bookingRepository.findByBuddyId(buddyId, pageable));
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> listOpenRequests(UUID buddyId, Pageable pageable) {
        return toPage(bookingRepository.findOpenFor(buddyId, pageable));
    }

    // ----- Helpers -----

    private BookingResponse toResponse(Booking b) {
        return BookingResponse.from(b).withNames(
                userDirectory.name(b.getElderId()),
                userDirectory.name(b.getBuddyId()),
                userDirectory.name(b.getRequestedBuddyId()));
    }

    /** Maps a page of bookings, resolving all names with one batched lookup. */
    private PageResponse<BookingResponse> toPage(Page<Booking> page) {
        List<UUID> ids = new ArrayList<>();
        page.getContent().forEach(b -> {
            ids.add(b.getElderId());
            ids.add(b.getBuddyId());
            ids.add(b.getRequestedBuddyId());
        });
        Map<UUID, String> names = userDirectory.names(ids);
        return PageResponse.from(page, b -> BookingResponse.from(b)
                .withNames(names.get(b.getElderId()), names.get(b.getBuddyId()),
                        names.get(b.getRequestedBuddyId())));
    }

    /** The target must be a buddy account with an available profile. */
    private void requireRequestableBuddy(UUID buddyId) {
        boolean isBuddy = userRepository.findById(buddyId)
                .map(u -> u.getRole() == Role.BUDDY)
                .orElse(false);
        if (!isBuddy) {
            throw new ResourceNotFoundException("Buddy not found");
        }
        boolean available = buddyProfileRepository.findById(buddyId)
                .map(p -> p.isAvailable())
                .orElse(false);
        if (!available) {
            throw new BusinessRuleException("That buddy is not available right now");
        }
    }

    private void transition(Booking booking, BookingStatus target) {
        if (!booking.getStatus().canTransitionTo(target)) {
            throw new BusinessRuleException(
                    "Illegal transition: " + booking.getStatus() + " -> " + target);
        }
        booking.setStatus(target);
    }

    private Booking requireBooking(UUID bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
    }

    /** A request addressed to another buddy is hidden: it looks like it does not exist. */
    private Booking requireBookingAnswerableBy(UUID buddyId, UUID bookingId) {
        Booking booking = requireBooking(bookingId);
        if (booking.getRequestedBuddyId() != null && !booking.getRequestedBuddyId().equals(buddyId)) {
            throw new ResourceNotFoundException("Booking not found");
        }
        return booking;
    }

    private Booking requireElderBooking(UUID elderId, UUID bookingId) {
        return bookingRepository.findByIdAndElderId(bookingId, elderId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
    }

    private Booking requireBuddyBooking(UUID buddyId, UUID bookingId) {
        return bookingRepository.findByIdAndBuddyId(bookingId, buddyId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
    }
}
