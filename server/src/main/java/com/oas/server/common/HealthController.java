package com.oas.server.common;

import java.util.Map;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
  private final HealthEndpoint health;

  public HealthController(HealthEndpoint health) {
    this.health = health;
  }

  @GetMapping("/api/v1/health")
  public ResponseEntity<Map<String, String>> health() {
    boolean up = "UP".equals(health.health().getStatus().getCode());
    return ResponseEntity.status(up ? 200 : 503)
        .cacheControl(CacheControl.noStore())
        .body(Map.of("status", up ? "UP" : "DOWN"));
  }
}
