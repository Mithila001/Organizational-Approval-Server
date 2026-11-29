package com.oas.server.letter;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/me/work-queue")
class WorkQueueController {
  private final LetterService letters;

  WorkQueueController(LetterService letters) {
    this.letters = letters;
  }

  @Operation(summary = "List own current draft, review or acknowledgement work")
  @GetMapping
  LetterService.WorkPage list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam LetterService.WorkKind kind,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return letters.work(LetterController.actor(jwt), kind, page, size);
  }

  @Operation(summary = "Count all authorized work by category")
  @GetMapping("/counts")
  LetterService.WorkCounts counts(@AuthenticationPrincipal Jwt jwt) {
    return letters.workCounts(LetterController.actor(jwt));
  }
}
