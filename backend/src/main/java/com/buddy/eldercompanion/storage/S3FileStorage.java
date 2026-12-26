package com.buddy.eldercompanion.storage;

import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.InputStream;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/** {@link FileStorage} on any S3-compatible server (SeaweedFS, Garage, Cloudflare R2, Supabase Storage, AWS S3). */
public class S3FileStorage implements FileStorage {

    private final S3Client s3;
    private final String bucket;
    private final AtomicBoolean bucketReady = new AtomicBoolean(false);

    public S3FileStorage(S3Client s3, String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    /** Creates the bucket if it does not exist yet. Safe to call repeatedly. */
    public void ensureBucket() {
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
        } catch (S3Exception e) {
            if (e.statusCode() != 404) {
                throw new StorageException("Could not check storage bucket " + bucket, e);
            }
            try {
                s3.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            } catch (BucketAlreadyOwnedByYouException ignored) {
                // Another instance created it first.
            } catch (SdkException createFailure) {
                throw new StorageException("Could not create storage bucket " + bucket, createFailure);
            }
        } catch (SdkException e) {
            throw new StorageException("Could not reach the storage server", e);
        }
        bucketReady.set(true);
    }

    @Override
    public void put(String key, InputStream data, long size, String contentType) {
        if (!bucketReady.get()) {
            ensureBucket();
        }
        try (data) {
            s3.putObject(PutObjectRequest.builder()
                            .bucket(bucket).key(key).contentType(contentType).contentLength(size).build(),
                    RequestBody.fromInputStream(data, size));
        } catch (SdkException | java.io.IOException e) {
            throw new StorageException("Could not store file", e);
        }
    }

    @Override
    public Optional<StoredFile> get(String key) {
        try {
            ResponseInputStream<GetObjectResponse> object =
                    s3.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
            GetObjectResponse meta = object.response();
            return Optional.of(new StoredFile(object, meta.contentType(), meta.contentLength()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (SdkException e) {
            throw new StorageException("Could not read file", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (SdkException e) {
            throw new StorageException("Could not delete file", e);
        }
    }
}
