package com.assessment.gateway.ratelimit;

import com.assessment.gateway.config.RateLimitProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

@Service
public class RedisRateLimiter implements RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimiter.class);
    private static final String KEY_PREFIX = "ratelimit:user:";

    private final StringRedisTemplate redisTemplate;
    private final RedisScript<Long> rateLimitScript;
    private final RateLimitProperties properties;

    public RedisRateLimiter(StringRedisTemplate redisTemplate,
                            RedisScript<Long> rateLimitScript,
                            RateLimitProperties properties) {
        this.redisTemplate = redisTemplate;
        this.rateLimitScript = rateLimitScript;
        this.properties = properties;
    }

    @Override
    public RateLimitResult tryConsume(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId is required for rate limiting");
        }

        String key = buildKey(userId);
        int windowSeconds = properties.getWindowSeconds();
        int maxRequests = properties.getMaxRequests();

        Long count = redisTemplate.execute(
                rateLimitScript,
                Collections.singletonList(key),
                String.valueOf(windowSeconds)
        );

        if (count == null) {
            log.warn("Redis returned null for key {}, allowing request to avoid blocking traffic", key);
            return RateLimitResult.allowed(0, maxRequests);
        }

        if (count <= maxRequests) {
            return RateLimitResult.allowed(count, maxRequests);
        }

        long retryAfter = resolveRetryAfterSeconds(key, windowSeconds);
        return RateLimitResult.rejected(count, maxRequests, retryAfter);
    }

    String buildKey(String userId) {
        long windowStart = Instant.now().getEpochSecond() / properties.getWindowSeconds();
        return KEY_PREFIX + userId + ":" + windowStart;
    }

    private long resolveRetryAfterSeconds(String key, int windowSeconds) {
        Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        if (ttl == null || ttl <= 0) {
            return windowSeconds;
        }
        return ttl;
    }
}
