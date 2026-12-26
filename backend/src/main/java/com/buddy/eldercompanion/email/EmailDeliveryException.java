package com.buddy.eldercompanion.email;

/**
 * An email could not be sent. {@code permanent} means trying again will not help (for example the
 * provider says the address is invalid), so the message is marked failed at once.
 */
public class EmailDeliveryException extends RuntimeException {

    private final boolean permanent;

    public EmailDeliveryException(String message, boolean permanent) {
        super(message);
        this.permanent = permanent;
    }

    public EmailDeliveryException(String message, boolean permanent, Throwable cause) {
        super(message, cause);
        this.permanent = permanent;
    }

    public boolean isPermanent() {
        return permanent;
    }
}
