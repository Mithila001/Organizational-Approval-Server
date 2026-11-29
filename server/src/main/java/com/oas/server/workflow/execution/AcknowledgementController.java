package com.oas.server.workflow.execution;

import com.oas.server.common.PageParameters;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.orchestration.LetterLifecycle;
import com.oas.server.workflow.execution.WorkflowExecution.Acknowledgement;
import com.oas.server.workflow.execution.WorkflowExecution.AcknowledgementPage;
import com.oas.server.workflow.execution.WorkflowExecution.Policy;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1")
class AcknowledgementController {
  record Update(
      @NotNull Boolean requireRejectionAck,
      @NotNull Boolean requireApprovalAck,
      @NotBlank @Size(max = 1000) String reason) {}

  private final LetterLifecycle lifecycle;

  AcknowledgementController(LetterLifecycle lifecycle) {
    this.lifecycle = lifecycle;
  }

  @Operation(summary = "List current outstanding acknowledgements or those personally completed")
  @GetMapping("/me/acknowledgements")
  AcknowledgementPage list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "false") boolean completed,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "" + PageParameters.DEFAULT_SIZE) int size) {
    return lifecycle.acknowledgements(actor(jwt), completed, page, size);
  }

  @Operation(summary = "Complete an outstanding acknowledgement as its current eligible occupant")
  @PostMapping("/acknowledgements/{ackId}/complete")
  Acknowledgement complete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ackId) {
    return lifecycle.complete(actor(jwt), ackId);
  }

  @Operation(summary = "Read acknowledgement policy as Super User")
  @GetMapping("/settings/acknowledgement-policy")
  Policy policy(@AuthenticationPrincipal Jwt jwt) {
    return lifecycle.policy(actor(jwt));
  }

  @Operation(summary = "Change acknowledgement policy for future outcomes as Super User")
  @PutMapping("/settings/acknowledgement-policy")
  Policy update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Update request) {
    return lifecycle.setPolicy(
        actor(jwt),
        new Policy(request.requireRejectionAck(), request.requireApprovalAck()),
        request.reason());
  }

  private static Actor actor(Jwt jwt) {
    return new Actor(
        UUID.fromString(jwt.getSubject()),
        ((Number) jwt.getClaims().get("credential_version")).intValue());
  }
}
