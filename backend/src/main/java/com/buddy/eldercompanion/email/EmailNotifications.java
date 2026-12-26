package com.buddy.eldercompanion.email;

import com.buddy.eldercompanion.user.Role;
import com.buddy.eldercompanion.user.User;
import com.buddy.eldercompanion.user.UserRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Writes and queues every email the app sends. Only three kinds of event send email: a buddy's
 * verification decision, care reminders, and SOS alerts. Must be called inside the transaction
 * of the change that triggers the email.
 */
@Component
public class EmailNotifications {

    private static final String SIGN_OFF = "\n\n- The Buddy team";

    private final EmailOutbox outbox;
    private final UserRepository users;
    private final String publicUrl;
    private final DateTimeFormatter when;

    public EmailNotifications(EmailOutbox outbox, UserRepository users, AppMailProperties props) {
        this.outbox = outbox;
        this.users = users;
        this.publicUrl = props.publicUrl();
        this.when = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a z", Locale.ENGLISH).withZone(ZoneId.of(props.timeZone()));
    }

    // ----- verification -----

    public void verificationDecided(UUID buddyId, boolean approved, String note) {
        users.findById(buddyId).ifPresent(buddy -> {
            StringBuilder body = new StringBuilder("Hi ").append(buddy.getFullName()).append(",\n\n");
            if (approved) {
                body.append("An admin has reviewed your documents and approved your Buddy profile. ")
                        .append("You can now accept requests from elders.");
            } else {
                body.append("An admin has reviewed your documents and could not approve your Buddy profile yet.");
            }
            if (note != null && !note.isBlank()) {
                body.append("\n\nNote from the admin: ").append(note.trim());
            }
            if (approved) {
                body.append("\n\nOpen your dashboard: ").append(publicUrl).append("/buddy-dashboard");
            } else {
                body.append("\n\nYou can upload new documents here, and your profile will be reviewed again: ")
                        .append(publicUrl).append("/buddy/documents");
            }
            outbox.enqueue(EmailCategory.VERIFICATION, buddy.getEmail(), buddy.getFullName(),
                    approved ? "Your Buddy profile is approved" : "Your Buddy profile was not approved",
                    body.append(SIGN_OFF).toString(), buddyId);
        });
    }

    // ----- care -----

    /** @param kind "medication" or "appointment" */
    public void reminderDue(UUID elderId, String kind, String message, Instant at, UUID reminderId) {
        users.findById(elderId).ifPresent(elder -> outbox.enqueue(EmailCategory.CARE_REMINDER, elder.getEmail(),
                elder.getFullName(),
                capitalize(kind) + " reminder",
                "Hi " + elder.getFullName() + ",\n\n"
                        + "This is your " + kind + " reminder for " + when.format(at) + ":\n\n"
                        + message
                        + "\n\nSee all your reminders: " + publicUrl + "/care"
                        + SIGN_OFF,
                reminderId));
    }

    public void carePlanDue(UUID elderId, String title, Instant at, UUID planId) {
        users.findById(elderId).ifPresent(elder -> outbox.enqueue(EmailCategory.CARE_REMINDER, elder.getEmail(),
                elder.getFullName(),
                "Care plan due: " + title,
                "Hi " + elder.getFullName() + ",\n\n"
                        + "Your care plan \"" + title + "\" is due (" + when.format(at) + ")."
                        + "\n\nSee your care plans: " + publicUrl + "/care"
                        + SIGN_OFF,
                planId));
    }

    // ----- SOS -----

    /** Emails every admin and every given contact. Contacts without an email are not passed in. */
    public void sosRaised(UUID elderId, UUID alertId, Double latitude, Double longitude, String note, Instant at,
                          List<EmailRecipient> contacts) {
        User elder = users.findById(elderId).orElse(null);
        if (elder == null) {
            return;
        }
        String name = elder.getFullName();
        String alert = sosBody(elder, latitude, longitude, note, at);
        String subject = "SOS from " + name;

        for (EmailRecipient contact : contacts) {
            outbox.enqueue(EmailCategory.SOS, contact.email(), contact.name(), subject,
                    alert + "\n\nYou are receiving this because " + name + " added you as an emergency contact on Buddy."
                            + SIGN_OFF,
                    alertId);
        }
        for (User admin : users.findByRole(Role.ADMIN)) {
            outbox.enqueue(EmailCategory.SOS, admin.getEmail(), admin.getFullName(), subject,
                    alert + "\n\nYou are receiving this because you are a Buddy admin. Follow up in the admin console: "
                            + publicUrl + "/admin"
                            + SIGN_OFF,
                    alertId);
        }
    }

    private String sosBody(User elder, Double latitude, Double longitude, String note, Instant at) {
        String name = elder.getFullName();
        StringBuilder body = new StringBuilder(name).append(" has raised an SOS on Buddy at ").append(when.format(at)).append(".\n\n");
        if (latitude != null && longitude != null) {
            String lat = plain(latitude);
            String lng = plain(longitude);
            body.append("Location: ").append(lat).append(", ").append(lng).append('\n')
                    .append("Map: https://maps.google.com/?q=").append(lat).append(',').append(lng);
        } else {
            body.append("Location: not available. Their phone did not share a location.");
        }
        if (note != null && !note.isBlank()) {
            body.append("\n\nNote from ").append(name).append(": ").append(note.trim());
        }
        String phone = elder.getPhone();
        if (phone != null && !phone.isBlank()) {
            body.append("\n\nPlease call ").append(name).append(" now on ").append(phone)
                    .append(". If you cannot reach them, call emergency services on 112.");
        } else {
            body.append("\n\nPlease try to reach ").append(name).append(" now. If you cannot, call emergency services on 112.");
        }
        return body.toString();
    }

    private static String plain(Double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
