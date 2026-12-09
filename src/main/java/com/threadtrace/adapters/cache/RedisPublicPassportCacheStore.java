package com.threadtrace.adapters.cache;

import com.threadtrace.application.passport.PublicPassportCacheStore;
import java.time.Duration;
import java.util.Optional;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.stereotype.Component;

@Component
public class RedisPublicPassportCacheStore implements PublicPassportCacheStore {
    private final StringRedisTemplate redis;

    public RedisPublicPassportCacheStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Optional<String> get(String key) {
        return Optional.ofNullable(redis.opsForValue().get(key));
    }

    @Override
    public void putVersionAndCurrent(
            String versionKey,
            String snapshotJson,
            String pointerKey,
            String version,
            Duration ttl) {
        redis.execute(new SessionCallback<>() {
            @Override
            @SuppressWarnings("unchecked")
            public <K, V> Object execute(RedisOperations<K, V> operations) {
                RedisOperations<String, String> strings =
                        (RedisOperations<String, String>) (RedisOperations<?, ?>) operations;
                strings.multi();
                strings.opsForValue().set(versionKey, snapshotJson, ttl);
                strings.opsForValue().set(pointerKey, version, ttl);
                return strings.exec();
            }
        });
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        redis.opsForValue().set(key, value, ttl);
    }

    @Override
    public void evict(String key) {
        redis.delete(key);
    }
}
