package com.threadtrace.adapters.storage.local;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.threadtrace.application.storage.DocumentStoragePort.DocumentMetadata;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalDocumentStorageAdapterTest {
    @TempDir
    java.nio.file.Path root;

    @Test
    void storesContentWithHashAndRejectsTraversal() throws Exception {
        byte[] content = "certificate".getBytes(StandardCharsets.UTF_8);
        var adapter = new LocalDocumentStorageAdapter(
                root, 1024, Clock.fixed(Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC));

        var stored = adapter.store(
                new ByteArrayInputStream(content),
                new DocumentMetadata("../unsafe.pdf", "application/pdf", content.length));

        assertThat(stored.storageKey()).startsWith("2026/01/02/");
        assertThat(stored.originalFilename()).isEqualTo("unsafe.pdf");
        assertThat(stored.sha256()).hasSize(64);
        assertThat(adapter.open(stored.storageKey()).readAllBytes()).isEqualTo(content);
        assertThatThrownBy(() -> adapter.open("../../etc/passwd"))
                .isInstanceOf(java.io.IOException.class);
    }
}
