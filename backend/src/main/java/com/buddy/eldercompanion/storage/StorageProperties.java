package com.buddy.eldercompanion.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Binds {@code app.storage.*}: the S3-compatible server that holds uploaded files. */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(
        String endpoint,
        String bucket,
        String region,
        String accessKey,
        String secretKey
) {
}
