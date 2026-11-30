package com.oas.server.user;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SetupController {
  private final SetupStatusService setup;

  public SetupController(SetupStatusService setup) {
    this.setup = setup;
  }

  @GetMapping("/api/v1/system/setup")
  public SetupStatusService.Status status(@AuthenticationPrincipal Jwt jwt) {
    return setup.status(UUID.fromString(jwt.getSubject()));
  }
}
