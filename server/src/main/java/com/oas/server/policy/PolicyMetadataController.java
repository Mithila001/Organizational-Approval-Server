package com.oas.server.policy;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
public class PolicyMetadataController {
  public record Update(
      @NotNull @PositiveOrZero Long expectedPolicyRevision,
      @NotNull Map<String, ReasonPolicyService.Mode> operations,
      @Size(max = 1000) String reason) {}

  private final PolicyMetadataService policies;

  public PolicyMetadataController(PolicyMetadataService policies) {
    this.policies = policies;
  }

  @GetMapping("/api/v1/me/runtime-metadata")
  PolicyMetadataService.Metadata metadata(@AuthenticationPrincipal Jwt jwt) {
    return policies.metadata(UUID.fromString(jwt.getSubject()), credentialVersion(jwt));
  }

  @GetMapping("/api/v1/system/reason-policies")
  PolicyMetadataService.Policies policies(@AuthenticationPrincipal Jwt jwt) {
    return policies.policies(UUID.fromString(jwt.getSubject()), credentialVersion(jwt));
  }

  @PutMapping("/api/v1/system/reason-policies")
  PolicyMetadataService.Policies update(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Update body) {
    return policies.update(
        UUID.fromString(jwt.getSubject()),
        credentialVersion(jwt),
        body.expectedPolicyRevision(),
        body.operations(),
        body.reason());
  }

  private static int credentialVersion(Jwt jwt) {
    return ((Number) jwt.getClaims().get("credential_version")).intValue();
  }
}
