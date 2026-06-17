# Test Report

**Project:** superfans-api-gateway-rate-limiter  
**Command:** `mvn test`  
**JDK:** 17

## Unit test results

| Test class | Tests | What it checks |
|------------|-------|----------------|
| `RedisRateLimiterTest` | 7 | Allow/reject logic, boundary at 100, key format, blank userId, Redis null fallback, concurrent calls |
| `RateLimitFilterTest` | 4 | 429 response, rate limit headers, skip when anonymous, zero remaining at limit |
| `JwtServiceTest` | 2 | Token generation, invalid token rejection |

**Total:** 13 tests, 0 failures

All rate-limiting tests use Mockito — no live Redis needed for CI.

## Manual verification (local)

Tested against `http://localhost:8080` with Redis running via Docker.

| Scenario | Result |
|----------|--------|
| `POST /auth/token` with valid userId | 200, JWT returned |
| `GET /api/hello` with Bearer token | 200, `X-RateLimit-Remaining` decrements |
| 105 rapid requests (same user) | First 100 → 200, rest → 429 with `Retry-After` |
| Two different users | Separate counters (alice vs bob) |
| Request without token | 401/403 |
| Postman collection runner (105 iter) | Matches terminal behaviour after token setup |

Screenshots (if any) live in `postman/API Screenshots/`.

## How to reproduce

```bash
# unit tests
set JAVA_HOME=C:\Program Files\Java\jdk17.0.13_11
mvn test

# manual rate limit (PowerShell)
$auth = Invoke-RestMethod -Uri "http://localhost:8080/auth/token" -Method POST -ContentType "application/json" -Body '{"userId":"alice"}'
$headers = @{ Authorization = "Bearer $($auth.token)" }
1..105 | ForEach-Object {
    try {
        $r = Invoke-WebRequest -Uri "http://localhost:8080/api/hello" -Headers $headers -UseBasicParsing
        Write-Host "Request $_ : $($r.StatusCode) | Remaining: $($r.Headers['X-RateLimit-Remaining'])"
    } catch {
        Write-Host "Request $_ : $($_.Exception.Response.StatusCode.value__) | Retry-After: $($_.Exception.Response.Headers['Retry-After'])"
    }
}
```
