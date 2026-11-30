package com.oas.server.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
public class SetupController {
  @io.swagger.v3.oas.annotations.media.Schema(name = "OrganizationSetupUpdate")
  public record Organization(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotBlank @Size(max = 250) String name,
      @NotNull Boolean demoDesignation) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "OrganizationSetupFinalize")
  public record Finalize(
      @NotNull @PositiveOrZero Long expectedVersion, @Size(max = 1000) String reason) {}

  private final SetupStatusService setup;

  public SetupController(SetupStatusService setup) {
    this.setup = setup;
  }

  @GetMapping("/api/v1/system/setup")
  public SetupStatusService.Status status(@AuthenticationPrincipal Jwt jwt) {
    return setup.status(UUID.fromString(jwt.getSubject()), credentialVersion(jwt));
  }

  @GetMapping("/api/v1/system/setup/readiness")
  public SetupStatusService.Readiness readiness(@AuthenticationPrincipal Jwt jwt) {
    return setup.readiness(UUID.fromString(jwt.getSubject()), credentialVersion(jwt));
  }

  @PatchMapping("/api/v1/system/setup/organization")
  public SetupStatusService.Status organization(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Organization body) {
    return setup.organization(
        UUID.fromString(jwt.getSubject()),
        credentialVersion(jwt),
        body.expectedVersion(),
        body.name(),
        body.demoDesignation());
  }

  @PostMapping("/api/v1/system/setup/finalize")
  public SetupStatusService.Status finalizeSetup(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Finalize body) {
    return setup.finalizeSetup(
        UUID.fromString(jwt.getSubject()),
        credentialVersion(jwt),
        body.expectedVersion(),
        body.reason());
  }

  private static int credentialVersion(Jwt jwt) {
    return ((Number) jwt.getClaims().get("credential_version")).intValue();
  }
}
