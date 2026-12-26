package com.buddy.eldercompanion.email;

/** One plain-text email to one address, as handed to an {@link EmailSender}. */
public record OutgoingEmail(String to, String toName, String subject, String body) {
}
