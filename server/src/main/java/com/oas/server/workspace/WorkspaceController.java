package com.oas.server.workspace;

import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.letter.LetterService;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/me/workspaces")
class WorkspaceController {
  private final WorkspaceReader reader;

  WorkspaceController(WorkspaceReader reader) {
    this.reader = reader;
  }

  @Operation(
      summary = "List personal workflow identities across current, draining and historical work")
  @GetMapping
  PageResult<WorkspaceReader.Workspace> list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "name") String sort,
      @RequestParam(defaultValue = "ASC") ListQuery.Direction direction,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return reader.workspaces(
        new LetterService.Actor(
            UUID.fromString(jwt.getSubject()),
            ((Number) jwt.getClaims().get("credential_version")).intValue()),
        new ListQuery(page, size, search, direction),
        sort);
  }

  @io.swagger.v3.oas.annotations.media.Schema(name = "DefaultWorkflowChoice")
  public record DefaultWorkflowChoice(UUID defaultWorkflowId) {}

  @Operation(summary = "Get the optional personal default workflow; clear inaccessible defaults")
  @GetMapping("/default")
  WorkspaceReader.DefaultWorkflowPreference defaultWorkflow(@AuthenticationPrincipal Jwt jwt) {
    return reader.defaultWorkflow(actor(jwt));
  }

  @Operation(summary = "Set or clear the personal default workflow")
  @PutMapping("/default")
  WorkspaceReader.DefaultWorkflowPreference setDefaultWorkflow(
      @AuthenticationPrincipal Jwt jwt, @RequestBody DefaultWorkflowChoice choice) {
    return reader.setDefaultWorkflow(actor(jwt), choice.defaultWorkflowId());
  }

  private static LetterService.Actor actor(Jwt jwt) {
    return new LetterService.Actor(
        UUID.fromString(jwt.getSubject()),
        ((Number) jwt.getClaims().get("credential_version")).intValue());
  }

}
