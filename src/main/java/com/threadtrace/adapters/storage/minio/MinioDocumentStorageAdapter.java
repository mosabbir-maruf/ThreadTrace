package com.threadtrace.adapters.storage.minio;

import com.threadtrace.application.storage.DocumentStoragePort;
import com.threadtrace.config.ThreadTraceProperties;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * S3-compatible MinIO adapter enabled exclusively under the {@code minio} Spring profile.
 * Uses Spring {@link RestClient} and AWS SigV4 HMAC-SHA256 signing without adding Jackson 2 SDK dependencies.
 */
@Component
@Profile("minio")
public class MinioDocumentStorageAdapter implements DocumentStoragePort {
    private static final DateTimeFormatter DATE_PATH =
            DateTimeFormatter.ofPattern("uuuu/MM/dd").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter AMZ_DATE =
            DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter AMZ_DAY =
            DateTimeFormatter.ofPattern("uuuuMMdd").withZone(ZoneOffset.UTC);

    private final RestClient client;
    private final URI endpoint;
    private final String bucket;
    private final String accessKey;
    private final String secretKey;
    private final String region;
    private final long maxUploadBytes;
    private final Clock clock;

    @Autowired
    public MinioDocumentStorageAdapter(
            MinioStorageProperties minio, ThreadTraceProperties properties) {
        this(
                RestClient.builder().baseUrl(minio.endpoint()).build(),
                URI.create(minio.endpoint()),
                minio.bucket(),
                minio.accessKey(),
                minio.secretKey(),
                minio.region(),
                properties.storage().maxUploadBytes(),
                Clock.systemUTC());
    }

    MinioDocumentStorageAdapter(
            RestClient client,
            URI endpoint,
            String bucket,
            String accessKey,
            String secretKey,
            String region,
            long maxUploadBytes,
            Clock clock) {
        this.client = client;
        this.endpoint = endpoint;
        this.bucket = bucket;
        this.accessKey = accessKey;
        this.secretKey = secretKey;
        this.region = region;
        this.maxUploadBytes = maxUploadBytes;
        this.clock = clock;
    }

    @Override
    public StoredDocument store(InputStream content, DocumentMetadata metadata) throws IOException {
        if (metadata.expectedSize() < 0 || metadata.expectedSize() > maxUploadBytes) {
            throw new IOException("Document size exceeds the configured limit");
        }
        byte[] payload = readBounded(content);
        if (metadata.expectedSize() > 0 && payload.length != metadata.expectedSize()) {
            throw new IOException("Document size does not match declared size");
        }
        Instant now = clock.instant();
        String storageKey = DATE_PATH.format(now) + "/" + UUID.randomUUID();
        String payloadHash = sha256Hex(payload);
        String objectUri = "/" + bucket + "/" + storageKey;
        ensureBucketExists(now);

        String amzDate = AMZ_DATE.format(now);
        String auth = authorizationHeader("PUT", objectUri, payloadHash, amzDate);
        String contentType = metadata.contentType() == null || metadata.contentType().isBlank()
                ? MediaType.APPLICATION_OCTET_STREAM_VALUE
                : metadata.contentType();

        client.put()
                .uri(objectUri)
                .header("Host", hostHeader())
                .header("x-amz-date", amzDate)
                .header("x-amz-content-sha256", payloadHash)
                .header("Authorization", auth)
                .contentType(MediaType.parseMediaType(contentType))
                .body(payload)
                .retrieve()
                .toBodilessEntity();

        return new StoredDocument(
                storageKey,
                safeFilename(metadata.originalFilename()),
                contentType,
                payload.length,
                payloadHash,
                now);
    }

    @Override
    public InputStream open(String storageKey) throws IOException {
        if (storageKey == null || storageKey.isBlank() || storageKey.contains("..")) {
            throw new IOException("Invalid storage key");
        }
        Instant now = clock.instant();
        String objectUri = "/" + bucket + "/" + storageKey;
        String payloadHash = sha256Hex(new byte[0]);
        String amzDate = AMZ_DATE.format(now);
        String auth = authorizationHeader("GET", objectUri, payloadHash, amzDate);

        ResponseEntity<byte[]> response = client.get()
                .uri(objectUri)
                .header("Host", hostHeader())
                .header("x-amz-date", amzDate)
                .header("x-amz-content-sha256", payloadHash)
                .header("Authorization", auth)
                .retrieve()
                .toEntity(byte[].class);
        byte[] body = response.getBody();
        return new ByteArrayInputStream(body == null ? new byte[0] : body);
    }

    private void ensureBucketExists(Instant now) {
        String bucketUri = "/" + bucket;
        String emptyHash = sha256Hex(new byte[0]);
        String amzDate = AMZ_DATE.format(now);
        try {
            client.head()
                    .uri(bucketUri)
                    .header("Host", hostHeader())
                    .header("x-amz-date", amzDate)
                    .header("x-amz-content-sha256", emptyHash)
                    .header("Authorization", authorizationHeader("HEAD", bucketUri, emptyHash, amzDate))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException ignored) {
            client.put()
                    .uri(bucketUri)
                    .header("Host", hostHeader())
                    .header("x-amz-date", amzDate)
                    .header("x-amz-content-sha256", emptyHash)
                    .header("Authorization", authorizationHeader("PUT", bucketUri, emptyHash, amzDate))
                    .retrieve()
                    .toBodilessEntity();
        }
    }

    private String authorizationHeader(
            String method, String canonicalUri, String payloadHash, String amzDate) {
        String day = AMZ_DAY.format(clock.instant());
        String canonicalHeaders = "host:" + hostHeader() + "\n"
                + "x-amz-content-sha256:" + payloadHash + "\n"
                + "x-amz-date:" + amzDate + "\n";
        String signedHeaders = "host;x-amz-content-sha256;x-amz-date";
        String canonicalRequest = method + "\n" + canonicalUri + "\n\n" + canonicalHeaders + "\n"
                + signedHeaders + "\n" + payloadHash;
        String credentialScope = day + "/" + region + "/s3/aws4_request";
        String stringToSign = "AWS4-HMAC-SHA256\n" + amzDate + "\n" + credentialScope + "\n"
                + sha256Hex(canonicalRequest.getBytes(StandardCharsets.UTF_8));
        byte[] kDate = hmacSha256(("AWS4" + secretKey).getBytes(StandardCharsets.UTF_8), day);
        byte[] kRegion = hmacSha256(kDate, region);
        byte[] kService = hmacSha256(kRegion, "s3");
        byte[] kSigning = hmacSha256(kService, "aws4_request");
        String signature = HexFormat.of().formatHex(hmacSha256(kSigning, stringToSign));
        return "AWS4-HMAC-SHA256 Credential=" + accessKey + "/" + credentialScope
                + ", SignedHeaders=" + signedHeaders + ", Signature=" + signature;
    }

    private String hostHeader() {
        int port = endpoint.getPort();
        return port > 0 ? endpoint.getHost() + ":" + port : endpoint.getHost();
    }

    private byte[] readBounded(InputStream content) throws IOException {
        try (InputStream in = content) {
            byte[] data = in.readNBytes((int) Math.min(maxUploadBytes + 1, Integer.MAX_VALUE));
            if (data.length > maxUploadBytes) {
                throw new IOException("Document size exceeds the configured limit");
            }
            return data;
        }
    }

    private String safeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "document";
        }
        return Path.of(filename).getFileName().toString().replaceAll("[\\p{Cntrl}]", "_");
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static byte[] hmacSha256(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
