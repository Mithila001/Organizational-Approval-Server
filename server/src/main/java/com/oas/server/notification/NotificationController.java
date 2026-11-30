package com.oas.server.notification;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/me")
class NotificationController {
  record PreferenceUpdate(@NotNull Boolean inAppEnabled) {}

  private final NotificationService notifications;

  NotificationController(NotificationService notifications) {
    this.notifications = notifications;
  }

  @Operation(summary = "Read own in-app preference")
  @GetMapping("/notification-preferences")
  NotificationService.Preference preference(@AuthenticationPrincipal Jwt jwt) {
    return notifications.preference(user(jwt), credentials(jwt));
  }

  @Operation(summary = "Enable or disable future in-app messages")
  @PutMapping("/notification-preferences")
  NotificationService.Preference update(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PreferenceUpdate body) {
    return notifications.setPreference(user(jwt), credentials(jwt), body.inAppEnabled());
  }

  @Operation(summary = "List own in-app messages")
  @GetMapping("/notifications")
  NotificationService.Page list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) Boolean unread,
      @RequestParam(required = false) UUID workflowId,
      @RequestParam(required = false) String event,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "createdAt") String sort,
      @RequestParam(defaultValue = "DESC") com.oas.server.common.ListQuery.Direction direction,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return notifications.list(
        user(jwt),
        credentials(jwt),
        unread,
        workflowId,
        event,
        new com.oas.server.common.ListQuery(page, size, search, direction),
        sort);
  }

  @Operation(summary = "Mark an owned message read")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Message marked read")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @PostMapping("/notifications/{notificationId}/read")
  ResponseEntity<Void> read(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID notificationId) {
    notifications.read(user(jwt), credentials(jwt), notificationId);
    return ResponseEntity.noContent().build();
  }

  private static UUID user(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }

  private static int credentials(Jwt jwt) {
    return ((Number) jwt.getClaims().get("credential_version")).intValue();
  }
}
