package com.buddy.eldercompanion.email;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Queues an email as part of the caller's transaction, so it is sent only if the business
 * change commits. Calling it outside a transaction is an error.
 */
@Component
public class EmailOutbox {

    private static final int MAX_SUBJECT = 200;
    private static final int MAX_BODY = 4000;

    private final EmailMessageRepository repository;

    public EmailOutbox(EmailMessageRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID enqueue(EmailCategory category, String to, String toName, String subject, String body, UUID relatedId) {
        EmailMessage message = repository.save(EmailMessage.builder()
                .category(category)
                .recipientEmail(to.trim())
                .recipientName(toName)
                // Line breaks in a subject could add mail headers, so they become spaces.
                .subject(truncate(subject.replaceAll("[\\r\\n]+", " ").trim(), MAX_SUBJECT))
                .body(truncate(body, MAX_BODY))
                .relatedId(relatedId)
                .build());
        return message.getId();
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
