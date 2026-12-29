package com.campus.animal.support.media;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import java.io.ByteArrayInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class MediaObjectStore {
    private final MinioClient client;
    private final String bucket;
    private volatile boolean bucketReady;

    MediaObjectStore(@Value("${media.endpoint}") String endpoint,
            @Value("${media.access-key}") String accessKey,
            @Value("${media.secret-key}") String secretKey,
            @Value("${media.bucket}") String bucket) {
        this.client = MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build();
        this.bucket = bucket;
    }

    void put(String key, ImageSanitizer.SanitizedImage image) {
        try {
            ensureBucket();
            client.putObject(PutObjectArgs.builder().bucket(bucket).object(key)
                    .stream(new ByteArrayInputStream(image.bytes()), (long) image.bytes().length, -1L)
                    .contentType(image.mimeType()).build());
        } catch (Exception ex) {
            throw new IllegalStateException("Could not save media object", ex);
        }
    }

    byte[] get(String key) {
        try (var object = client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build())) {
            return object.readAllBytes();
        } catch (Exception ex) {
            throw new IllegalStateException("Could not read media object", ex);
        }
    }

    void remove(String key) {
        try {
            client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
        } catch (Exception ex) {
            throw new IllegalStateException("Could not remove media object", ex);
        }
    }

    private synchronized void ensureBucket() throws Exception {
        if (bucketReady) return;
        if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
            client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }
        bucketReady = true;
    }
}

