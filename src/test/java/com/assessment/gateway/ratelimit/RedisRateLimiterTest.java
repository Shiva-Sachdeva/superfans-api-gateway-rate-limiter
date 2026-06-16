package com.assessment.gateway.ratelimit;

import com.assessment.gateway.config.RateLimitProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisRateLimiterTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private RedisScript<Long> rateLimitScript;

    private RateLimitProperties properties;
    private RedisRateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        properties.setMaxRequests(100);
        properties.setWindowSeconds(60);
        rateLimiter = new RedisRateLimiter(redisTemplate, rateLimitScript, properties);
    }

    @Test
    void allowsRequestWhenUnderLimit() {
        when(redisTemplate.execute(eq(rateLimitScript), anyList(), anyString())).thenReturn(42L);

        RateLimitResult result = rateLimiter.tryConsume("user-1");

        assertThat(result.isAllowed()).isTrue();
        assertThat(result.getCurrentCount()).isEqualTo(42);
        assertThat(result.getLimit()).isEqualTo(100);
    }

    @Test
    void allowsRequestAtExactly100() {
        when(redisTemplate.execute(eq(rateLimitScript), anyList(), anyString())).thenReturn(100L);

        RateLimitResult result = rateLimiter.tryConsume("user-1");

        assertThat(result.isAllowed()).isTrue();
        assertThat(result.getCurrentCount()).isEqualTo(100);
    }

    @Test
    void rejectsRequestWhenLimitExceeded() {
        when(redisTemplate.execute(eq(rateLimitScript), anyList(), anyString())).thenReturn(101L);
        when(redisTemplate.getExpire(anyString(), eq(TimeUnit.SECONDS))).thenReturn(25L);

        RateLimitResult result = rateLimiter.tryConsume("user-1");

        assertThat(result.isAllowed()).isFalse();
        assertThat(result.getCurrentCount()).isEqualTo(101);
        assertThat(result.getRetryAfterSeconds()).isEqualTo(25);
    }

    @Test
    void rejectsBlankUserId() {
        assertThatThrownBy(() -> rateLimiter.tryConsume("  "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("userId");
    }

    @Test
    void fallsBackToAllowWhenRedisReturnsNull() {
        when(redisTemplate.execute(eq(rateLimitScript), anyList(), anyString())).thenReturn(null);

        RateLimitResult result = rateLimiter.tryConsume("user-1");

        assertThat(result.isAllowed()).isTrue();
    }

    @Test
    void usesPerUserWindowedKey() {
        when(redisTemplate.execute(eq(rateLimitScript), anyList(), anyString())).thenReturn(1L);

        rateLimiter.tryConsume("alice");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> keyCaptor = ArgumentCaptor.forClass(List.class);
        verify(redisTemplate).execute(eq(rateLimitScript), keyCaptor.capture(), eq("60"));
        assertThat(keyCaptor.getValue().get(0)).startsWith("ratelimit:user:alice:");
    }

    @Test
    void handlesConcurrentRequestsWithoutLocalSynchronization() throws InterruptedException {
        AtomicInteger callCount = new AtomicInteger();
        when(redisTemplate.execute(eq(rateLimitScript), anyList(), anyString())).thenAnswer(invocation -> {
            callCount.incrementAndGet();
            return (long) callCount.get();
        });

        int threads = 50;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    rateLimiter.tryConsume("user-concurrent");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();
        done.await(5, TimeUnit.SECONDS);
        pool.shutdown();

        verify(redisTemplate, times(threads)).execute(eq(rateLimitScript), anyList(), anyString());
        assertThat(callCount.get()).isEqualTo(threads);
    }
}
