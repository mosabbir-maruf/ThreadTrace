package com.threadtrace.adapters.storage.minio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.threadtrace.application.storage.DocumentStoragePort.DocumentMetadata;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class MinioDocumentStorageAdapterTest {

    @Test
    void storesAndReadsObjectOverS3CompatibleHttpEndpoint() throws Exception {
        Map<String, byte[]> objects = new ConcurrentHashMap<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            if ("HEAD".equals(method)) {
                exchange.sendResponseHeaders(200, -1);
            } else if ("PUT".equals(method)) {
                objects.put(path, exchange.getRequestBody().readAllBytes());
                exchange.sendResponseHeaders(200, -1);
            } else if ("GET".equals(method)) {
                byte[] bytes = objects.get(path);
                if (bytes == null) {
                    exchange.sendResponseHeaders(404, -1);
                } else {
                    exchange.sendResponseHeaders(200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            }
            exchange.close();
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            URI endpoint = URI.create("http://127.0.0.1:" + port);
            MinioDocumentStorageAdapter adapter = new MinioDocumentStorageAdapter(
                    RestClient.builder().baseUrl(endpoint.toString()).build(),
                    endpoint,
                    "threadtrace-test",
                    "minioadmin",
                    "minioadmin",
                    "us-east-1",
                    1024 * 1024,
                    Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));

            byte[] payload = "certificate-pdf-bytes".getBytes(StandardCharsets.UTF_8);
            var stored = adapter.store(
                    new ByteArrayInputStream(payload),
                    new DocumentMetadata("grs.pdf", "application/pdf", payload.length));

            assertThat(stored.storageKey()).startsWith("2026/12/01/");
            assertThat(stored.size()).isEqualTo(payload.length);
            assertThat(stored.sha256()).hasSize(64);
            try (var in = adapter.open(stored.storageKey())) {
                assertThat(in.readAllBytes()).isEqualTo(payload);
            }
            assertThatThrownBy(() -> adapter.open("../escape"))
                    .isInstanceOf(IOException.class);
        } finally {
            server.stop(0);
        }
    }
}
