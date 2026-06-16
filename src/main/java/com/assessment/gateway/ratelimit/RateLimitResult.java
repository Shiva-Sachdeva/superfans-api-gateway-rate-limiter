package com.assessment.gateway.ratelimit;

public class RateLimitResult {

    private final boolean allowed;
    private final long currentCount;
    private final long limit;
    private final long retryAfterSeconds;

    private RateLimitResult(boolean allowed, long currentCount, long limit, long retryAfterSeconds) {
        this.allowed = allowed;
        this.currentCount = currentCount;
        this.limit = limit;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public static RateLimitResult allowed(long currentCount, long limit) {
        return new RateLimitResult(true, currentCount, limit, 0);
    }

    public static RateLimitResult rejected(long currentCount, long limit, long retryAfterSeconds) {
        return new RateLimitResult(false, currentCount, limit, retryAfterSeconds);
    }

    public boolean isAllowed() {
        return allowed;
    }

    public long getCurrentCount() {
        return currentCount;
    }

    public long getLimit() {
        return limit;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
