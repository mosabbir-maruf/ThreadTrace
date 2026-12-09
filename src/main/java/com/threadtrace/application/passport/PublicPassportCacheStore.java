package com.threadtrace.application.passport;

import java.time.Duration;
import java.util.Optional;

public interface PublicPassportCacheStore {
    Optional<String> get(String key);

    void putVersionAndCurrent(
            String versionKey, String snapshotJson, String pointerKey, String version, Duration ttl);

    void put(String key, String value, Duration ttl);

    void evict(String key);
}
