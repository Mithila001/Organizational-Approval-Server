package com.oas.server.letter;

import com.oas.server.orchestration.GraphLetterActions;
import com.oas.server.workflow.definition.WorkflowGraph.Action;
import com.oas.server.workflow.execution.GraphExecution.Receipt;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1")
class GraphLetterActionController {
  record GraphAction(
      @NotNull UUID taskId,
      @NotNull UUID expectedRevisionId,
      @NotNull Action action,
      @Valid LetterController.Changes content,
      @Size(max = 1000) String reason) {}

  private final GraphLetterActions actions;

  GraphLetterActionController(GraphLetterActions actions) {
    this.actions = actions;
  }

  @io.swagger.v3.oas.annotations.media.Schema(name = "CreateLetter")
  record Create(
      @NotNull UUID workflowId, @Size(max = 250) String title, @Size(max = 100_000) String body) {}

  record Submit(
      @NotNull @PositiveOrZero Long expectedVersion,
      UUID entryId,
      @Size(max = 1000) String reason) {}

  @PostMapping("/letters")
  ResponseEntity<LetterService.GraphDraft> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Create request) {
    var draft =
        actions.createDraft(
            LetterController.actor(jwt),
            request.workflowId(),
            new LetterService.Content(
                request.title() == null ? "" : request.title(),
                request.body() == null ? "" : request.body(),
                List.of()));
    return ResponseEntity.created(URI.create("/api/v1/letters/" + draft.id())).body(draft);
  }

  @PutMapping("/letters/{letterId}/draft")
  LetterService.GraphDraft save(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @Valid @RequestBody LetterController.Save request) {
    return actions.saveDraft(
        LetterController.actor(jwt),
        letterId,
        request.expectedVersion(),
        new LetterService.Content(request.title(), request.body(), request.attachmentIds()));
  }

  record Resubmission(@NotNull UUID sourceRevisionId) {}

  @DeleteMapping("/letters/{letterId}")
  ResponseEntity<Void> delete(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @RequestParam @PositiveOrZero long expectedVersion) {
    actions.deleteDraft(LetterController.actor(jwt), letterId, expectedVersion);
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/letters/{letterId}/resubmissions")
  ResponseEntity<LetterService.GraphDraft> resubmit(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @Valid @RequestBody Resubmission request) {
    var draft =
        actions.resubmitDraft(LetterController.actor(jwt), letterId, request.sourceRevisionId());
    return ResponseEntity.created(URI.create("/api/v1/letters/" + draft.id())).body(draft);
  }

  @PostMapping("/letters/{letterId}/submit")
  Receipt submit(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @Valid @RequestBody Submit request) {
    return actions.submit(
        LetterController.actor(jwt),
        letterId,
        request.expectedVersion(),
        request.entryId(),
        request.reason());
  }

  @GetMapping("/me/workspaces/{workflowId}/entries")
  List<GraphLetterActions.Entry> entries(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID workflowId) {
    return actions.entries(LetterController.actor(jwt), workflowId);
  }

  @GetMapping("/letters/{letterId}/submission-options")
  List<GraphLetterActions.Entry> draftEntries(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID letterId) {
    return actions.draftEntries(LetterController.actor(jwt), letterId);
  }

  @PostMapping("/letters/{letterId}/actions")
  Receipt act(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @Valid @RequestBody GraphAction request) {
    return actions.act(
        LetterController.actor(jwt),
        letterId,
        request.taskId(),
        request.expectedRevisionId(),
        request.action(),
        request.content() == null ? null : request.content().snapshot(),
        request.reason());
  }
}
