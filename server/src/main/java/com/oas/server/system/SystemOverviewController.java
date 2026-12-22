package com.oas.server.system;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
public class SystemOverviewController {
  private final SystemOverviewService overview;

  public SystemOverviewController(SystemOverviewService overview) {
    this.overview = overview;
  }

  @GetMapping("/api/v1/system/overview")
  public SystemOverviewService.Overview overview(@AuthenticationPrincipal Jwt jwt) {
    return overview.overview(
        UUID.fromString(jwt.getSubject()),
        ((Number) jwt.getClaims().get("credential_version")).intValue());
  }
}
