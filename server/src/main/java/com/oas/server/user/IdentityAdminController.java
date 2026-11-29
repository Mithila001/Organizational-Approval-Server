package com.oas.server.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1")
public class IdentityAdminController {
  public record NewUnit(@NotBlank @Size(max = 250) String name) {}

  public record UnitUpdate(@Size(max = 250) String name, Boolean active) {}

  public record NewRole(
      @NotBlank @Size(max = 100) String key, @NotBlank @Size(max = 250) String displayName) {}

  public record RoleUpdate(@Size(max = 250) String displayName, Boolean active) {}

  public record NewUser(
      @NotBlank @Size(max = 128) String username,
      @NotBlank @Size(max = 250) String displayName,
      @NotNull UUID unitId,
      @NotNull UUID roleId,
      @NotBlank @Size(min = 12, max = 128) String temporaryPassword) {}

  public record UserUpdate(
      @NotBlank @Size(max = 250) String displayName,
      @jakarta.validation.constraints.PositiveOrZero long expectedVersion) {}

  public record ChangeRole(
      @NotNull UUID roleId,
      @jakarta.validation.constraints.PositiveOrZero long expectedVersion,
      @NotBlank @Size(max = 1000) String reason) {}

  public record Transfer(
      @NotNull UUID unitId,
      @jakarta.validation.constraints.PositiveOrZero long expectedVersion,
      @NotBlank @Size(max = 1000) String reason) {}

  public record StatusChange(
      @jakarta.validation.constraints.PositiveOrZero long expectedVersion,
      @NotBlank @Size(max = 1000) String reason) {}

  public record PermissionSet(@NotNull @Size(max = 14) List<UUID> permissionIds) {}

  public record ScopeUpdate(@NotBlank String kind, @NotNull @Size(max = 1000) List<UUID> unitIds) {}

  public record Toggle(@jakarta.validation.constraints.NotNull Boolean enabled) {}

  record PermissionSummary(UUID id, String key, boolean individualGrantable) {}

  record HrScopeView(String kind, List<UUID> unitIds) {}

  public record PasswordReset(
      @NotBlank @Size(min = 12, max = 128) String temporaryPassword,
      @NotBlank @Size(max = 1000) String reason) {}

  private final IdentityAdminService service;

  public IdentityAdminController(IdentityAdminService service) {
    this.service = service;
  }

  @GetMapping("/units")
  IdentityAdminService.Page<IdentityAdminService.Unit> units(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    validatePage(page, size);
    return service.units(actor(jwt), page, size);
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "201",
      description = "Created")
  @PostMapping("/units")
  org.springframework.http.ResponseEntity<IdentityAdminService.Unit> createUnit(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewUnit body) {
    var unit = service.createUnit(actor(jwt), body.name());
    return org.springframework.http.ResponseEntity.created(
            java.net.URI.create("/api/v1/units/" + unit.id()))
        .body(unit);
  }

  @PatchMapping("/units/{unitId}")
  IdentityAdminService.Unit updateUnit(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID unitId,
      @Valid @RequestBody UnitUpdate body) {
    return service.updateUnit(actor(jwt), unitId, body.name(), body.active());
  }

  @GetMapping("/roles")
  IdentityAdminService.Page<IdentityAdminService.Role> roles(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    validatePage(page, size);
    return service.roles(actor(jwt), page, size);
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "201",
      description = "Created")
  @PostMapping("/roles")
  org.springframework.http.ResponseEntity<IdentityAdminService.Role> createRole(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewRole body) {
    var role = service.createRole(actor(jwt), body.key(), body.displayName());
    return org.springframework.http.ResponseEntity.created(
            java.net.URI.create("/api/v1/roles/" + role.id()))
        .body(role);
  }

