package com.oas.server.user;

import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/users")
public class AccountLifecycleController {
  @io.swagger.v3.oas.annotations.media.Schema(name = "CreateOrdinaryAccount")
  public record NewUser(
      @NotBlank @Size(max = 128) String username,
      @NotBlank @Size(max = 250) String displayName,
      @NotNull UUID unitId,
      @NotNull UUID roleId,
      @NotBlank @Size(min = 12, max = 128) String temporaryPassword,
      @io.swagger.v3.oas.annotations.media.Schema(
              description =
                  "Field UUIDs mapped to string, number, boolean or null values. All applicable required fields must be supplied.")
          @Size(max = 100)
          Map<@NotNull UUID, Object> profileValues) {}

  public record Change(
      @NotNull @PositiveOrZero Long expectedVersion, @Size(max = 1000) String reason) {}

  public record Reset(
      @NotNull @PositiveOrZero Long expectedVersion,
      @Size(max = 1000) String reason,
      @NotNull @Size(min = 12, max = 128) String temporaryPassword) {}

  public record RoleChange(
      @NotNull @PositiveOrZero Long expectedVersion,
      @Size(max = 1000) String reason,
      @NotNull UUID roleId) {}

  public record Transfer(
      @NotNull @PositiveOrZero Long expectedVersion,
      @Size(max = 1000) String reason,
      @NotNull UUID unitId) {}

  public record Overrides(
      @NotNull @PositiveOrZero Long expectedVersion,
      @Size(max = 1000) String reason,
      @NotNull @Size(min = 1, max = 100) List<AccountLifecycleService.@NotNull Override> changes) {}

  private final AccountLifecycleService accounts;

  public AccountLifecycleController(AccountLifecycleService accounts) {
    this.accounts = accounts;
  }

  @GetMapping
  PageResult<AccountLifecycleService.User> users(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "ASC") ListQuery.Direction direction,
      @RequestParam(defaultValue = "displayName") String sort,
      @RequestParam(required = false) UUID roleId,
      @RequestParam(required = false) UUID unitId,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) Boolean profileIncomplete) {
    return accounts.users(
        UUID.fromString(jwt.getSubject()),
        new ListQuery(page, size, search, direction),
        sort,
        roleId,
        unitId,
        status,
        profileIncomplete);
  }

  @GetMapping("/{userId}")
  AccountLifecycleService.User user(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
    return accounts.user(UUID.fromString(jwt.getSubject()), userId);
  }

  @PostMapping
  org.springframework.http.ResponseEntity<AccountLifecycleService.User> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewUser body) {
    var user =
        accounts.provision(
            UUID.fromString(jwt.getSubject()),
            body.username(),
            body.displayName(),
            body.roleId(),
            body.unitId(),
            body.temporaryPassword(),
            body.profileValues());
    return org.springframework.http.ResponseEntity.created(
            java.net.URI.create("/api/v1/users/" + user.id()))
        .body(user);
  }

  @PostMapping("/{userId}/disable")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void disable(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody Change body) {
    change(jwt, userId, body, AccountLifecycleService.Action.DISABLE);
  }

  @PostMapping("/{userId}/enable")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void enable(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody Change body) {
    change(jwt, userId, body, AccountLifecycleService.Action.ENABLE);
  }

  @PostMapping("/{userId}/emergency-suspend")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void suspend(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody Change body) {
    change(jwt, userId, body, AccountLifecycleService.Action.SUSPEND);
  }

  @PostMapping("/{userId}/reset-password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void reset(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId, @Valid @RequestBody Reset body) {
    accounts.change(
        UUID.fromString(jwt.getSubject()),
        userId,
        body.expectedVersion(),
        AccountLifecycleService.Action.RESET,
        body.reason(),
        body.temporaryPassword());
  }

  @PostMapping("/{userId}/change-role")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void role(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody RoleChange body) {
    accounts.reassign(
        UUID.fromString(jwt.getSubject()),
        userId,
        body.expectedVersion(),
        body.roleId(),
        body.reason(),
        true);
  }

  @PostMapping("/{userId}/transfer-unit")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void transfer(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody Transfer body) {
    accounts.reassign(
        UUID.fromString(jwt.getSubject()),
        userId,
        body.expectedVersion(),
        body.unitId(),
        body.reason(),
        false);
  }

  @PatchMapping("/{userId}/permission-overrides")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void overrides(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @Valid @RequestBody Overrides body) {
    accounts.override(
        UUID.fromString(jwt.getSubject()),
        userId,
        body.expectedVersion(),
        body.changes(),
        body.reason());
  }

  private void change(Jwt jwt, UUID userId, Change body, AccountLifecycleService.Action action) {
    accounts.change(
        UUID.fromString(jwt.getSubject()),
        userId,
        body.expectedVersion(),
        action,
        body.reason(),
        null);
  }
}
