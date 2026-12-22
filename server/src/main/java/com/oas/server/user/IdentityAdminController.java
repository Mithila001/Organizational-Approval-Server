package com.oas.server.user;

import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.security.AdministrativeScope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1")
public class IdentityAdminController {
  public record NewUnit(@NotBlank @Size(max = 250) String name) {}

  public record UnitUpdate(
      @NotNull @PositiveOrZero Long expectedVersion,
      @Size(min = 1, max = 250) String name,
      Boolean active) {}

  public record NewRole(
      @NotBlank @Size(max = 100) String key, @NotBlank @Size(max = 250) String displayName) {}

  public record RoleUpdate(
      @NotNull @PositiveOrZero Long expectedVersion,
      @Size(min = 1, max = 250) String displayName,
      Boolean active,
      @Size(max = 1000) String reason) {}

  public record Permissions(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotNull Set<@NotBlank String> permissionKeys,
      @Size(max = 1000) String reason) {}

  public record Delegation(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotNull @Size(max = 1000) List<IdentityConfigurationService.@NotNull TargetRule> targets,
      @NotNull @Size(max = 100)
          List<IdentityConfigurationService.@NotNull PermissionRule> permissions,
      @Size(max = 1000) String reason) {}

  public record Scope(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotNull AdministrativeScope.UnitMode unitMode,
      @NotNull @Size(max = 1000) Set<@NotNull UUID> unitIds,
      @NotNull AdministrativeScope.WorkflowMode workflowMode,
      @NotNull @Size(max = 1000) Set<@NotNull UUID> workflowIds,
      @Size(max = 1000) String reason) {}

  public record NewUser(
      @NotBlank @Size(max = 128) String username,
      @NotBlank @Size(max = 250) String displayName,
      @NotNull UUID unitId,
      @NotNull UUID roleId,
      @NotBlank @Size(min = 12, max = 128) String temporaryPassword) {}

  private final IdentityConfigurationService configuration;

  public IdentityAdminController(IdentityConfigurationService configuration) {
    this.configuration = configuration;
  }

  @GetMapping("/units")
  PageResult<IdentityConfigurationService.Unit> units(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "name") String sort,
      @RequestParam(defaultValue = "ASC") ListQuery.Direction direction,
      @RequestParam(required = false) IdentityConfigurationService.Slot operation) {
    return configuration.units(
        actor(jwt), new ListQuery(page, size, search, direction), sort, operation);
  }

  @PostMapping("/units")
  @ResponseStatus(HttpStatus.CREATED)
  IdentityConfigurationService.Unit createUnit(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewUnit body) {
    return configuration.createUnit(actor(jwt), body.name());
  }

  @PatchMapping("/units/{id}")
  IdentityConfigurationService.Unit updateUnit(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody UnitUpdate body) {
    return configuration.updateUnit(
        actor(jwt), id, body.expectedVersion(), body.name(), body.active());
  }

  @GetMapping("/roles")
  PageResult<IdentityConfigurationService.Role> roles(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "displayName") String sort,
      @RequestParam(defaultValue = "ASC") ListQuery.Direction direction) {
    return configuration.roles(actor(jwt), new ListQuery(page, size, search, direction), sort);
  }

  @GetMapping("/roles/choices")
  PageResult<IdentityConfigurationService.RoleChoice> choices(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "displayName") String sort,
      @RequestParam(defaultValue = "ASC") ListQuery.Direction direction,
      @RequestParam IdentityConfigurationService.Slot operation) {
    return configuration.choices(
        actor(jwt), new ListQuery(page, size, search, direction), sort, operation);
  }

  @PostMapping("/roles")
  @ResponseStatus(HttpStatus.CREATED)
  IdentityConfigurationService.Role createRole(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewRole body) {
    return configuration.createRole(actor(jwt), body.key(), body.displayName());
  }

  @PatchMapping("/roles/{id}")
  IdentityConfigurationService.Role updateRole(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody RoleUpdate body) {
    return configuration.updateRole(
        actor(jwt), id, body.expectedVersion(), body.displayName(), body.active(), body.reason());
  }

  @GetMapping("/permissions")
  List<IdentityConfigurationService.Permission> permissions(@AuthenticationPrincipal Jwt jwt) {
    return configuration.permissions(actor(jwt));
  }

  @GetMapping("/roles/{id}/permissions")
  List<String> rolePermissions(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return configuration.rolePermissions(actor(jwt), id);
  }

  @PutMapping("/roles/{id}/permissions")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void rolePermissions(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody Permissions body) {
    configuration.changeRolePermissions(
        actor(jwt), id, body.expectedVersion(), body.permissionKeys(), body.reason());
  }

  @PutMapping("/roles/{id}/delegation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void roleDelegation(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody Delegation body) {
    configuration.delegation(
        actor(jwt),
        id,
        false,
        body.expectedVersion(),
        body.targets(),
        body.permissions(),
        body.reason());
  }

  @PutMapping("/users/{id}/delegation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void userDelegation(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody Delegation body) {
    configuration.delegation(
        actor(jwt),
        id,
        true,
        body.expectedVersion(),
        body.targets(),
        body.permissions(),
        body.reason());
  }

  @PutMapping("/users/{id}/administrative-scope")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void scope(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody Scope body) {
    configuration.scope(
        actor(jwt),
        id,
        body.expectedVersion(),
        new AdministrativeScope(
            body.unitMode(), body.unitIds(), body.workflowMode(), body.workflowIds()),
        body.reason());
  }

  private static UUID actor(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