  @PatchMapping("/roles/{roleId}")
  IdentityAdminService.Role updateRole(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID roleId,
      @Valid @RequestBody RoleUpdate body) {
    return service.updateRole(actor(jwt), roleId, body.displayName(), body.active());
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Permission catalogue",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              array =
                  @io.swagger.v3.oas.annotations.media.ArraySchema(
                      schema =
                          @io.swagger.v3.oas.annotations.media.Schema(
                              implementation = PermissionSummary.class))))
  @GetMapping("/permissions")
  List<java.util.Map<String, Object>> permissions(@AuthenticationPrincipal Jwt jwt) {
    return service.permissions(actor(jwt));
  }

  @GetMapping("/roles/{roleId}/permissions")
  List<UUID> rolePermissions(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID roleId) {
    return service.rolePermissions(actor(jwt), roleId);
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @org.springframework.web.bind.annotation.PutMapping("/roles/{roleId}/permissions")
  org.springframework.http.ResponseEntity<Void> setRolePermissions(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID roleId,
      @Valid @RequestBody PermissionSet body) {
    service.setRolePermissions(actor(jwt), roleId, body.permissionIds());
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @org.springframework.web.bind.annotation.PutMapping("/roles/{roleId}/historical-reading")
  org.springframework.http.ResponseEntity<Void> setRoleHistoricalReading(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID roleId,
      @Valid @RequestBody Toggle body) {
    service.setRoleHistoricalReading(actor(jwt), roleId, body.enabled());
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @org.springframework.web.bind.annotation.PutMapping("/users/{userId}/historical-reading")
  org.springframework.http.ResponseEntity<Void> setUserHistoricalReading(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody Toggle body) {
    service.setUserHistoricalReading(actor(jwt), userId, body.enabled());
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  @GetMapping("/users/{userId}/individual-permissions")
  List<UUID> individualPermissions(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    return service.individualPermissions(actor(jwt), userId);
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @org.springframework.web.bind.annotation.PutMapping("/users/{userId}/individual-permissions")
  org.springframework.http.ResponseEntity<Void> setIndividualPermissions(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody PermissionSet body) {
    service.setIndividualPermissions(actor(jwt), userId, body.permissionIds());
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "HR scope",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(implementation = HrScopeView.class)))
  @GetMapping("/users/{userId}/hr-scope")
  java.util.Map<String, Object> hrScope(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    return service.hrScope(actor(jwt), userId);
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @org.springframework.web.bind.annotation.PutMapping("/users/{userId}/hr-scope")
  org.springframework.http.ResponseEntity<Void> setHrScope(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody ScopeUpdate body) {
    service.setHrScope(actor(jwt), userId, body.kind(), body.unitIds());
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @org.springframework.web.bind.annotation.DeleteMapping("/users/{userId}/hr-scope")
  org.springframework.http.ResponseEntity<Void> deleteHrScope(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    service.deleteHrScope(actor(jwt), userId);
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  @GetMapping("/users")
  IdentityAdminService.Page<IdentityAdminService.User> users(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) UUID unitId,
      @RequestParam(required = false) UUID roleId,
      @io.swagger.v3.oas.annotations.Parameter(
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(
                      allowableValues = {"ACTIVE", "DISABLED"}))
          @RequestParam(required = false)
          String status,
      @RequestParam(required = false) @Size(max = 128) String search) {
    validatePage(page, size);
    if (status != null && !status.equals("ACTIVE") && !status.equals("DISABLED"))
      throw new IllegalArgumentException("Invalid account status");
    return service.users(actor(jwt), page, size, unitId, roleId, status, search);
  }

  @GetMapping("/users/{userId}")
  IdentityAdminService.User user(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    return service.byId(actor(jwt), userId);
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "201",
      description = "Created")
  @PostMapping("/users")
  org.springframework.http.ResponseEntity<IdentityAdminService.User> createUser(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewUser body) {
    var user =
        service.createUser(
            actor(jwt),
            body.username(),
            body.displayName(),
            body.unitId(),
            body.roleId(),
            body.temporaryPassword());
    return org.springframework.http.ResponseEntity.created(
            java.net.URI.create("/api/v1/users/" + user.id()))
        .body(user);
  }

  @PatchMapping("/users/{userId}")
  IdentityAdminService.User updateUser(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody UserUpdate body) {
    return service.updateUser(actor(jwt), userId, body.displayName(), body.expectedVersion());
  }

  @PostMapping("/users/{userId}/change-role")
  IdentityAdminService.User changeRole(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody ChangeRole body) {
    return service.changeRole(
        actor(jwt), userId, body.roleId(), body.expectedVersion(), body.reason());
  }

  @PostMapping("/users/{userId}/transfer-unit")
  IdentityAdminService.User transfer(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody Transfer body) {
    return service.transfer(
        actor(jwt), userId, body.unitId(), body.expectedVersion(), body.reason());
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @PostMapping("/users/{userId}/disable")
  org.springframework.http.ResponseEntity<Void> disable(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody StatusChange body) {
    service.setEnabled(actor(jwt), userId, body.expectedVersion(), false, body.reason());
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @PostMapping("/users/{userId}/enable")
  org.springframework.http.ResponseEntity<Void> enable(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody StatusChange body) {
    service.setEnabled(actor(jwt), userId, body.expectedVersion(), true, body.reason());
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @PostMapping("/users/{userId}/reset-password")
  org.springframework.http.ResponseEntity<Void> resetPassword(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody PasswordReset body) {
    service.resetPassword(actor(jwt), userId, body.temporaryPassword(), body.reason());
    return org.springframework.http.ResponseEntity.noContent().build();
  }

  private static UUID actor(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }

  private static void validatePage(int page, int size) {
    if (page < 0 || size < 1 || size > 100)
      throw new IllegalArgumentException("Invalid page or size");
  }
}
