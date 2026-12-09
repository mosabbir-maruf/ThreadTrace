package com.threadtrace.adapters.storage.local;

import com.threadtrace.application.storage.DocumentStoragePort;
import com.threadtrace.config.ThreadTraceProperties;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!minio")
public class LocalDocumentStorageAdapter implements DocumentStoragePort {
    private static final DateTimeFormatter DATE_PATH =
            DateTimeFormatter.ofPattern("uuuu/MM/dd").withZone(ZoneOffset.UTC);

    private final Path root;
    private final long maxUploadBytes;
    private final Clock clock;

    @Autowired
    public LocalDocumentStorageAdapter(ThreadTraceProperties properties) {
        this(properties.storage().root(), properties.storage().maxUploadBytes(), Clock.systemUTC());
    }

    LocalDocumentStorageAdapter(Path root, long maxUploadBytes, Clock clock) {
        this.root = root.toAbsolutePath().normalize();
        this.maxUploadBytes = maxUploadBytes;
        this.clock = clock;
    }

    @Override
    public StoredDocument store(InputStream content, DocumentMetadata metadata) throws IOException {
        if (metadata.expectedSize() < 0 || metadata.expectedSize() > maxUploadBytes) {
            throw new IOException("Document size exceeds the configured limit");
        }
        Instant now = clock.instant();
        String storageKey = DATE_PATH.format(now) + "/" + UUID.randomUUID();
        Path destination = resolve(storageKey);
        Files.createDirectories(destination.getParent());
        Path temporary = Files.createTempFile(destination.getParent(), ".upload-", ".tmp");
        MessageDigest digest = sha256();
        long size = 0;
        try (InputStream input = content; OutputStream output = Files.newOutputStream(temporary)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                size += read;
                if (size > maxUploadBytes) {
                    throw new IOException("Document size exceeds the configured limit");
                }
                digest.update(buffer, 0, read);
                output.write(buffer, 0, read);
            }
            if (metadata.expectedSize() > 0 && size != metadata.expectedSize()) {
                throw new IOException("Document size does not match declared size");
            }
            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
                Files.move(temporary, destination);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        return new StoredDocument(
                storageKey,
                safeFilename(metadata.originalFilename()),
                metadata.contentType(),
                size,
                HexFormat.of().formatHex(digest.digest()),
                now);
    }

    @Override
    public InputStream open(String storageKey) throws IOException {
        return Files.newInputStream(resolve(storageKey));
    }

    private Path resolve(String storageKey) throws IOException {
        if (storageKey == null || storageKey.isBlank() || Path.of(storageKey).isAbsolute()) {
            throw new IOException("Invalid storage key");
        }
        Path resolved = root.resolve(storageKey).normalize();
        if (!resolved.startsWith(root)) {
            throw new IOException("Storage key escapes the document root");
        }
        return resolved;
    }

    private String safeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "document";
        }
        String name = Path.of(filename).getFileName().toString();
        return name.replaceAll("[\\p{Cntrl}]", "_");
    }

    private MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
