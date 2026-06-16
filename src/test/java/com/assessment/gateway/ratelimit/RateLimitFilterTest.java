package com.assessment.gateway.ratelimit;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimitFilterTest {

    @Mock
    private RateLimiter rateLimiter;

    @Mock
    private FilterChain filterChain;

    private RateLimitFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        filter = new RateLimitFilter(rateLimiter);
        request = new MockHttpServletRequest("GET", "/api/hello");
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void skipsRateLimitForUnauthenticatedRequests() throws Exception {
        filter.doFilterInternal(request, response, filterChain);

        verify(rateLimiter, never()).tryConsume(anyString());
        verify(filterChain).doFilter(request, response);
    }

    private void authenticateAs(String userId) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userId, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    @Test
    void allowsAuthenticatedRequestUnderLimit() throws Exception {
        authenticateAs("user-1");
        when(rateLimiter.tryConsume("user-1"))
                .thenReturn(RateLimitResult.allowed(10, 100));

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getHeader("X-RateLimit-Limit")).isEqualTo("100");
        assertThat(response.getHeader("X-RateLimit-Remaining")).isEqualTo("90");
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void showsZeroRemainingWhenAtLimit() throws Exception {
        authenticateAs("user-1");
        when(rateLimiter.tryConsume("user-1"))
                .thenReturn(RateLimitResult.allowed(100, 100));

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getHeader("X-RateLimit-Remaining")).isEqualTo("0");
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void returns429WhenLimitExceeded() throws Exception {
        authenticateAs("user-1");
        when(rateLimiter.tryConsume("user-1"))
                .thenReturn(RateLimitResult.rejected(101, 100, 30));

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
        assertThat(response.getHeader("Retry-After")).isEqualTo("30");
        assertThat(response.getContentAsString()).contains("Too Many Requests");
        verify(filterChain, never()).doFilter(request, response);
    }
}
