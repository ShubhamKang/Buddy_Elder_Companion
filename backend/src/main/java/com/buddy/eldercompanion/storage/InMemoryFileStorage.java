package com.buddy.eldercompanion.storage;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps files in memory. Used by the {@code test} profile so tests need no storage server. */
@Component
@Profile("test")
public class InMemoryFileStorage implements FileStorage {

    private record Entry(byte[] bytes, String contentType) {
    }

    private final Map<String, Entry> files = new ConcurrentHashMap<>();

    @Override
    public void put(String key, InputStream data, long size, String contentType) {
        try (data) {
            files.put(key, new Entry(data.readAllBytes(), contentType));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Optional<StoredFile> get(String key) {
        Entry entry = files.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        return Optional.of(new StoredFile(new ByteArrayInputStream(entry.bytes()), entry.contentType(), entry.bytes().length));
    }

    @Override
    public void delete(String key) {
        files.remove(key);
    }

    /** All stored keys, so tests can check nothing is left behind. */
    public Set<String> keys() {
        return Set.copyOf(files.keySet());
    }
}
