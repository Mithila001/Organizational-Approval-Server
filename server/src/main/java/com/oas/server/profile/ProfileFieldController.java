package com.oas.server.profile;

import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/system/profile-fields")
public class ProfileFieldController {
  @Schema(name = "EmployeeProfileFieldCreate")
  public record Create(
      @NotNull @Valid ProfileFieldService.Definition definition, @Size(max = 1000) String reason) {}

  @Schema(name = "EmployeeProfileFieldUpdate")
  public record Update(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotNull @Valid ProfileFieldService.Definition definition,
      @Size(max = 1000) String reason) {}

  @Schema(name = "EmployeeProfileFieldTransition")
  public record Transition(
      @NotNull @PositiveOrZero Long expectedVersion, @Size(max = 1000) String reason) {}

  private final ProfileFieldService fields;

  public ProfileFieldController(ProfileFieldService fields) {
    this.fields = fields;
  }

  @GetMapping
  PageResult<ProfileFieldService.Field> list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "ASC") ListQuery.Direction direction,
      @RequestParam(required = false) String state) {
    return fields.list(
        ProfileController.actor(jwt),
        ProfileController.credentials(jwt),
        new ListQuery(page, size, search, direction),
        state);
  }

  @GetMapping("/{fieldId}")
  ProfileFieldService.Field get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID fieldId) {
    return fields.get(ProfileController.actor(jwt), ProfileController.credentials(jwt), fieldId);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  ProfileFieldService.Field create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Create body) {
    return fields.create(
        ProfileController.actor(jwt),
        ProfileController.credentials(jwt),
        body.definition(),
        body.reason());
  }

  @PutMapping("/{fieldId}")
  ProfileFieldService.Field update(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID fieldId,
      @Valid @RequestBody Update body) {
    return fields.update(
        ProfileController.actor(jwt),
        ProfileController.credentials(jwt),
        fieldId,
        body.expectedVersion(),
        body.definition(),
        body.reason());
  }

  @PostMapping({"/{fieldId}/publish", "/{fieldId}/reactivate"})
  ProfileFieldService.Field activate(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID fieldId,
      @Valid @RequestBody Transition body) {
    return fields.transition(
        ProfileController.actor(jwt),
        ProfileController.credentials(jwt),
        fieldId,
        body.expectedVersion(),
        "ACTIVE",
        body.reason());
  }

  @PostMapping("/{fieldId}/retire")
  ProfileFieldService.Field retire(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID fieldId,
      @Valid @RequestBody Transition body) {
    return fields.transition(
        ProfileController.actor(jwt),
        ProfileController.credentials(jwt),
        fieldId,
        body.expectedVersion(),
        "RETIRED",
        body.reason());
  }
}
