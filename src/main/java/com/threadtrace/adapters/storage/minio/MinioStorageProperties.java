package com.threadtrace.adapters.storage.minio;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("threadtrace.storage.minio")
public record MinioStorageProperties(
        String endpoint,
        String bucket,
        String accessKey,
        String secretKey,
        String region) {

    public MinioStorageProperties {
        endpoint = endpoint == null || endpoint.isBlank() ? "http://localhost:9000" : endpoint;
        bucket = bucket == null || bucket.isBlank() ? "threadtrace-documents" : bucket;
        accessKey = accessKey == null || accessKey.isBlank() ? "minioadmin" : accessKey;
        secretKey = secretKey == null || secretKey.isBlank() ? "minioadmin" : secretKey;
        region = region == null || region.isBlank() ? "us-east-1" : region;
    }
}
