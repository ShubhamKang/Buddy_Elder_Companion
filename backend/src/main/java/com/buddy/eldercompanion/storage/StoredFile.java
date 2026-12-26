package com.buddy.eldercompanion.storage;

import java.io.InputStream;

/** A file read from storage. The stream must be closed by the reader. */
public record StoredFile(InputStream content, String contentType, long size) {
}
