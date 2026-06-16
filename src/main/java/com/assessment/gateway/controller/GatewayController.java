package com.assessment.gateway.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class GatewayController {

    @GetMapping("/hello")
    public ResponseEntity<Map<String, Object>> hello(Authentication authentication) {
        return ResponseEntity.ok(Map.of(
                "message", "Request passed through the gateway",
                "userId", authentication.getName(),
                "timestamp", Instant.now().toString()
        ));
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, String>> status() {
        return ResponseEntity.ok(Map.of("status", "UP"));
    }
}
