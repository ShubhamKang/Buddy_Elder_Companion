package com.buddy.eldercompanion.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

import java.net.URI;

/** Wires the S3-backed storage. Tests use {@link InMemoryFileStorage} instead. */
@Configuration
@Profile("!test")
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfig {

    private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);

    @Bean(destroyMethod = "close")
    public S3Client s3Client(StorageProperties props) {
        return S3Client.builder()
                .endpointOverride(URI.create(props.endpoint()))
                .region(Region.of(props.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(props.accessKey(), props.secretKey())))
                // Path-style URLs (host/bucket/key) work with every S3-compatible server.
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
    }

    @Bean
    public FileStorage fileStorage(S3Client s3Client, StorageProperties props) {
        S3FileStorage storage = new S3FileStorage(s3Client, props.bucket());
        try {
            storage.ensureBucket();
        } catch (StorageException e) {
            // Do not stop the whole API because storage is down; uploads retry on first use.
            log.warn("Storage server not reachable at startup ({}). Uploads will fail until it is.", props.endpoint());
        }
        return storage;
    }
}
