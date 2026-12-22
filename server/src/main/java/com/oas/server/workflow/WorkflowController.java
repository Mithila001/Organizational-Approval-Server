package com.oas.server.workflow;

import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.workflow.definition.WorkflowDefinitions;
import com.oas.server.workflow.definition.WorkflowGraph;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Set;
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
  record Create(@NotBlank @Size(max = 250) String name) {}

  record NewDraft(UUID sourceVersionId, @Size(max = 1000) String reason) {}

  record DraftDefinition(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotNull WorkflowDefinitions.Definition definition,
      @Size(max = 1000) String reason) {}

  record Publish(
      @NotNull @PositiveOrZero Long expectedWorkflowVersion,
      @NotNull @PositiveOrZero Long expectedDraftVersion,
      @Size(max = 1000) String reason) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "WorkflowVersionChange")
  record Change(@NotNull @PositiveOrZero Long expectedVersion, @Size(max = 1000) String reason) {}

  record Terminate(
      @NotNull @PositiveOrZero Long expectedVersion,
      @Size(max = 1000) String reason,
      @NotNull @AssertTrue Boolean confirm) {}

  @Operation(summary = "Preview advisory termination impact as Super User")
  @GetMapping("/workflows/{workflowId}/termination-impact")
  WorkflowDefinitions.TerminationImpact impact(
      @AuthenticationPrincipal Jwt jwt, @PathVariable("workflowId") UUID id) {
    return definitions.terminationImpact(actor(jwt), id, null);
  }

  @Operation(summary = "Terminate unfinished instances and close the workflow as Super User")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "409",
      description = "Stale version or concurrent workflow change")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Completed")
  @PostMapping("/workflows/{workflowId}/terminate")
  WorkflowDefinitions.TerminationImpact terminate(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable("workflowId") UUID id,
      @Valid @RequestBody Terminate body) {
    return definitions.terminate(
        actor(jwt), id, null, body.expectedVersion(), body.confirm(), body.reason());
  }

  record Toggle(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotNull Boolean enabled,
      @Size(max = 1000) String reason) {}

  @PostMapping("/workflows/{workflowId}/suspension")
  long suspendWorkflow(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @Valid @RequestBody Toggle body) {
    return definitions.suspend(
        actor(jwt), workflowId, null, body.expectedVersion(), body.enabled(), body.reason());
  }

  @PostMapping("/workflows/{workflowId}/versions/{versionId}/suspension")
  long suspendVersion(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @Valid @RequestBody Toggle body) {
    return definitions.suspend(
        actor(jwt), workflowId, versionId, body.expectedVersion(), body.enabled(), body.reason());
  }

  @PutMapping("/workflows/{workflowId}/admission")
  long admission(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @Valid @RequestBody Toggle body) {
    return definitions.admission(
        actor(jwt), workflowId, body.expectedVersion(), body.enabled(), body.reason());
  }

  @PutMapping("/workflows/{workflowId}/versions/{versionId}/resubmission-admission")
  long sourceAdmission(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @Valid @RequestBody Toggle body) {
    return definitions.sourceAdmission(
        actor(jwt), workflowId, versionId, body.expectedVersion(), body.enabled(), body.reason());
  }

  @PostMapping("/workflows/{workflowId}/versions/{versionId}/retire")
  long retireVersion(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @Valid @RequestBody Change body) {
    return definitions.retire(
        actor(jwt), workflowId, versionId, body.expectedVersion(), body.reason());
  }

  @GetMapping("/workflows/{workflowId}/versions/{versionId}/termination-impact")
  WorkflowDefinitions.TerminationImpact versionImpact(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId) {
    return definitions.terminationImpact(actor(jwt), workflowId, versionId);
  }

  @PostMapping("/workflows/{workflowId}/versions/{versionId}/terminate")
  WorkflowDefinitions.TerminationImpact terminateVersion(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @Valid @RequestBody Terminate body) {
    return definitions.terminate(
        actor(jwt), workflowId, versionId, body.expectedVersion(), body.confirm(), body.reason());
  }

  private final WorkflowDefinitions definitions;
  private final WorkflowCatalogue catalogue;

  WorkflowController(WorkflowDefinitions definitions, WorkflowCatalogue catalogue) {
    this.definitions = definitions;
    this.catalogue = catalogue;
  }

  private UUID actor(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }

  @Operation(summary = "List scoped workflow management metadata without Letter-content grants")
  @GetMapping("/workflows")
  PageResult<WorkflowCatalogue.Item> list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "name") String sort,
      @RequestParam(defaultValue = "ASC") ListQuery.Direction direction,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return catalogue.list(
        actor(jwt),
        ((Number) jwt.getClaims().get("credential_version")).intValue(),
        new ListQuery(page, size, search, direction),
        sort);
  }

  @Operation(summary = "Create a workflow with an empty draft")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "201",
      description = "Created")
  @PostMapping("/workflows")
  ResponseEntity<WorkflowDefinitions.Created> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Create body) {
    var result = definitions.create(actor(jwt), body.name());
    return ResponseEntity.created(java.net.URI.create("/api/v1/workflows/" + result.workflowId()))
        .body(result);
  }

  @PostMapping("/workflows/{workflowId}/versions")
  ResponseEntity<WorkflowDefinitions.Created> newDraft(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @Valid @RequestBody(required = false) NewDraft body) {
    UUID versionId =
        definitions.createDraft(
            actor(jwt),
            workflowId,
            body == null ? null : body.sourceVersionId(),
            body == null ? null : body.reason());
    return ResponseEntity.created(
            java.net.URI.create("/api/v1/workflows/" + workflowId + "/versions/" + versionId))
        .body(new WorkflowDefinitions.Created(workflowId, versionId));
  }

  @PutMapping("/workflows/{workflowId}/versions/{versionId}/definition")
  long replaceDefinition(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @Valid @RequestBody DraftDefinition body) {
    return definitions.replaceDraft(
        actor(jwt),
        workflowId,
        versionId,
        body.expectedVersion(),
        body.definition(),
        body.reason());
  }

  @PostMapping("/workflows/{workflowId}/validate")
  WorkflowDefinitions.Preview validateDefinition(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @RequestBody WorkflowDefinitions.Definition definition) {
    return definitions.preview(actor(jwt), workflowId, definition);
  }

  @PostMapping("/workflows/{workflowId}/versions/{versionId}/publish")
  long publish(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @Valid @RequestBody Publish body) {
    return definitions.publish(
        actor(jwt),
        workflowId,
        versionId,
        body.expectedWorkflowVersion(),
        body.expectedDraftVersion(),
        body.reason());
  }

  record Staffing(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotNull java.util.Set<UUID> userIds,
      @Size(max = 1000) String reason) {}

  record BulkStaffing(
      @NotEmpty List<WorkflowDefinitions.StaffingTarget> targets,
      @Size(max = 1000) String reason) {}

  @PutMapping("/workflows/{workflowId}/versions/{versionId}/checkpoints/{checkpointId}/staffing")
  WorkflowDefinitions.StaffingVersion replaceStaffing(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @PathVariable UUID checkpointId,
      @Valid @RequestBody Staffing body) {
    var target =
        new WorkflowDefinitions.StaffingTarget(
            workflowId, versionId, checkpointId, body.expectedVersion(), body.userIds());
    return definitions.replaceStaffing(actor(jwt), List.of(target), body.reason()).getFirst();
  }

  @PostMapping("/workflow-staffing/replacements")
  List<WorkflowDefinitions.StaffingVersion> replaceStaffingBatch(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BulkStaffing body) {
    return definitions.replaceStaffing(actor(jwt), body.targets(), body.reason());
  }

  @GetMapping("/workflows/{workflowId}/versions/{versionId}/staffing/roles")
  PageResult<WorkflowDefinitions.StaffingRole> staffingRoles(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @RequestParam(required = false) WorkflowGraph.Type type,
      @RequestParam(required = false) Set<WorkflowGraph.Action> actions,
      @RequestParam(defaultValue = "false") boolean editing,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return definitions.staffingRoles(
        actor(jwt),
        workflowId,
        versionId,
        type,
        actions == null ? Set.of() : actions,
        editing,
        new ListQuery(page, size, search, ListQuery.Direction.ASC));
  }

  @GetMapping("/workflows/{workflowId}/versions/{versionId}/recipient-choices")
  PageResult<WorkflowDefinitions.RecipientIdentity> recipientChoices(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @RequestParam(required = false) Set<UUID> selectedIds,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return definitions.recipientChoices(
        actor(jwt),
        workflowId,
        versionId,
        selectedIds,
        new ListQuery(page, size, search, ListQuery.Direction.ASC));
  }

  @GetMapping("/workflows/{workflowId}/versions/{versionId}/staffing/choices")
  PageResult<WorkflowDefinitions.StaffingChoice> staffingChoices(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId,
      @RequestParam(required = false) UUID checkpointId,
      @RequestParam(required = false) UUID roleId,
      @RequestParam(required = false) WorkflowGraph.Type type,
      @RequestParam(required = false) Set<WorkflowGraph.Action> actions,
      @RequestParam(defaultValue = "false") boolean editing,
      @RequestParam(defaultValue = "false") boolean includeIneligible,
      @RequestParam(required = false) UUID unitId,
      @RequestParam(required = false) String unitSearch,
      @RequestParam(required = false) Set<UUID> selectedIds,
      @RequestParam(defaultValue = "all") String eligibility,
      @RequestParam(defaultValue = "name") String sort,
      @RequestParam(defaultValue = "ASC") ListQuery.Direction direction,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return definitions.staffingChoices(
        actor(jwt),
        workflowId,
        versionId,
        checkpointId,
        roleId,
        type,
        actions == null ? Set.of() : actions,
        editing,
        includeIneligible,
        unitId,
        unitSearch,
        selectedIds,
        eligibility,
        sort,
        new ListQuery(page, size, search, direction));
  }

  @GetMapping("/workflows/{workflowId}/versions/{versionId}")
  WorkflowDefinitions.VersionDefinition version(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId) {
    return definitions.definition(actor(jwt), workflowId, versionId);
  }

  @GetMapping("/workflows/{workflowId}/versions")
  List<WorkflowDefinitions.VersionSummary> versions(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return definitions.versions(actor(jwt), workflowId, page, size);
  }

  @GetMapping("/workflows/{workflowId}/versions/{versionId}/operations")
  WorkflowDefinitions.TerminationImpact operations(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID workflowId,
      @PathVariable UUID versionId) {
    return definitions.operations(actor(jwt), workflowId, versionId);
  }
}
