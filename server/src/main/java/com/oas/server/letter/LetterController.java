package com.oas.server.letter;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.oas.server.common.PageParameters;
import com.oas.server.media.MediaFiles;
import com.oas.server.orchestration.LetterLifecycle;
import com.oas.server.orchestration.LetterUploads;
import com.oas.server.workflow.execution.WorkflowExecution;
import com.oas.server.workflow.execution.WorkflowExecution.Decision;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/letters")
class LetterController {
  @Schema(name = "CreateLetter")
  record Create(@Size(max = 250) String title, @Size(max = 100_000) String body) {}

  record Save(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotNull @Size(max = 250) String title,
      @NotNull @Size(max = 100_000) String body,
      @NotNull List<@NotNull UUID> attachmentIds) {}

  record UploadForm(
      @Schema(type = "string", format = "binary", requiredMode = Schema.RequiredMode.REQUIRED)
          MultipartFile file) {}

  private final LetterService letters;
  private final LetterUploads uploads;
  private final LetterLifecycle lifecycle;

  LetterController(LetterService letters, LetterUploads uploads, LetterLifecycle lifecycle) {
    this.letters = letters;
    this.uploads = uploads;
    this.lifecycle = lifecycle;
  }

  @Operation(summary = "Create an independent Letter draft")
  @ApiResponse(responseCode = "201", description = "Draft created")
  @PostMapping
  ResponseEntity<LetterService.Detail> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Create request) {
    var draft = letters.create(actor(jwt), request.title(), request.body());
    return ResponseEntity.created(URI.create("/api/v1/letters/" + draft.id())).body(draft);
  }

  @Operation(summary = "List authorized Letters")
  @GetMapping
  LetterService.Page list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "accessible") LetterService.View view,
      @RequestParam(required = false) LetterService.State state,
      @io.swagger.v3.oas.annotations.Parameter(schema = @Schema(maxLength = 250))
          @RequestParam(required = false)
          String search,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "" + PageParameters.DEFAULT_SIZE) int size) {
    return letters.list(actor(jwt), view, state, search, page, size);
  }

  @Operation(summary = "Read a Letter and its current saved content")
  @GetMapping("/{letterId}")
  LetterService.Detail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID letterId) {
    return letters.get(actor(jwt), letterId);
  }

  @Operation(summary = "Replace the entire draft snapshot at the expected version")
  @PutMapping("/{letterId}/draft")
  LetterService.Detail save(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @Valid @RequestBody Save request) {
    return letters.save(
        actor(jwt),
        letterId,
        request.expectedVersion(),
        new LetterService.Content(request.title(), request.body(), request.attachmentIds()));
  }

  @Operation(
      summary = "Validate and stage one private attachment; scan when enabled",
      requestBody =
          @io.swagger.v3.oas.annotations.parameters.RequestBody(
              required = true,
              content =
                  @Content(
                      mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                      schema = @Schema(implementation = UploadForm.class))))
  @ApiResponse(responseCode = "201", description = "A validated attachment is staged")
  @ApiResponse(responseCode = "413", description = "Upload exceeds the size limit")
  @ApiResponse(responseCode = "415", description = "Unsupported multipart media type")
  @ApiResponse(responseCode = "422", description = "Invalid file or malware detected")
  @ApiResponse(responseCode = "429", description = "Upload rate limit exceeded")
  @ApiResponse(responseCode = "503", description = "Scanner or media storage unavailable")
  @PostMapping(path = "/{letterId}/uploads", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  ResponseEntity<MediaFiles.Upload> upload(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      MultipartHttpServletRequest multipart) {
    var upload = uploads.upload(actor(jwt), letterId, () -> oneFile(multipart));
    return ResponseEntity.created(
            URI.create("/api/v1/letters/" + letterId + "/uploads/" + upload.id()))
        .body(upload);
  }

  @Operation(summary = "Cancel an owned, unattached staged upload")
  @ApiResponse(responseCode = "204", description = "Upload cancelled")
  @DeleteMapping("/{letterId}/uploads/{fileId}")
  ResponseEntity<Void> cancel(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID letterId, @PathVariable UUID fileId) {
    uploads.cancel(actor(jwt), letterId, fileId);
    return ResponseEntity.noContent().build();
  }

  @Operation(summary = "Preview your own unexpired staged upload in this Letter")
  @ApiResponse(
      responseCode = "200",
      description = "Protected attachment bytes",
      content = {
        @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary")),
        @Content(mediaType = "image/png", schema = @Schema(type = "string", format = "binary")),
        @Content(
            mediaType = "application/pdf",
            schema = @Schema(type = "string", format = "binary"))
      })
  @GetMapping("/{letterId}/uploads/{fileId}")
  void preview(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @PathVariable UUID fileId,
      HttpServletResponse response)
      throws IOException {
    write(uploads.preview(actor(jwt), letterId, fileId), response);
  }

  @Operation(summary = "Download a current attachment through its Letter")
  @ApiResponse(
      responseCode = "200",
      description = "Protected attachment bytes",
      content = {
        @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary")),
        @Content(mediaType = "image/png", schema = @Schema(type = "string", format = "binary")),
        @Content(
            mediaType = "application/pdf",
            schema = @Schema(type = "string", format = "binary"))
      })
  @GetMapping("/{letterId}/attachments/{fileId}")
  void attachment(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @PathVariable UUID fileId,
      HttpServletResponse response)
      throws IOException {
    write(letters.openCurrent(actor(jwt), letterId, fileId), response);
  }

  @Operation(summary = "Read an attachment associated with an exact authorized revision")
  @ApiResponse(
      responseCode = "200",
      description = "Protected attachment bytes",
      content = {
        @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary")),
        @Content(mediaType = "image/png", schema = @Schema(type = "string", format = "binary")),
        @Content(
            mediaType = "application/pdf",
            schema = @Schema(type = "string", format = "binary"))
      })
  @GetMapping("/{letterId}/revisions/{revisionId}/attachments/{fileId}")
  void revisionAttachment(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @PathVariable UUID revisionId,
      @PathVariable UUID fileId,
      HttpServletResponse response)
      throws IOException {
    write(letters.openRevision(actor(jwt), letterId, revisionId, fileId), response);
  }

  record Submit(@NotNull UUID workflowId, @NotNull @PositiveOrZero Long expectedVersion) {}

  record Changes(
      @NotNull @Size(max = 250) String title,
      @NotNull @Size(max = 100_000) String body,
      @NotNull List<@NotNull UUID> attachmentIds) {
    LetterService.Content snapshot() {
      return new LetterService.Content(title, body, attachmentIds);
    }
  }

  record Review(
      @NotNull UUID expectedStepId, @NotNull UUID expectedRevisionId, @Valid Changes changes) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Reject(
      @NotNull UUID expectedStepId,
      @NotNull UUID expectedRevisionId,
      @NotBlank @Size(max = 1000) String reason) {}

  @Operation(summary = "Submit a draft to its current workflow route")
  @ApiResponse(responseCode = "409", description = "Stale draft or unavailable workflow")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Completed")
  @PostMapping("/{letterId}/submit")
  LetterService.Detail submit(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @Valid @RequestBody Submit request) {
    return lifecycle.submit(actor(jwt), letterId, request.workflowId(), request.expectedVersion());
  }

  @Operation(summary = "Verify the current non-root step with optional content changes")
  @ApiResponse(responseCode = "409", description = "Stale step or revision, or workflow blocked")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Completed")
  @PostMapping("/{letterId}/verify")
  LetterLifecycle.DecisionResult verify(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @Valid @RequestBody Review request) {
    return decide(jwt, letterId, Decision.VERIFY, request);
  }

  @Operation(summary = "Approve at the current root step with optional content changes")
  @ApiResponse(responseCode = "409", description = "Stale step or revision, or workflow blocked")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Completed")
  @PostMapping("/{letterId}/approve")
  LetterLifecycle.DecisionResult approve(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @Valid @RequestBody Review request) {
    return decide(jwt, letterId, Decision.APPROVE, request);
  }

  private LetterLifecycle.DecisionResult decide(
      Jwt jwt, UUID letter, Decision decision, Review request) {
    return lifecycle.decide(
        actor(jwt),
        letter,
        decision,
        request.expectedStepId(),
        request.expectedRevisionId(),
        request.changes() == null ? null : request.changes().snapshot(),
        null);
  }

  @Operation(
      summary = "Reject the current saved revision",
      description = "Additional editor fields are ignored.")
  @ApiResponse(responseCode = "409", description = "Stale step or revision, or workflow blocked")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "200",
      description = "Completed")
  @PostMapping("/{letterId}/reject")
  LetterLifecycle.DecisionResult reject(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @Valid @RequestBody Reject request) {
    return lifecycle.decide(
        actor(jwt),
        letterId,
        Decision.REJECT,
        request.expectedStepId(),
        request.expectedRevisionId(),
        null,
        request.reason());
  }

  @Operation(summary = "Create a correction draft linked to a readable rejected Letter")
  @ApiResponse(responseCode = "201", description = "Correction draft created")
  @PostMapping("/{letterId}/correct")
  ResponseEntity<LetterService.Detail> correct(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID letterId) {
    return copied(jwt, letterId, true);
  }

  @Operation(
      summary = "Copy the current saved content of a readable Letter into an independent draft")
  @ApiResponse(responseCode = "201", description = "Independent draft created")
  @PostMapping("/{letterId}/copy")
  ResponseEntity<LetterService.Detail> copy(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID letterId) {
    return copied(jwt, letterId, false);
  }

  private ResponseEntity<LetterService.Detail> copied(Jwt jwt, UUID letter, boolean correct) {
    var draft = lifecycle.copy(actor(jwt), letter, correct);
    return ResponseEntity.created(URI.create("/api/v1/letters/" + draft.id())).body(draft);
  }

  @Operation(summary = "List immutable revision summaries for a readable Letter")
  @GetMapping("/{letterId}/revisions")
  LetterService.RevisionPage revisions(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "" + PageParameters.DEFAULT_SIZE) int size) {
    return letters.revisions(actor(jwt), letterId, page, size);
  }

  @Operation(summary = "Read exact immutable revision content and attachment metadata")
  @GetMapping("/{letterId}/revisions/{revisionId}")
  LetterService.RevisionDetail revision(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @PathVariable UUID revisionId) {
    return letters.revision(actor(jwt), letterId, revisionId);
  }

  @Operation(summary = "Read resolved route, decisions, outcome and acknowledgement history")
  @GetMapping("/{letterId}/history")
  WorkflowExecution.History history(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID letterId) {
    return lifecycle.history(actor(jwt), letterId);
  }

  private static MultipartFile oneFile(MultipartHttpServletRequest request) {
    var entries = request.getMultiFileMap();
    var files = entries.get("file");
    try {
      if (entries.size() != 1
          || files == null
          || files.size() != 1
          || request.getParts().size() != 1)
        throw new IllegalArgumentException("Exactly one multipart file is required");
      return files.getFirst();
    } catch (IOException | ServletException e) {
      throw new IllegalArgumentException("Invalid multipart request", e);
    }
  }

  private static void write(MediaFiles.Download download, HttpServletResponse response)
      throws IOException {
    try (download) {
      var file = download.attachment();
      boolean pdf = file.mediaType().equals(MediaType.APPLICATION_PDF_VALUE);
      String extension =
          switch (file.mediaType()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "application/pdf" -> ".pdf";
            default -> throw new IllegalStateException("Unsupported stored media type");
          };
      response.setContentType(file.mediaType());
      response.setContentLengthLong(file.sizeBytes());
      response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
      response.setHeader("X-Content-Type-Options", "nosniff");
      response.setHeader(
          HttpHeaders.CONTENT_DISPOSITION,
          (pdf ? ContentDisposition.attachment() : ContentDisposition.inline())
              .filename("attachment-" + file.id() + extension)
              .build()
              .toString());
      download.input().transferTo(response.getOutputStream());
    }
  }

  static LetterService.Actor actor(Jwt jwt) {
    return new LetterService.Actor(
        UUID.fromString(jwt.getSubject()),
        ((Number) jwt.getClaims().get("credential_version")).intValue());
  }
}
