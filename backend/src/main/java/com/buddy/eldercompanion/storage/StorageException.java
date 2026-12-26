package com.buddy.eldercompanion.storage;

/** The storage server could not complete a request. */
public class StorageException extends RuntimeException {
    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
