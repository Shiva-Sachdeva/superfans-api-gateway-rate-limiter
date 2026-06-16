package com.assessment.gateway.ratelimit;

public interface RateLimiter {

    RateLimitResult tryConsume(String userId);
}
