package com.buddy.eldercompanion.storage;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Behaviour every {@link FileStorage} implementation must share. */
abstract class FileStorageContractTest {

    abstract FileStorage storage();

    private static String newKey() {
        return "buddies/test/" + UUID.randomUUID();
    }

    private void put(FileStorage storage, String key, byte[] data, String contentType) {
        storage.put(key, new ByteArrayInputStream(data), data.length, contentType);
    }

    private byte[] read(StoredFile file) throws IOException {
        try (var in = file.content()) {
            return in.readAllBytes();
        }
    }

    @Test
    void returnsWhatWasStoredWithItsTypeAndSize() throws Exception {
        String key = newKey();
        byte[] data = {1, 2, 3, 4, 5};

        put(storage(), key, data, "image/png");

        Optional<StoredFile> found = storage().get(key);
        assertThat(found).isPresent();
        assertThat(found.get().contentType()).isEqualTo("image/png");
        assertThat(found.get().size()).isEqualTo(5);
        assertThat(read(found.get())).isEqualTo(data);
    }

    @Test
    void reportsAMissingKeyAsEmpty() {
        assertThat(storage().get(newKey())).isEmpty();
    }

    @Test
    void deleteRemovesTheFile() {
        String key = newKey();
        put(storage(), key, new byte[] {9}, "application/pdf");

        storage().delete(key);

        assertThat(storage().get(key)).isEmpty();
    }

    @Test
    void deletingAMissingKeyIsHarmless() {
        storage().delete(newKey());
    }

    @Test
    void storingAgainUnderTheSameKeyReplacesTheFile() throws Exception {
        String key = newKey();
        put(storage(), key, new byte[] {1}, "image/png");
        put(storage(), key, new byte[] {2, 2}, "image/jpeg");

        StoredFile found = storage().get(key).orElseThrow();
        assertThat(found.contentType()).isEqualTo("image/jpeg");
        assertThat(read(found)).isEqualTo(new byte[] {2, 2});
    }
}
