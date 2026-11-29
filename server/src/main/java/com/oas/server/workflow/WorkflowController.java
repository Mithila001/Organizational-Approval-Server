package com.oas.server.workflow;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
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
  @io.swagger.v3.oas.annotations.media.Schema(name = "CreateWorkflow")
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

  record WorkflowListItem(UUID id, String name, String mode, long version, long unfinishedCount) {}

  record WorkflowListPage(
      List<WorkflowListItem> items, int page, int size, long totalItems, long totalPages) {}

  record WorkflowVersionItem(UUID id, int versionNumber, Instant activatedAt, Instant endedAt) {}

  record WorkflowVersionPage(
      List<WorkflowVersionItem> items, int page, int size, long totalItems, long totalPages) {}

  record WorkflowChangeItem(
      UUID id,
      String kind,
      Instant occurredAt,
      String reason,
      String actorSnapshot,
      String context) {}

  record WorkflowChangePage(
      List<WorkflowChangeItem> items, int page, int size, long totalItems, long totalPages) {}

  record EligibleWorkflowItem(
      UUID id,
      String name,
      String mode,
      UUID versionId,
      UUID nodeId,
      boolean available,
      String unavailableReason) {}

  record EligibleWorkflowPage(
      List<EligibleWorkflowItem> items, int page, int size, long totalItems, long totalPages) {}

  record WorkflowNodeView(
      UUID nodeId,
      UUID versionNodeId,
      UUID parentNodeId,
      UUID requiredRoleId,
      String requiredRoleNameAtAdd,
      Instant addedAt,
      Instant retiredAt,
      UUID occupantUserId,
      String occupantDisplayName,
      Boolean available) {}

  record WorkflowPauseView(
      UUID id, String authorityClass, Instant imposedAt, UUID imposedBy, String reason) {}

  record WorkflowVersionView(
      UUID id,
      int versionNumber,
      Instant activatedAt,
      Instant endedAt,
      List<WorkflowNodeView> nodes) {}

  record WorkflowDetail(
      UUID id,
      String name,
      String mode,
      long version,
      WorkflowVersionItem structuralVersion,
      List<WorkflowNodeView> nodes,
      List<WorkflowPauseView> activePauses) {}

  record LeafCreated(UUID nodeId, long version) {}

  record PauseCreated(UUID pauseId, long version) {}

  @Operation(summary = "Activate a complete structural version as Super User on a clean workflow")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "409",
      description = "Stale version or unfinished instances")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Completed")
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
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Completed")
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
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "201",
      description = "Created")
  @PostMapping("/workflows")
  ResponseEntity<WorkflowConfigurationService.Created> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Create body) {
    var result = config.create(actor(jwt), body.name(), body.nodes());
    return ResponseEntity.created(java.net.URI.create("/api/v1/workflows/" + result.id()))
        .body(result);
  }

  @Operation(summary = "Rename workflow")
  @PatchMapping("/workflows/{workflowId}")
  WorkflowConfigurationService.Workflow rename(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Rename body) {
    return config.rename(actor(jwt), id, body.name(), body.expectedVersion(), body.reason());
  }

  @Operation(summary = "Begin draining")
  @PostMapping("/workflows/{workflowId}/drain")
  WorkflowConfigurationService.Workflow drain(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Change body) {
    return config.setDraining(actor(jwt), id, body.expectedVersion(), body.reason(), true);
  }

  @Operation(summary = "End draining")
  @PostMapping("/workflows/{workflowId}/end-draining")
  WorkflowConfigurationService.Workflow endDrain(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Change body) {
    return config.setDraining(actor(jwt), id, body.expectedVersion(), body.reason(), false);
  }

  @Operation(summary = "Reactivate a clean workflow")
  @PostMapping("/workflows/{workflowId}/reactivate")
  WorkflowConfigurationService.Workflow reactivate(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Change body) {
    return config.reactivate(actor(jwt), id, body.expectedVersion(), body.reason());
  }

  @Operation(summary = "Replace an occupant")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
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
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @PostMapping("/workflow-occupant-swaps")
  ResponseEntity<Void> swap(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Swap body) {
    staffing.swap(actor(jwt), body.first(), body.second(), body.reason());
    return ResponseEntity.noContent().build();
  }

  @Operation(summary = "Add a safe leaf")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "201",
      description = "Created",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(implementation = LeafCreated.class)))
  @PostMapping("/workflows/{workflowId}/nodes")
  ResponseEntity<java.util.Map<String, Object>> leaf(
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
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "201",
      description = "Created",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(implementation = PauseCreated.class)))
  @PostMapping("/workflows/{workflowId}/pauses")
  ResponseEntity<java.util.Map<String, Object>> pause(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Change body) {
    var pause = staffing.pause(actor(jwt), id, null, body.expectedVersion(), body.reason());
    return ResponseEntity.created(
            java.net.URI.create("/api/v1/workflows/" + id + "/pauses/" + pause))
        .body(java.util.Map.of("pauseId", pause, "version", body.expectedVersion() + 1));
  }

  @Operation(summary = "Lift a pause")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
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
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Workflow page",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(
                      implementation = WorkflowListPage.class)))
  @GetMapping("/workflows")
  WorkflowQueries.Page list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return queries.list(actor(jwt), page, size);
  }

  @Operation(summary = "Read current configuration")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Current workflow",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(
                      implementation = WorkflowDetail.class)))
  @GetMapping("/workflows/{workflowId}")
  java.util.Map<String, Object> detail(
      @AuthenticationPrincipal Jwt jwt, @PathVariable("workflowId") UUID id) {
    return queries.detail(actor(jwt), id);
  }

  @Operation(summary = "List structural versions")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Structural version page",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(
                      implementation = WorkflowVersionPage.class)))
  @GetMapping("/workflows/{workflowId}/versions")
  WorkflowQueries.Page versions(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return queries.history(actor(jwt), id, false, page, size);
  }

  @Operation(summary = "Read a structural version")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Structural version",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(
                      implementation = WorkflowVersionView.class)))
  @GetMapping("/workflows/{workflowId}/versions/{versionId}")
  java.util.Map<String, Object> version(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @PathVariable("versionId") UUID version) {
    return queries.version(actor(jwt), id, version);
  }

  @Operation(summary = "List configuration changes")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Configuration change page",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(
                      implementation = WorkflowChangePage.class)))
  @GetMapping("/workflows/{workflowId}/changes")
  WorkflowQueries.Page changes(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return queries.history(actor(jwt), id, true, page, size);
  }

  @Operation(summary = "List own eligible workflows")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Eligible workflow page",
      content =
          @io.swagger.v3.oas.annotations.media.Content(
              mediaType = "application/json",
              schema =
                  @io.swagger.v3.oas.annotations.media.Schema(
                      implementation = EligibleWorkflowPage.class)))
  @GetMapping("/me/eligible-workflows")
  WorkflowQueries.Page eligible(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return queries.eligible(actor(jwt), page, size);
  }
}
