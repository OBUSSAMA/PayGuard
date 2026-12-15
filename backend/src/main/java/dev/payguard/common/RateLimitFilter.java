package dev.payguard.common;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Fixed-window rate limiter per client IP: N requests per minute on /api/**.
 * Counters live in Redis (INCR + EXPIRE) so several app instances share them.
 * If Redis is down it falls back to an in-memory counter: the API never fails because of Redis.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class RateLimitFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final StringRedisTemplate redis;
    private final int limit;
    private final Counter limited;
    private final Map<String, AtomicInteger> local = new ConcurrentHashMap<>();

    public RateLimitFilter(StringRedisTemplate redis, MeterRegistry meters, @Value("${payguard.rate-limit.per-minute}") int limit) {
        this.redis = redis;
        this.limit = limit;
        this.limited = Counter.builder("payguard.rate_limit.rejected").register(meters);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest r) {
        return !r.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String key = "rl:" + clientIp(req) + ":" + (System.currentTimeMillis() / 60_000);
        long count;
        try {
            Long c = redis.opsForValue().increment(key);
            if (c != null && c == 1L) redis.expire(key, Duration.ofSeconds(70));
            count = c == null ? 0 : c;
        } catch (Exception e) { // Redis unavailable -> local fallback
            log.debug("Redis unavailable for rate limiting, using local counter");
            if (local.size() > 5000) local.clear();
            count = local.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
        }
        res.setHeader("X-RateLimit-Limit", String.valueOf(limit));
        if (count > limit) {
            limited.increment();
            res.setStatus(429);
            res.setHeader("Retry-After", "30");
            res.setContentType("application/json");
            res.getWriter().write("{\"status\":429,\"error\":\"Too Many Requests\",\"message\":\"Rate limit exceeded. Try again in a moment.\"}");
            return;
        }
        chain.doFilter(req, res);
    }

    private static String clientIp(HttpServletRequest r) {
        String xff = r.getHeader("X-Forwarded-For");
        return xff != null && !xff.isBlank() ? xff.split(",")[0].trim() : r.getRemoteAddr();
    }
}
