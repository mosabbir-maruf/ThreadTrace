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
    private final Cache<String, String> l1;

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
    }

    @Override
    public PublicPassportEnvelope read(String passportCode, Integer requestedVersion) {
        int version = requestedVersion == null ? currentVersion(passportCode) : requestedVersion;
        String key = versionKey(passportCode, version);
        String json = l1.getIfPresent(key);
        if (json == null) {
            json = redisValue(key).orElse(null);
            if (json != null) l1.put(key, json);
        }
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
            if (requestedVersion == null) putBestEffort(pointerKey(passportCode), Integer.toString(version));
            l1.put(key, json);
        }
        PublicPassportSnapshot filtered = filterExpired(read(json));
        return new PublicPassportEnvelope(filtered, etag(filtered), requestedVersion != null);
    }

    @Override
    public void publish(BuiltPassport passport) {
        String code = passport.source().passportCode();
        int version = passport.source().version();
        String json = write(passport.publicSnapshot());
        String versionKey = versionKey(code, version);
        String pointerKey = pointerKey(code);
        redis.putVersionAndCurrent(versionKey, json, pointerKey, Integer.toString(version), redisTtl);
        l1.put(versionKey, json);
        l1.put(pointerKey, Integer.toString(version));
    }

    @Override
    public void evict(String passportCode) {
        String pointer = pointerKey(passportCode);
        String current = l1.getIfPresent(pointer);
        if (current == null) {
            current = redisValue(pointer).orElse(null);
        }
        l1.invalidate(pointer);
        redis.evict(pointer);
        if (current != null) {
            String key = versionKey(passportCode, Integer.parseInt(current));
            l1.invalidate(key);
            redis.evict(key);
        }
    }

    private int currentVersion(String code) {
        String pointer = pointerKey(code);
        String value = l1.getIfPresent(pointer);
        if (value == null) {
            value = redisValue(pointer).orElse(null);
            if (value != null) l1.put(pointer, value);
        }
        if (value != null) return Integer.parseInt(value);
        try {
            var projection = repository.publicProjection(code, null)
                    .orElseThrow(() -> new ResourceNotFoundException("Passport was not found"));
            value = Integer.toString(projection.version());
            l1.put(pointer, value);
            l1.put(versionKey(code, projection.version()), projection.snapshotJson());
            putBestEffort(pointer, value);
            putBestEffort(versionKey(code, projection.version()), projection.snapshotJson());
            return projection.version();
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

    private PublicPassportSnapshot filterExpired(PublicPassportSnapshot snapshot) {
        List<VerifiedClaim> currentClaims = snapshot.claims().stream()
                .filter(claim -> !clock.instant().isAfter(claim.validUntil()))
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

    private String etag(PublicPassportSnapshot snapshot) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(write(snapshot).getBytes(StandardCharsets.UTF_8));
            return "\"" + HexFormat.of().formatHex(digest) + "\"";
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
