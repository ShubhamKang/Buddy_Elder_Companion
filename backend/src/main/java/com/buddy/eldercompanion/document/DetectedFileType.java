package com.buddy.eldercompanion.document;

import java.util.Arrays;
import java.util.Optional;

/**
 * The only file types accepted for uploads, identified from the first bytes of the file
 * ("magic numbers"). The file name and the content type sent by the client are never trusted.
 */
public enum DetectedFileType {
    JPEG("image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PNG("image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}),
    PDF("application/pdf", new byte[] {'%', 'P', 'D', 'F', '-'});

    private final String contentType;
    private final byte[] signature;

    DetectedFileType(String contentType, byte[] signature) {
        this.contentType = contentType;
        this.signature = signature;
    }

    public String contentType() {
        return contentType;
    }

    public boolean isImage() {
        return this != PDF;
    }

    public static Optional<DetectedFileType> detect(byte[] bytes) {
        return Arrays.stream(values())
                .filter(t -> bytes.length >= t.signature.length
                        && Arrays.equals(Arrays.copyOf(bytes, t.signature.length), t.signature))
                .findFirst();
    }
}
