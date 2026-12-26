package com.buddy.eldercompanion.storage;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThatCode;

/** Runs the shared storage contract against a real S3 API (Adobe S3Mock in a container). */
class S3FileStorageIntegrationTest extends FileStorageContractTest {

    // Pinned by digest so the test does not change under us.
    private static final DockerImageName IMAGE = DockerImageName.parse(
            "adobe/s3mock@sha256:ab01a6946750f451ca215a47e91030695b260e4003b8a5a6201d25029b8fca92");

    private static final GenericContainer<?> S3 = new GenericContainer<>(IMAGE)
            .withExposedPorts(9090)
            .waitingFor(Wait.forListeningPort());

    private static S3FileStorage storage;

    @BeforeAll
    static void start() {
        S3.start();
        S3Client client = S3Client.builder()
                .endpointOverride(URI.create("http://" + S3.getHost() + ":" + S3.getMappedPort(9090)))
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
        storage = new S3FileStorage(client, "buddy-documents-test");
        storage.ensureBucket();
    }

    @Override
    FileStorage storage() {
        return storage;
    }

    @Test
    void creatingTheBucketTwiceIsHarmless() {
        assertThatCode(storage::ensureBucket).doesNotThrowAnyException();
    }
}
