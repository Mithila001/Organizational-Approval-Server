package com.oas.server.workflow;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1")
class WorkflowController {
  record Create(@NotBlank String name, @NotEmpty @Size(max = 500) List<WorkflowTree.Node> nodes) {}

  record Change(
      @NotNull @PositiveOrZero Long expectedVersion, @NotBlank @Size(max = 1000) String reason) {}

  record Rename(
      @NotBlank String name,
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotBlank String reason) {}

  record Replace(
      @NotNull UUID replacementUserId,
      UUID expectedOccupantUserId,
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotBlank String reason) {}

  record Swap(
      @NotNull WorkflowStaffingService.Assignment first,
      @NotNull WorkflowStaffingService.Assignment second,
      @NotBlank String reason) {}

  record Leaf(
      @NotNull UUID parentNodeId,
      @NotNull UUID requiredRoleId,
      @NotNull UUID occupantUserId,
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotBlank String reason) {}

  record Activate(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotBlank @Size(max = 1000) String reason,
      @NotEmpty @Size(max = 500) List<WorkflowTree.Node> nodes) {}

  record Terminate(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotBlank @Size(max = 1000) String reason,
      @NotNull @AssertTrue Boolean confirm) {}

  @Operation(summary = "Activate a complete structural version as Super User on a clean workflow")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "409",
      description = "Stale version or unfinished instances")
  @PostMapping("/workflows/{workflowId}/activate-version")
  WorkflowConfigurationService.Created activate(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Activate body) {
    return config.activate(actor(jwt), id, body.expectedVersion(), body.reason(), body.nodes());
  }

  @Operation(summary = "Retire a dependency-free current leaf within administrative scope")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Leaf retired")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "409",
      description = "Stale version or ineligible leaf")
  @PostMapping("/workflows/{workflowId}/nodes/{nodeId}/retire")
  ResponseEntity<Void> retire(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @PathVariable("nodeId") UUID node,
      @Valid @RequestBody Change body) {
    staffing.retire(actor(jwt), id, node, body.expectedVersion(), body.reason());
    return ResponseEntity.noContent().build();
  }

  @Operation(summary = "Preview advisory termination impact as Super User")
  @GetMapping("/workflows/{workflowId}/termination-impact")
  WorkflowConfigurationService.Termination impact(
      @AuthenticationPrincipal Jwt jwt, @PathVariable("workflowId") UUID id) {
    return config.terminationImpact(actor(jwt), id);
  }

  @Operation(summary = "Terminate unfinished instances and close the workflow as Super User")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "409",
      description = "Stale version or concurrent workflow change")
  @PostMapping("/workflows/{workflowId}/terminate")
  WorkflowConfigurationService.Termination terminate(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Terminate body) {
    return config.terminate(actor(jwt), id, body.expectedVersion(), body.reason(), body.confirm());
  }

  private final WorkflowConfigurationService config;
  private final WorkflowStaffingService staffing;
  private final WorkflowQueries queries;

  WorkflowController(
      WorkflowConfigurationService config,
      WorkflowStaffingService staffing,
      WorkflowQueries queries) {
    this.config = config;
    this.staffing = staffing;
    this.queries = queries;
  }

  private UUID actor(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }

  @Operation(summary = "Create a closed workflow")
  @PostMapping("/workflows")
  ResponseEntity<WorkflowConfigurationService.Created> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Create body) {
    var result = config.create(actor(jwt), body.name(), body.nodes());
    return ResponseEntity.created(java.net.URI.create("/api/v1/workflows/" + result.id()))
        .body(result);
  }

  @Operation(summary = "Rename workflow")
  @PatchMapping("/workflows/{workflowId}")
  Object rename(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Rename body) {
    return config.rename(actor(jwt), id, body.name(), body.expectedVersion(), body.reason());
  }

  @Operation(summary = "Begin draining")
  @PostMapping("/workflows/{workflowId}/drain")
  Object drain(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Change body) {
    return config.setDraining(actor(jwt), id, body.expectedVersion(), body.reason(), true);
  }

  @Operation(summary = "End draining")
  @PostMapping("/workflows/{workflowId}/end-draining")
  Object endDrain(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Change body) {
    return config.setDraining(actor(jwt), id, body.expectedVersion(), body.reason(), false);
  }

  @Operation(summary = "Reactivate a clean workflow")
  @PostMapping("/workflows/{workflowId}/reactivate")
  Object reactivate(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Change body) {
    return config.reactivate(actor(jwt), id, body.expectedVersion(), body.reason());
  }

  @Operation(summary = "Replace an occupant")
  @PostMapping("/workflows/{workflowId}/nodes/{nodeId}/replace-occupant")
  ResponseEntity<Void> replace(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @PathVariable("nodeId") UUID node,
      @Valid @RequestBody Replace body) {
    staffing.replace(
        actor(jwt),
        new WorkflowStaffingService.Assignment(
            id, node, body.expectedOccupantUserId(), body.expectedVersion()),
        body.replacementUserId(),
        body.reason());
    return ResponseEntity.noContent().build();
  }

  @Operation(summary = "Swap occupants")
  @PostMapping("/workflow-occupant-swaps")
  ResponseEntity<Void> swap(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Swap body) {
    staffing.swap(actor(jwt), body.first(), body.second(), body.reason());
    return ResponseEntity.noContent().build();
  }

  @Operation(summary = "Add a safe leaf")
  @PostMapping("/workflows/{workflowId}/nodes")
  Object leaf(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Leaf body) {
    var node =
        staffing.addLeaf(
            actor(jwt),
            id,
            body.parentNodeId(),
            body.requiredRoleId(),
            body.occupantUserId(),
            body.expectedVersion(),
            body.reason());
    return ResponseEntity.created(java.net.URI.create("/api/v1/workflows/" + id + "/nodes/" + node))
        .body(java.util.Map.of("nodeId", node, "version", body.expectedVersion() + 1));
  }

  @Operation(summary = "Impose a pause")
  @PostMapping("/workflows/{workflowId}/pauses")
  Object pause(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Change body) {
    var pause = staffing.pause(actor(jwt), id, null, body.expectedVersion(), body.reason());
    return ResponseEntity.created(
            java.net.URI.create("/api/v1/workflows/" + id + "/pauses/" + pause))
        .body(java.util.Map.of("pauseId", pause, "version", body.expectedVersion() + 1));
  }

  @Operation(summary = "Lift a pause")
  @PostMapping("/workflows/{workflowId}/pauses/{pauseId}/lift")
  ResponseEntity<Void> lift(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @PathVariable("pauseId") UUID pause,
      @Valid @RequestBody Change body) {
    staffing.pause(actor(jwt), id, pause, body.expectedVersion(), body.reason());
    return ResponseEntity.noContent().build();
  }

  @Operation(summary = "List administrable workflows")
  @GetMapping("/workflows")
  Object list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return queries.list(actor(jwt), page, size);
  }

  @Operation(summary = "Read current configuration")
  @GetMapping("/workflows/{workflowId}")
  Object detail(@AuthenticationPrincipal Jwt jwt, @PathVariable("workflowId") UUID id) {
    return queries.detail(actor(jwt), id);
  }

  @Operation(summary = "List structural versions")
  @GetMapping("/workflows/{workflowId}/versions")
  Object versions(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return queries.history(actor(jwt), id, false, page, size);
  }

  @Operation(summary = "Read a structural version")
  @GetMapping("/workflows/{workflowId}/versions/{versionId}")
  Object version(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @PathVariable("versionId") UUID version) {
    return queries.version(actor(jwt), id, version);
  }

  @Operation(summary = "List configuration changes")
  @GetMapping("/workflows/{workflowId}/changes")
  Object changes(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return queries.history(actor(jwt), id, true, page, size);
  }

  @Operation(summary = "List own eligible workflows")
  @GetMapping("/me/eligible-workflows")
  Object eligible(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return queries.eligible(actor(jwt), page, size);
  }
}
