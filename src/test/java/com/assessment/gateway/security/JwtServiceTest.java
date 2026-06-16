package com.assessment.gateway.security;

import com.assessment.gateway.config.JwtProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        JwtProperties props = new JwtProperties();
        props.setSecret("test-secret-key-that-is-long-enough-for-hmac-sha256");
        props.setExpirationMs(60_000);
        jwtService = new JwtService(props);
    }

    @Test
    void generatesAndValidatesToken() {
        String token = jwtService.generateToken("user-42");

        assertThat(jwtService.isTokenValid(token)).isTrue();
        assertThat(jwtService.extractUserId(token)).isEqualTo("user-42");
    }

    @Test
    void rejectsTamperedToken() {
        assertThat(jwtService.isTokenValid("not-a-real-jwt")).isFalse();
    }
}
