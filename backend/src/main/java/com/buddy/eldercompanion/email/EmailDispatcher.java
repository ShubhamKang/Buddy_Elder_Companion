package com.buddy.eldercompanion.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;

/**
 * Sends queued emails. Each email is handled in its own short transaction that locks only that
 * row, so one slow or failing address never holds up the others, and several app instances can
 * run this at the same time.
 */
@Component
public class EmailDispatcher {

    static final int MAX_ATTEMPTS = 5;
    private static final int BATCH = 50;
    private static final int MAX_ERROR = 500;
    /** Wait before attempts 2, 3, 4 and 5. */
    private static final Duration[] BACKOFF = {
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofMinutes(60)};

    private static final Logger log = LoggerFactory.getLogger(EmailDispatcher.class);

    private final EmailMessageRepository repository;
    private final EmailSender sender;
    private final TransactionTemplate tx;

    public EmailDispatcher(EmailMessageRepository repository, EmailSender sender, TransactionTemplate tx) {
        this.repository = repository;
        this.sender = sender;
        this.tx = tx;
    }

    @Scheduled(fixedDelayString = "${app.mail.dispatch-interval-ms:10000}")
    public void scheduledDispatch() {
        dispatchDue();
    }

    /** Tries every email that is due, up to one batch. Returns how many were tried. */
    public int dispatchDue() {
        int tried = 0;
        while (tried < BATCH && Boolean.TRUE.equals(tx.execute(status -> attemptNext()))) {
            tried++;
        }
        return tried;
    }

    private boolean attemptNext() {
        return repository.lockNextDue(Instant.now()).map(message -> {
            attempt(message);
            return true;
        }).orElse(false);
    }

    private void attempt(EmailMessage message) {
        message.setAttempts(message.getAttempts() + 1);
        try {
            sender.send(new OutgoingEmail(message.getRecipientEmail(), message.getRecipientName(),
                    message.getSubject(), message.getBody()));
            message.setStatus(EmailStatus.SENT);
            message.setSentAt(Instant.now());
            message.setLastError(null);
        } catch (EmailDeliveryException e) {
            recordFailure(message, e.getMessage(), e.isPermanent());
        } catch (RuntimeException e) {
            recordFailure(message, e.getClass().getSimpleName() + ": " + e.getMessage(), false);
        }
        repository.save(message);
    }

    private void recordFailure(EmailMessage message, String error, boolean permanent) {
        message.setLastError(error == null ? null : error.substring(0, Math.min(error.length(), MAX_ERROR)));
        if (permanent || message.getAttempts() >= MAX_ATTEMPTS) {
            message.setStatus(EmailStatus.FAILED);
            log.error("Email {} ({}) failed after {} attempt(s): {}",
                    message.getId(), message.getCategory(), message.getAttempts(), message.getLastError());
        } else {
            message.setNextAttemptAt(Instant.now().plus(BACKOFF[message.getAttempts() - 1]));
            log.warn("Email {} ({}) attempt {} failed, will retry: {}",
                    message.getId(), message.getCategory(), message.getAttempts(), message.getLastError());
        }
    }
}
