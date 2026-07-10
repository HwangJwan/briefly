package com.briefly.storage;

import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.util.Optional;

@Service
public class StorageService {

    private final S3Client s3;
    private final S3Presigner presigner;
    private final StorageProperties properties;

    public StorageService(S3Client s3, S3Presigner presigner, StorageProperties properties) {
        this.s3 = s3;
        this.presigner = presigner;
        this.properties = properties;
    }

    /**
     * Presigned PUT URL. 서명에 Content-Length가 들어가지 않으므로
     * <strong>이 URL만으로는 업로드 크기를 강제할 수 없다.</strong> 실제 크기는
     * 업로드 후 {@link #head(String)}로 확인한다.
     */
    public String presignUpload(String storageKey, String contentType) {
        PutObjectRequest put = PutObjectRequest.builder()
                .bucket(properties.bucket())
                .key(storageKey)
                .contentType(contentType)
                .build();

        return presigner.presignPutObject(PutObjectPresignRequest.builder()
                        .signatureDuration(properties.presignTtl())
                        .putObjectRequest(put)
                        .build())
                .url()
                .toString();
    }

    public Optional<StoredObject> head(String storageKey) {
        try {
            HeadObjectResponse response = s3.headObject(HeadObjectRequest.builder()
                    .bucket(properties.bucket())
                    .key(storageKey)
                    .build());
            return Optional.of(new StoredObject(response.contentLength(), response.contentType()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    /** 업로드 상한이 20MB라 통째로 읽는다. */
    public byte[] read(String storageKey) {
        return s3.getObjectAsBytes(GetObjectRequest.builder()
                .bucket(properties.bucket())
                .key(storageKey)
                .build()).asByteArray();
    }

    public void delete(String storageKey) {
        s3.deleteObject(DeleteObjectRequest.builder()
                .bucket(properties.bucket())
                .key(storageKey)
                .build());
    }

    public record StoredObject(long sizeBytes, String contentType) {
    }
}
