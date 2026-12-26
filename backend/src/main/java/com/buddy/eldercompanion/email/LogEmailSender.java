package com.buddy.eldercompanion.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Used when no email provider is configured. Writes a short line per email so development still
 * shows that one was sent. Never logs the body, and masks the address, since SOS emails carry
 * a location.
 */
public class LogEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger("EmailSender");

    @Override
    public void send(OutgoingEmail email) {
        log.info("[EMAIL] to={} subject='{}'", mask(email.to()), email.subject());
    }

    static String mask(String address) {
        int at = address.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return address.charAt(0) + "***" + address.substring(at);
    }
}
