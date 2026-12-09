package com.threadtrace.adapters.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.threadtrace.application.error.ResourceNotFoundException;
import com.threadtrace.application.passport.PassportModels.*;
import com.threadtrace.application.passport.PassportRepository;
import com.threadtrace.application.passport.PublicPassportCacheReader;
import com.threadtrace.application.passport.PublicPassportCacheStore;
import com.threadtrace.application.passport.PublicPassportCacheWriter;
import com.threadtrace.application.passport.PublicPassportUnavailableException;
import com.threadtrace.config.ThreadTraceProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class CachingPassportProxy implements PublicPassportCacheReader, PublicPassportCacheWriter {
    private static final String PREFIX = "passport:public:";
    private final PassportRepository repository;
    private final PublicPassportCacheStore redis;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final Duration redisTtl;
    private final Cache<String, CachedProjection> l1;
    private final Cache<String, Integer> currentVersions;

    @Autowired
    public CachingPassportProxy(
            PassportRepository repository,
            PublicPassportCacheStore redis,
            ObjectMapper mapper,
            ThreadTraceProperties properties) {
        this(repository, redis, mapper, Clock.systemUTC(), properties.cache().publicTtl(), properties.cache().l1Ttl());
    }

    CachingPassportProxy(
            PassportRepository repository,
            PublicPassportCacheStore redis,
            ObjectMapper mapper,
            Clock clock,
            Duration redisTtl,
            Duration l1Ttl) {
        this.repository = repository;
        this.redis = redis;
        this.mapper = mapper;
        this.clock = clock;
        this.redisTtl = redisTtl;
        this.l1 = Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(l1Ttl).build();
        this.currentVersions = Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(l1Ttl).build();
    }

    @Override
    public PublicPassportEnvelope read(String passportCode, Integer requestedVersion) {
        int version = requestedVersion == null ? currentVersion(passportCode) : requestedVersion;
        String key = versionKey(passportCode, version);
        Instant now = clock.instant();
        CachedProjection cached = l1.getIfPresent(key);
        if (cached != null) {
            CachedProjection effective = revalidateExpiry(key, cached, now);
            return new PublicPassportEnvelope(effective.snapshot(), effective.etag(), requestedVersion != null);
        }

        String json = redisValue(key).orElse(null);
        if (json == null) {
            PassportRepository.PublicProjection projection;
            try {
                projection = repository.publicProjection(passportCode, version)
                        .orElseThrow(() -> new ResourceNotFoundException("Passport was not found"));
            } catch (ResourceNotFoundException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                throw new PublicPassportUnavailableException(
                        "Public passport is temporarily unavailable", exception);
            }
            json = projection.snapshotJson();
            putBestEffort(key, json);
            if (requestedVersion == null) {
                putBestEffort(pointerKey(passportCode), Integer.toString(version));
                currentVersions.put(passportCode, version);
            }
        }
        CachedProjection loaded = toProjection(filterExpired(read(json), now));
        l1.put(key, loaded);
        return new PublicPassportEnvelope(loaded.snapshot(), loaded.etag(), requestedVersion != null);
    }

    @Override
    public void publish(BuiltPassport passport) {
        String code = passport.source().passportCode();
        int version = passport.source().version();
        PublicPassportSnapshot snapshot = passport.publicSnapshot();
        String json = write(snapshot);
        String versionKey = versionKey(code, version);
        String pointerKey = pointerKey(code);
        redis.putVersionAndCurrent(versionKey, json, pointerKey, Integer.toString(version), redisTtl);
        l1.put(versionKey, toProjection(snapshot, json));
        currentVersions.put(code, version);
    }

    private int currentVersion(String code) {
        Integer cached = currentVersions.getIfPresent(code);
        if (cached != null) {
            return cached;
        }
        String pointer = pointerKey(code);
        String value = redisValue(pointer).orElse(null);
        if (value != null) {
            int version = Integer.parseInt(value);
            currentVersions.put(code, version);
            return version;
        }
        try {
            var projection = repository.publicProjection(code, null)
                    .orElseThrow(() -> new ResourceNotFoundException("Passport was not found"));
            int version = projection.version();
            currentVersions.put(code, version);
            l1.put(versionKey(code, version), toProjection(filterExpired(read(projection.snapshotJson()), clock.instant())));
            putBestEffort(pointer, Integer.toString(version));
            putBestEffort(versionKey(code, version), projection.snapshotJson());
            return version;
        } catch (ResourceNotFoundException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new PublicPassportUnavailableException(
                    "Public passport is temporarily unavailable", exception);
        }
    }

    private Optional<String> redisValue(String key) {
        try {
            return redis.get(key);
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
    }

    private void putBestEffort(String key, String value) {
        try {
            redis.put(key, value, redisTtl);
        } catch (RuntimeException ignored) {
            // L1 and the durable projection still serve the request.
        }
    }

    private CachedProjection revalidateExpiry(String key, CachedProjection cached, Instant now) {
        boolean anyExpired = cached.snapshot().claims().stream().anyMatch(claim -> now.isAfter(claim.validUntil()));
        if (!anyExpired) {
            return cached;
        }
        CachedProjection updated = toProjection(filterExpired(cached.snapshot(), now));
        l1.put(key, updated);
        return updated;
    }

    private PublicPassportSnapshot filterExpired(PublicPassportSnapshot snapshot, Instant now) {
        boolean anyExpired = snapshot.claims().stream().anyMatch(claim -> now.isAfter(claim.validUntil()));
        if (!anyExpired) {
            return snapshot;
        }
        List<VerifiedClaim> currentClaims = snapshot.claims().stream()
                .filter(claim -> !now.isAfter(claim.validUntil()))
                .toList();
        return new PublicPassportSnapshot(
                snapshot.passportCode(),
                snapshot.version(),
                snapshot.styleCode(),
                snapshot.shipmentId(),
                snapshot.generatedAt(),
                snapshot.availableVersions(),
                snapshot.fibreComposition(),
                snapshot.journey(),
                currentClaims,
                snapshot.footprintPerPiece(),
                snapshot.careAndRepair(),
                snapshot.endOfLife(),
                snapshot.extensions(),
                snapshot.integrity());
    }

    private CachedProjection toProjection(PublicPassportSnapshot snapshot) {
        return toProjection(snapshot, write(snapshot));
    }

    private CachedProjection toProjection(PublicPassportSnapshot snapshot, String json) {
        return new CachedProjection(snapshot, sha256Etag(json));
    }

    private String versionKey(String code, int version) {
        return PREFIX + code + ":v:" + version;
    }

    private String pointerKey(String code) {
        return PREFIX + code + ":current";
    }

    private PublicPassportSnapshot read(String json) {
        try {
            return mapper.readValue(json, PublicPassportSnapshot.class);
        } catch (Exception exception) {
            throw new IllegalStateException("Invalid cached passport", exception);
        }
    }

    private String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to cache passport", exception);
        }
    }

    private String sha256Etag(String json) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(json.getBytes(StandardCharsets.UTF_8));
            return "\"" + HexFormat.of().formatHex(digest) + "\"";
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private record CachedProjection(PublicPassportSnapshot snapshot, String etag) {}
}
