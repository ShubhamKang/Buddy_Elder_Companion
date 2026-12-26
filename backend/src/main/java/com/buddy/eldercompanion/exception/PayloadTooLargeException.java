package com.buddy.eldercompanion.exception;

/** The upload is bigger than the allowed size (maps to 413). */
public class PayloadTooLargeException extends RuntimeException {
    public PayloadTooLargeException(String message) {
        super(message);
    }
}
