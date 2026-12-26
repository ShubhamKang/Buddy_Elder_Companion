package com.buddy.eldercompanion.email;

import com.buddy.eldercompanion.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static java.time.temporal.ChronoUnit.SECONDS;

class EmailDispatcherIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private EmailOutbox outbox;

    @Autowired
    private EmailDispatcher dispatcher;

    @Autowired
    private EmailMessageRepository repository;

    @Autowired
    private RecordingEmailSender sender;

    @Autowired
    private TransactionTemplate tx;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    private static String address() {
        return "person-" + UUID.randomUUID() + "@example.com";
    }

    private UUID enqueue(String to) {
        return tx.execute(s -> outbox.enqueue(EmailCategory.SOS, to, "Asha", "SOS from Ravi", "Please call Ravi.", null));
    }

    private EmailMessage reload(UUID id) {
        return repository.findById(id).orElseThrow();
    }

    /** Makes a row that is waiting for a retry due now, as if the wait had passed. */
    private void makeDue(UUID id) {
        tx.executeWithoutResult(s -> {
            EmailMessage m = reload(id);
            m.setNextAttemptAt(Instant.now().minusSeconds(1));
            repository.save(m);
        });
    }

    @Test
    void sendsAQueuedEmailAndMarksItSent() {
        String to = address();
        UUID id = enqueue(to);

        dispatcher.dispatchDue();

        EmailMessage m = reload(id);
        assertThat(m.getStatus()).isEqualTo(EmailStatus.SENT);
        assertThat(m.getSentAt()).isNotNull();
        assertThat(m.getAttempts()).isEqualTo(1);
        assertThat(sender.sentTo(to)).singleElement().satisfies(e -> {
            assertThat(e.subject()).isEqualTo("SOS from Ravi");
            assertThat(e.body()).isEqualTo("Please call Ravi.");
            assertThat(e.toName()).isEqualTo("Asha");
        });
    }

    @Test
    void aSentEmailIsNotSentAgain() {
        String to = address();
        enqueue(to);

        dispatcher.dispatchDue();
        dispatcher.dispatchDue();

        assertThat(sender.sentTo(to)).hasSize(1);
    }

    @Test
    void aFailedSendIsRetriedAfterOneMinuteThenFiveThenFifteenThenSixty() {
        String to = address();
        sender.failFor(to, false);
        UUID id = enqueue(to);
        long[] waits = {60, 300, 900, 3600};

        for (int attempt = 1; attempt <= 4; attempt++) {
            Instant before = Instant.now();
            dispatcher.dispatchDue();
            EmailMessage m = reload(id);
            assertThat(m.getStatus()).isEqualTo(EmailStatus.PENDING);
            assertThat(m.getAttempts()).isEqualTo(attempt);
            assertThat(m.getLastError()).contains("Simulated failure");
            assertThat(m.getNextAttemptAt()).isCloseTo(before.plusSeconds(waits[attempt - 1]), within(5, SECONDS));
            makeDue(id);
        }
    }

    @Test
    void itGivesUpAfterFiveFailedAttempts() {
        String to = address();
        sender.failFor(to, false);
        UUID id = enqueue(to);

        for (int attempt = 1; attempt <= 5; attempt++) {
            dispatcher.dispatchDue();
            if (attempt < 5) {
                makeDue(id);
            }
        }

        EmailMessage m = reload(id);
        assertThat(m.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(m.getAttempts()).isEqualTo(5);
        makeDue(id);
        dispatcher.dispatchDue();
        assertThat(reload(id).getAttempts()).isEqualTo(5);
    }

    @Test
    void aPermanentFailureIsNotRetried() {
        String to = address();
        sender.failFor(to, true);
        UUID id = enqueue(to);

        dispatcher.dispatchDue();

        EmailMessage m = reload(id);
        assertThat(m.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(m.getAttempts()).isEqualTo(1);
    }

    @Test
    void aRetryLaterSucceedsWhenTheProviderRecovers() {
        String to = address();
        sender.failFor(to, false);
        UUID id = enqueue(to);
        dispatcher.dispatchDue();

        sender.recover(to);
        makeDue(id);
        dispatcher.dispatchDue();

        assertThat(reload(id).getStatus()).isEqualTo(EmailStatus.SENT);
        assertThat(sender.sentTo(to)).hasSize(1);
    }

    @Test
    void oneFailingAddressDoesNotStopTheOthers() {
        String bad = address();
        String good = address();
        sender.failFor(bad, false);
        UUID badId = enqueue(bad);
        UUID goodId = enqueue(good);

        dispatcher.dispatchDue();

        assertThat(reload(badId).getStatus()).isEqualTo(EmailStatus.PENDING);
        assertThat(reload(goodId).getStatus()).isEqualTo(EmailStatus.SENT);
    }

    @Test
    void anEmailWaitingForItsRetryIsNotSentEarly() {
        String to = address();
        UUID id = enqueue(to);
        tx.executeWithoutResult(s -> {
            EmailMessage m = reload(id);
            m.setNextAttemptAt(Instant.now().plus(Duration.ofMinutes(10)));
            repository.save(m);
        });

        dispatcher.dispatchDue();

        assertThat(reload(id).getStatus()).isEqualTo(EmailStatus.PENDING);
        assertThat(sender.sentTo(to)).isEmpty();
    }

    @Test
    void anEmailQueuedInATransactionThatRollsBackIsNeverSent() {
        String to = address();

        tx.executeWithoutResult(s -> {
            outbox.enqueue(EmailCategory.SOS, to, null, "Subject", "Body", null);
            s.setRollbackOnly();
        });
        dispatcher.dispatchDue();

        assertThat(sender.sentTo(to)).isEmpty();
        assertThat(repository.findAll()).noneMatch(m -> m.getRecipientEmail().equals(to));
    }

    @Test
    void emailsCanOnlyBeQueuedAsPartOfABusinessChange() {
        assertThatThrownBy(() -> outbox.enqueue(EmailCategory.SOS, address(), null, "Subject", "Body", null))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void lineBreaksAreRemovedFromTheSubject() {
        String to = address();
        UUID id = tx.execute(s -> outbox.enqueue(EmailCategory.SOS, to, null, "Hello\r\nBcc: someone@evil.test", "Body", null));

        assertThat(reload(id).getSubject()).isEqualTo("Hello Bcc: someone@evil.test");
    }

    @Test
    // Without SKIP LOCKED the dispatcher would wait on the lock forever; a separate-thread timeout fails the test instead.
    @org.junit.jupiter.api.Timeout(value = 30, threadMode = org.junit.jupiter.api.Timeout.ThreadMode.SEPARATE_THREAD)
    void anEmailBeingSentByAnotherInstanceIsSkipped() throws Exception {
        String to = address();
        UUID id = enqueue(to);
        java.util.concurrent.CountDownLatch locked = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);

        // "Another instance" holds the row lock while this one runs.
        Thread other = new Thread(() -> tx.executeWithoutResult(s -> {
            jdbc.queryForObject("SELECT id FROM email_messages WHERE id = ? FOR UPDATE", UUID.class, id);
            locked.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        other.setDaemon(true);
        other.start();
        assertThat(locked.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

        dispatcher.dispatchDue();
        assertThat(sender.sentTo(to)).isEmpty();

        release.countDown();
        other.join(10_000);
        dispatcher.dispatchDue();
        assertThat(sender.sentTo(to)).hasSize(1);
    }
}
