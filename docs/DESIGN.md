# Design notes — Superfans API Gateway Rate Limiter

## Problem

Build gateway-style middleware in Spring Boot that:

- Authenticates callers (JWT)
- Allows 100 requests/minute per user
- Stores counters in Redis
- Returns 429 when over limit
- Holds up under concurrent load

## Approach

### Filter chain ordering

Spring Security runs as a filter chain. Order matters:

1. `JwtAuthenticationFilter` — reads `Authorization: Bearer …`, validates signature/expiry, puts `userId` in `SecurityContext`
2. `RateLimitFilter` — only runs rate logic when there's an authenticated principal

Rate limiting sits **after** auth so we key on the real user, not IP (which breaks behind NAT and isn't tied to identity).

### Rate limiting algorithm

**Fixed window counter** in Redis:

- Key: `ratelimit:user:{userId}:{epochWindow}`
- On each request: atomic INCR via Lua, set TTL on first increment
- Allow if `count <= 100`, else 429

Why fixed window over sliding?

- Spec asks for "100/minute" — fixed window maps directly to that
- One round-trip per request (`EVAL` script)
- Sliding windows need more Redis ops or extra modules

Downside: a burst at the window boundary can allow 200 req in ~2 seconds (last second of window A + first second of window B). Acceptable for many APIs; document if reviewers ask.

### Thread safety

No `synchronized` in application code. Redis `INCR` is atomic. The Lua script ensures TTL is set exactly once per key even with thousands of parallel threads hitting the same user.

The concurrency unit test fires 50 threads against a mocked Redis template to confirm the limiter itself doesn't introduce local bottlenecks — actual correctness under load depends on Redis, which is the right place for it.

### Edge cases handled

| Case | Behaviour |
|------|-----------|
| Null/blank userId | `IllegalArgumentException` — shouldn't happen post-auth but guarded |
| Redis returns null | Fail-open (allow + warn). Ops choice — document in README |
| TTL missing on reject | Fall back to full window length for `Retry-After` |
| Unauthenticated request | Skip rate limit; Security rejects protected paths |
| Request #101 in window | 429 + JSON body + `Retry-After` + rate limit headers |

### Spring features used

- `@ConfigurationProperties` for limit and JWT settings
- `OncePerRequestFilter` for servlet filters (no double-count on forwards)
- `StringRedisTemplate` + `RedisScript` for typed Lua execution
- `@ExtendWith(MockitoExtension.class)` for isolated unit tests
- Stateless security (`SessionCreationPolicy.STATELESS`)

### JWT

JJWT 0.12.x with HMAC-SHA256. Secret from config/env. For the assessment we assume tokens come from an upstream IdP; `/auth/token` is a stub for manual curls.

Production would add: key rotation, issuer/audience checks, JWKS for asymmetric keys.

### What I'd add with more time

- Integration test with Testcontainers Redis
- Metrics (Micrometer counters for allowed/rejected)
- Optional fail-closed mode via config flag
- Bucket4j or Redis sliding window if product needs smoother limits
- Spring Cloud Gateway variant if this moves to reactive edge routing

## Diagram

```
┌─────────┐     Bearer JWT      ┌──────────────────────────────┐
│ Client  │ ──────────────────► │  Spring Boot Gateway         │
└─────────┘                     │                              │
                                │  1. JwtAuthenticationFilter │
                                │  2. RateLimitFilter          │
                                │  3. GatewayController        │
                                └──────────┬───────────────────┘
                                           │
                                           │ INCR + EXPIRE (Lua)
                                           ▼
                                    ┌─────────────┐
                                    │    Redis    │
                                    └─────────────┘
```

## Test coverage summary

| Test class | Focus |
|------------|-------|
| `RedisRateLimiterTest` | Allow/reject thresholds, key format, null Redis, concurrency |
| `RateLimitFilterTest` | 429 response, headers, skip when anonymous |
| `JwtServiceTest` | Token round-trip, tamper detection |

Run: `mvn test` — all Mockito-based, no external services.
