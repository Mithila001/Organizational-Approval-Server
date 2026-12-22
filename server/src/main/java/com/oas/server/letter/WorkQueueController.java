package com.oas.server.letter;

import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.workspace.WorkspaceReader;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/me/work-queue")
class WorkQueueController {
  private final WorkspaceReader reader;

  WorkQueueController(WorkspaceReader reader) {
    this.reader = reader;
  }

  @Operation(summary = "List all own responsibilities in a workflow; kind is optional")
  @GetMapping
  PageResult<WorkspaceReader.Work> list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam UUID workflowId,
      @RequestParam(required = false) WorkspaceReader.Kind kind,
      @RequestParam(required = false) WorkspaceReader.Availability availability,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "createdAt") String sort,
      @RequestParam(defaultValue = "DESC") ListQuery.Direction direction,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return reader.queue(
        LetterController.actor(jwt),
        workflowId,
        kind,
        availability,
        new ListQuery(page, size, search, direction),
        sort);
  }

  @Operation(
      summary = "Count the same authorized workspace responsibilities and filters as the queue")
  @GetMapping("/counts")
  WorkspaceReader.Counts counts(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam UUID workflowId,
      @RequestParam(required = false) WorkspaceReader.Kind kind,
      @RequestParam(required = false) WorkspaceReader.Availability availability,
      @RequestParam(required = false) String search) {
    return reader.counts(
        LetterController.actor(jwt),
        workflowId,
        kind,
        availability,
        new ListQuery(0, 20, search, ListQuery.Direction.DESC));
  }
}
