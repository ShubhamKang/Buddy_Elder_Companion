package com.buddy.eldercompanion.email;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

/** Sends through an SMTP server: Mailpit locally, or any SMTP provider on hosts that allow it. */
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailer;
    private final String from;
    private final String fromName;

    public SmtpEmailSender(JavaMailSender mailer, String from, String fromName) {
        this.mailer = mailer;
        this.from = from;
        this.fromName = fromName;
    }

    @Override
    public void send(OutgoingEmail email) {
        MimeMessage message;
        try {
            message = mailer.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(from, fromName);
            if (email.toName() == null || email.toName().isBlank()) {
                helper.setTo(email.to());
            } else {
                helper.setTo(new jakarta.mail.internet.InternetAddress(email.to(), email.toName(), StandardCharsets.UTF_8.name()));
            }
            helper.setSubject(email.subject());
            helper.setText(email.body(), false);
        } catch (MessagingException | UnsupportedEncodingException | MailParseException | MailPreparationException e) {
            // The message itself is wrong (usually the address); sending it again will not help.
            throw new EmailDeliveryException("Could not build email: " + e.getMessage(), true, e);
        }
        try {
            mailer.send(message);
        } catch (MailParseException | MailPreparationException e) {
            throw new EmailDeliveryException("Could not build email: " + e.getMessage(), true, e);
        } catch (MailException e) {
            throw new EmailDeliveryException("SMTP send failed: " + e.getMessage(), false, e);
        }
    }
}
