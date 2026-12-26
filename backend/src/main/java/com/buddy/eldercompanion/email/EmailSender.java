package com.buddy.eldercompanion.email;

/** Sends one email now. Implementations: log (default), SMTP and the Brevo HTTPS API. */
public interface EmailSender {

    /** @throws EmailDeliveryException if the email was not accepted */
    void send(OutgoingEmail email);
}
