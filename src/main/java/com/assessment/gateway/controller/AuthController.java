package com.assessment.gateway.controller;

import com.assessment.gateway.security.JwtService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final JwtService jwtService;

    public AuthController(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    /**
     * Demo endpoint to mint a JWT for manual testing.
     * In a real setup this would sit behind your identity provider.
     */
    @PostMapping("/token")
    public ResponseEntity<Map<String, String>> createToken(@Valid @RequestBody TokenRequest request) {
        String token = jwtService.generateToken(request.userId());
        return ResponseEntity.ok(Map.of("token", token, "userId", request.userId()));
    }

    public record TokenRequest(@NotBlank String userId) {
    }
}
