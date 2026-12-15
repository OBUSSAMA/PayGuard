package dev.payguard.payments;

import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Fast "request in flight" lock using Redis SET NX EX.
 * It is only an optimisation: the UNIQUE constraint in PostgreSQL is the real guarantee.
 * acquire() returns TRUE (got it), FALSE (somebody else holds it) or null (Redis is down -> rely on the database).
 */
@Service
public class IdempotencyLock {
    private static final Logger log = LoggerFactory.getLogger(IdempotencyLock.class);
    private static final Duration TTL = Duration.ofHours(24);

    private final StringRedisTemplate redis;

    public IdempotencyLock(StringRedisTemplate redis) { this.redis = redis; }

    public Boolean acquire(UUID merchantId, String key) {
        try {
            return redis.opsForValue().setIfAbsent(name(merchantId, key), "1", TTL);
        } catch (Exception e) {
            log.warn("Redis unavailable: idempotency uses the database only ({})", e.getClass().getSimpleName());
            return null;
        }
    }

    public void release(UUID merchantId, String key) {
        try {
            redis.delete(name(merchantId, key));
        } catch (Exception ignored) {
            // best effort
        }
    }

    private static String name(UUID merchantId, String key) { return "idem:" + merchantId + ":" + key; }
}
