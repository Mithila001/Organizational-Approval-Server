package com.oas.server.common;

import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
  public record HealthStatus(
      @io.swagger.v3.oas.annotations.media.Schema(allowableValues = {"UP", "DOWN"})
          String status) {}

  private final HealthEndpoint health;

  public HealthController(HealthEndpoint health) {
    this.health = health;
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Ready")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "503",
      description = "Dependency unavailable",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(implementation = HealthStatus.class)))
  @GetMapping("/api/v1/health")
  public ResponseEntity<HealthStatus> health() {
    boolean up = "UP".equals(health.health().getStatus().getCode());
    return ResponseEntity.status(up ? 200 : 503)
        .cacheControl(CacheControl.noStore())
        .body(new HealthStatus(up ? "UP" : "DOWN"));
  }
}
