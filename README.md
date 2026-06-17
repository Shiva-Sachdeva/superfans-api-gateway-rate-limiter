# Superfans API Gateway Rate Limiter

Spring Boot gateway middleware for the L2 Java assessment — JWT auth first, then Redis-backed rate limiting at **100 requests per minute per user**. Over-limit calls get **HTTP 429** with a `Retry-After` header.

## What you need

- **JDK 17+** (tested with 17)
- **Maven 3.8+**
- **Redis** (local via Docker is fine)
- **Docker Desktop should be running and system is connected to internet to pull Redis from docker**

## Quick start

### 1. Start Redis

```bash
docker compose up -d
```

Or point at an existing instance with `REDIS_HOST` / `REDIS_PORT`.

### 2. Run the app

```bash
set JAVA_HOME=C:\Program Files\Java\jdk17.0.13_11
mvn spring-boot:run
```

On Linux/macOS:

```bash
export JAVA_HOME=/path/to/jdk-17
mvn spring-boot:run
```

App listens on **http://localhost:8080**.

### 3. Get a JWT (demo only)

```bash
curl -X POST http://localhost:8080/auth/token ^
  -H "Content-Type: application/json" ^
  -d "{\"userId\":\"alice\"}"
```

Copy the `token` from the response.

### 4. Hit a protected route

```bash
curl http://localhost:8080/api/hello ^
  -H "Authorization: Bearer <your-token>"
```

Response headers include:

- `X-RateLimit-Limit: 100`
- `X-RateLimit-Remaining: 99` (counts down as you send requests)

After 100 calls in the same minute you'll get **429** with `Retry-After`.

## How it's put together

```
Client
  │
  ▼
JwtAuthenticationFilter   ← validates Bearer token, sets SecurityContext
  │
  ▼
RateLimitFilter           ← checks/increments Redis counter per user
  │
  ▼
Controller                ← sample /api/* routes behind the gateway
```

Rate limit keys look like `ratelimit:user:{userId}:{windowBucket}`. The bucket is the current minute (configurable window in `application.yml`). Counters live in Redis with a TTL matching the window.

The increment uses a **Lua script** so `INCR` and `EXPIRE` happen atomically on the first request in a window. That avoids race conditions when traffic spikes — Redis handles the concurrency, not synchronized blocks in the JVM.

## Configuration

| Property | Default | Notes |
|----------|---------|-------|
| `gateway.rate-limit.max-requests` | 100 | Per user, per window |
| `gateway.rate-limit.window-seconds` | 60 | Fixed window length |
| `spring.data.redis.host` | localhost | Override with env |
| `jwt.secret` | (dev default) | **Change in prod** via `JWT_SECRET` |

## Tests

Unit tests use Mockito — no Redis needed for CI:

```bash
mvn test
```

Covers: under/over limit, boundary at exactly 100, blank userId, Redis null fallback, concurrent calls, JWT mint/validate, 429 response shape.

See [docs/TEST-REPORT.md](docs/TEST-REPORT.md) for the latest run summary.

## Assumptions

- JWT tokens come from an upstream IdP in production. `/auth/token` is only there for local/manual testing.
- Rate limits are per authenticated user (JWT subject), not per IP.
- Fixed 60-second window — not a sliding window. Good enough for the spec; see `docs/DESIGN.md` for trade-offs.
- If Redis is unreachable the limiter fail-opens (allows traffic, logs a warning). Could flip to fail-closed via config if needed.

## Submission checklist

| PDF requirement | Where |
|-----------------|-------|
| 100 req/min per user | `RedisRateLimiter` + `application.yml` |
| Redis counters | Lua `INCR`/`EXPIRE` in `RedisConfig` |
| HTTP 429 | `RateLimitFilter` |
| JWT + Spring Security | `JwtAuthenticationFilter`, `SecurityConfig` |
| Mockito unit tests | `src/test/java/.../ratelimit/` |
| README | this file |
| Design docs | `docs/DESIGN.md` |
| Test report | `docs/TEST-REPORT.md` |
| Manual API testing | `postman/` collection |

## Project layout

```
src/main/java/com/assessment/gateway/
  config/          Security, Redis, typed properties
  security/        JWT filter + token helper
  ratelimit/       Redis limiter, servlet filter, result model
  controller/      Demo auth + API routes
docs/
  DESIGN.md        Longer write-up for submission
postman/
  Superfans-API-Gateway-Rate-Limiter.postman_collection.json
  API Screenshots/
```
