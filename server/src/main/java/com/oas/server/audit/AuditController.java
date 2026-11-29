package com.oas.server.audit;

import io.swagger.v3.oas.annotations.Operation;
import java.time.Instant;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/audit-events")
class AuditController {
  private final AuditReader audit;

  AuditController(AuditReader audit) {
    this.audit = audit;
  }

  @Operation(summary = "List administrative audit events with full affected-unit coverage")
  @GetMapping
  AuditReader.Page list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) UUID actorId,
      @RequestParam(required = false) String targetKind,
      @RequestParam(required = false) UUID targetId,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return audit.list(
        UUID.fromString(jwt.getSubject()),
        credentials(jwt),
        new AuditReader.Filter(actorId, targetKind, targetId, action, from, to),
        page,
        size);
  }

  @Operation(summary = "Read one audit event as Super User or HR with full scope and audit.read")
  @GetMapping("/{eventId}")
  AuditReader.Event detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID eventId) {
    return audit.detail(UUID.fromString(jwt.getSubject()), credentials(jwt), eventId);
  }

  private static int credentials(Jwt jwt) {
    return ((Number) jwt.getClaims().get("credential_version")).intValue();
  }
}
