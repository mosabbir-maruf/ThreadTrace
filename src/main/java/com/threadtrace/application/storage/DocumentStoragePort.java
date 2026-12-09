package com.threadtrace.application.storage;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;

public interface DocumentStoragePort {
    StoredDocument store(InputStream content, DocumentMetadata metadata) throws IOException;

    InputStream open(String storageKey) throws IOException;

    record DocumentMetadata(String originalFilename, String contentType, long expectedSize) {}

    record StoredDocument(
            String storageKey,
            String originalFilename,
            String contentType,
            long size,
            String sha256,
            Instant storedAt) {}
}
