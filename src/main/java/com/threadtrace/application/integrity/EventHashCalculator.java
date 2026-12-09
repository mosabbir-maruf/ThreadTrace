package com.threadtrace.application.integrity;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;

public final class EventHashCalculator {
    private static final byte[] DOMAIN = "THREADTRACE-LOT-EVENT-v1".getBytes(StandardCharsets.UTF_8);
    private static final byte[] ZERO_HASH = new byte[32];

    public byte[] hash(
            UUID lotId,
            long sequence,
            UUID eventId,
            String eventType,
            Instant occurredAt,
            String canonicalPayload,
            byte[] previousHash) {
        MessageDigest digest = sha256();
        part(digest, DOMAIN);
        part(digest, uuidBytes(lotId));
        part(digest, ByteBuffer.allocate(Long.BYTES).putLong(sequence).array());
        part(digest, uuidBytes(eventId));
        part(digest, eventType.getBytes(StandardCharsets.UTF_8));
        part(
                digest,
                occurredAt
                        .truncatedTo(ChronoUnit.MICROS)
                        .toString()
                        .getBytes(StandardCharsets.UTF_8));
        part(digest, canonicalPayload.getBytes(StandardCharsets.UTF_8));
        digest.update(previousHash == null ? ZERO_HASH : previousHash);
        return digest.digest();
    }

    public String upstreamRoot(java.util.Map<UUID, byte[]> latestHashes) {
        MessageDigest digest = sha256();
        digest.update("THREADTRACE-UPSTREAM-ROOT-v1".getBytes(StandardCharsets.UTF_8));
        latestHashes.entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey())
                .forEach(entry -> {
                    digest.update(uuidBytes(entry.getKey()));
                    digest.update(entry.getValue());
                });
        return HexFormat.of().formatHex(digest.digest());
    }

    private void part(MessageDigest digest, byte[] value) {
        digest.update(value);
        digest.update((byte) 0);
    }

    private byte[] uuidBytes(UUID value) {
        return ByteBuffer.allocate(16)
                .putLong(value.getMostSignificantBits())
                .putLong(value.getLeastSignificantBits())
                .array();
    }

    private MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
