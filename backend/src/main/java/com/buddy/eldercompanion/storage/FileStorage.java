package com.buddy.eldercompanion.storage;

import java.io.InputStream;
import java.util.Optional;

/**
 * Where uploaded files (photos, ID documents) are kept. The application only talks to
 * this interface, so the backing server can be any S3-compatible service in production
 * and an in-memory map in tests.
 */
public interface FileStorage {

    /** Stores {@code size} bytes read from {@code data} under {@code key}, replacing any existing file. */
    void put(String key, InputStream data, long size, String contentType);

    /** Returns the file, or empty if there is none. The caller must close {@link StoredFile#content()}. */
    Optional<StoredFile> get(String key);

    /** Removes the file. Does nothing if it does not exist. */
    void delete(String key);
}
