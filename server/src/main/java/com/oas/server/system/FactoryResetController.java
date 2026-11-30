package com.oas.server.system;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
public class FactoryResetController {
  @io.swagger.v3.oas.annotations.media.Schema(name = "FactoryResetPrepare")
  public record Prepare(@NotBlank @Size(max = 128) String password) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "FactoryResetResumePrepare")
  public record ResumePrepare(
      @NotBlank @Size(max = 128) String password, @NotNull UUID operationId) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "FactoryResetConfirm")
  public record Confirm(
      @NotBlank @Size(min = 43, max = 43) String token,
      @NotBlank @Size(max = 300) String confirmation,
      @NotNull @PositiveOrZero Long expectedVersion,
      @Size(max = 1000) String reason) {}

  private final FactoryResetService resets;

  public FactoryResetController(FactoryResetService resets) {
    this.resets = resets;
  }

  @PostMapping("/api/v1/system/factory-reset/prepare")
  public FactoryResetService.Prepared prepare(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Prepare body) {
    return resets.prepare(actor(jwt), credential(jwt), jwt.getId(), body.password(), null);
  }

  @PostMapping("/api/v1/system/factory-reset")
  public FactoryResetService.Status reset(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Confirm body) {
    return confirm(jwt, body, false);
  }

  @GetMapping("/api/v1/system/factory-reset/status")
  public FactoryResetService.Status status(@AuthenticationPrincipal Jwt jwt) {
    return resets.status(actor(jwt), credential(jwt));
  }

  @PostMapping("/api/v1/system/factory-reset/resume-prepare")
  public FactoryResetService.Prepared resumePrepare(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ResumePrepare body) {
    return resets.prepare(
        actor(jwt), credential(jwt), jwt.getId(), body.password(), body.operationId());
  }

  @PostMapping("/api/v1/system/factory-reset/resume")
  public FactoryResetService.Status resume(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Confirm body) {
    return confirm(jwt, body, true);
  }

  private FactoryResetService.Status confirm(Jwt jwt, Confirm body, boolean resume) {
    return resets.reset(
        actor(jwt),
        credential(jwt),
        jwt.getId(),
        body.token(),
        body.confirmation(),
        body.expectedVersion(),
        body.reason(),
        resume);
  }

  private static UUID actor(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }

  private static int credential(Jwt jwt) {
    return ((Number) jwt.getClaims().get("credential_version")).intValue();
  }
}
