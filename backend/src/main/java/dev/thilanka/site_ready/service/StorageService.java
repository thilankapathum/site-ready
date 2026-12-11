package dev.thilanka.site_ready.service;

import dev.thilanka.site_ready.config.AppProperties;
import io.minio.*;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class StorageService {

    private final MinioClient minioClient;
    private final AppProperties appProperties;

    @PostConstruct
    public void initBucket() {
        String bucket = appProperties.minio().bucket();
        try {
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
            if (!exists) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                log.info("Created MinIO bucket: {}", bucket);
            }
        } catch (Exception e) {
            log.error("Failed to initialize MinIO bucket: {}", e.getMessage());
        }
    }

    public void upload(String objectKey, byte[] data, String contentType) {
        String bucket = appProperties.minio().bucket();
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(objectKey)
                    .stream(new ByteArrayInputStream(data), data.length, -1)
                    .contentType(contentType)
                    .build());
        } catch (Exception e) {
            throw new RuntimeException("Failed to upload to MinIO: " + objectKey, e);
        }
    }

    public byte[] download(String objectKey) {
        String bucket = appProperties.minio().bucket();
        try (InputStream is = minioClient.getObject(
                GetObjectArgs.builder().bucket(bucket).object(objectKey).build())) {
            return is.readAllBytes();
        } catch (Exception e) {
            throw new RuntimeException("Failed to download from MinIO: " + objectKey, e);
        }
    }

    /**
     * Stream an object of known size to MinIO (MinIO does multipart itself for large objects).
     * A client that disconnects mid-upload can surface as a plain early EOF that the MinIO client
     * does not treat as an error, so the bytes actually read and the stored object's size are both
     * verified; on any mismatch the object is removed and the upload fails.
     */
    public void uploadStream(String objectKey, InputStream in, long size) {
        String bucket = appProperties.minio().bucket();
        long[] read = {0};
        InputStream counting = new FilterInputStream(in) {
            @Override public int read() throws IOException {
                int b = super.read();
                if (b >= 0) read[0]++;
                return b;
            }
            @Override public int read(byte[] buf, int off, int len) throws IOException {
                int n = super.read(buf, off, len);
                if (n > 0) read[0] += n;
                return n;
            }
        };
        long stored;
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(objectKey)
                    .stream(counting, size, -1)
                    .contentType("application/octet-stream")
                    .build());
            stored = read[0] == size
                    ? minioClient.statObject(StatObjectArgs.builder().bucket(bucket).object(objectKey).build()).size()
                    : -1;
        } catch (Exception e) {
            delete(objectKey);
            throw new RuntimeException("Failed to upload to MinIO: " + objectKey, e);
        }
        if (stored != size) {
            delete(objectKey);
            throw new IllegalStateException("Upload incomplete: received " + read[0] + " of " + size + " bytes");
        }
    }

    /** Open an object for streaming; the caller must close the stream. */
    public InputStream openStream(String objectKey) {
        String bucket = appProperties.minio().bucket();
        try {
            return minioClient.getObject(GetObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (Exception e) {
            throw new RuntimeException("Failed to open from MinIO: " + objectKey, e);
        }
    }

    public void delete(String objectKey) {
        String bucket = appProperties.minio().bucket();
        try {
            minioClient.removeObject(RemoveObjectArgs.builder()
                    .bucket(bucket).object(objectKey).build());
        } catch (Exception e) {
            log.warn("Failed to delete object {}: {}", objectKey, e.getMessage());
        }
    }

    /**
     * Build a deterministic storage key for a report version.
     * Pattern: reports/{reportId}/V{version}/{type}{extension}
     * Keyed by report id (not naming key) so a naming key freed up by a soft-deleted
     * report can be reused without colliding with the deleted report's stored files.
     */
    public String buildKey(UUID reportId, int version, String type, String extension) {
        return String.format("reports/%s/V%d/%s%s", reportId, version, type, extension);
    }
}
