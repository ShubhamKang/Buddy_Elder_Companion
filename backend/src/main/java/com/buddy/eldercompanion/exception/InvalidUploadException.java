package com.buddy.eldercompanion.exception;

/** The uploaded file or its details are not acceptable (maps to 400). */
public class InvalidUploadException extends RuntimeException {
    public InvalidUploadException(String message) {
        super(message);
    }
}
