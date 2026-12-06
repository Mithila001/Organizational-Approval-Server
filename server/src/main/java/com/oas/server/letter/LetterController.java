package com.oas.server.letter;

import com.oas.server.common.ListQuery;
import com.oas.server.common.PageParameters;
import com.oas.server.common.PageResult;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.orchestration.LetterUploads;
import com.oas.server.workspace.WorkspaceReader;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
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
  private final WorkspaceReader reader;

  LetterController(LetterService letters, LetterUploads uploads, WorkspaceReader reader) {
    this.letters = letters;
    this.uploads = uploads;
    this.reader = reader;
  }

  @Operation(summary = "List authorized Letters")
  @GetMapping
  PageResult<WorkspaceReader.Letter> list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam UUID workflowId,
      @RequestParam(required = false) WorkspaceReader.Relationship relationship,
      @RequestParam(required = false) WorkspaceReader.State state,
      @RequestParam(required = false)
          @org.springframework.format.annotation.DateTimeFormat(
              iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false)
          @org.springframework.format.annotation.DateTimeFormat(
              iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @io.swagger.v3.oas.annotations.Parameter(schema = @Schema(maxLength = 250))
          @RequestParam(required = false)
          String search,
      @RequestParam(defaultValue = "createdAt") String sort,
      @RequestParam(defaultValue = "DESC") ListQuery.Direction direction,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "" + PageParameters.DEFAULT_SIZE) int size) {
    return reader.letters(
        actor(jwt),
        workflowId,
        relationship,
        state,
        from,
        to,
        new ListQuery(page, size, search, direction),
        sort);
  }

  @Operation(summary = "Read a Letter and its current saved content")
  @GetMapping("/{letterId}")
  LetterService.Detail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID letterId) {
    requireGraphLetter(letterId);
    return letters.get(actor(jwt), letterId);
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
      @RequestParam(required = false) UUID taskId,
      @RequestParam(required = false) UUID expectedRevisionId,
      MultipartHttpServletRequest multipart) {
    requireGraphLetter(letterId);
    var upload =
        uploads.upload(actor(jwt), letterId, taskId, expectedRevisionId, () -> oneFile(multipart));
    return ResponseEntity.created(
            URI.create("/api/v1/letters/" + letterId + "/uploads/" + upload.id()))
        .body(upload);
  }

  @Operation(summary = "Cancel an owned, unattached staged upload")
  @ApiResponse(responseCode = "204", description = "Upload cancelled")
  @DeleteMapping("/{letterId}/uploads/{fileId}")
  ResponseEntity<Void> cancel(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @PathVariable UUID fileId,
      @RequestParam(required = false) UUID taskId,
      @RequestParam(required = false) UUID expectedRevisionId) {
    requireGraphLetter(letterId);
    uploads.cancel(actor(jwt), letterId, fileId, taskId, expectedRevisionId);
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
      @RequestParam(required = false) UUID taskId,
      @RequestParam(required = false) UUID expectedRevisionId,
      HttpServletResponse response)
      throws IOException {
    requireGraphLetter(letterId);
    write(uploads.preview(actor(jwt), letterId, fileId, taskId, expectedRevisionId), response);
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
    requireGraphLetter(letterId);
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
    requireGraphLetter(letterId);
    write(letters.openRevision(actor(jwt), letterId, revisionId, fileId), response);
  }

  record Changes(
      @NotNull @Size(max = 250) String title,
      @NotNull @Size(max = 100_000) String body,
      @NotNull List<@NotNull UUID> attachmentIds) {
    LetterService.Content snapshot() {
      return new LetterService.Content(title, body, attachmentIds);
    }
  }

  @Operation(summary = "List immutable revision summaries for a readable Letter")
  @GetMapping("/{letterId}/revisions")
  LetterService.RevisionPage revisions(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "" + PageParameters.DEFAULT_SIZE) int size) {
    requireGraphLetter(letterId);
    return letters.revisions(actor(jwt), letterId, page, size);
  }

  @Operation(summary = "Read exact immutable revision content and attachment metadata")
  @GetMapping("/{letterId}/revisions/{revisionId}")
  LetterService.RevisionDetail revision(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @PathVariable UUID revisionId) {
    requireGraphLetter(letterId);
    return letters.revision(actor(jwt), letterId, revisionId);
  }

  @Operation(summary = "Read resolved route, decisions, outcome and acknowledgement history")
  @GetMapping("/{letterId}/history")
  PageResult<WorkspaceReader.HistoryEvent> history(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "DESC") ListQuery.Direction direction,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    requireGraphLetter(letterId);
    return reader.history(actor(jwt), letterId, new ListQuery(page, size, search, direction));
  }

  @Operation(summary = "List own received references, preserving original revision and status")
  @GetMapping("/{letterId}/deliveries")
  PageResult<WorkspaceReader.Receipt> deliveries(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "deliveredAt") String sort,
      @RequestParam(defaultValue = "DESC") ListQuery.Direction direction,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    requireGraphLetter(letterId);
    return reader.deliveries(
        actor(jwt), letterId, new ListQuery(page, size, search, direction), sort);
  }

  @Operation(summary = "Read an exact received reference; snapshots never follow later revisions")
  @GetMapping("/{letterId}/deliveries/{deliveryId}")
  WorkspaceReader.DeliveryDetail delivery(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID letterId,
      @PathVariable UUID deliveryId) {
    requireGraphLetter(letterId);
    return reader.delivery(actor(jwt), letterId, deliveryId);
  }

  private static MultipartFile oneFile(MultipartHttpServletRequest request) {
    var entries = request.getMultiFileMap();
    var files = entries.get("file");
    try {
      if (entries.size() != 1
          || files == null
          || files.size() != 1
          || request.getParts().size() != 1)
        throw new com.oas.server.common.InvalidInput(
            com.oas.server.common.CommonErrors.INVALID_MULTIPART_COUNT);
      return files.getFirst();
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    } catch (ServletException e) {
      throw new com.oas.server.common.InvalidInput(
          com.oas.server.common.CommonErrors.INVALID_MULTIPART_BODY, e);
    }
  }

  private void requireGraphLetter(UUID letterId) {
    if (!letters.isGraphLetter(letterId)) throw MediaProblem.missing();
  }

  static void write(MediaFiles.Download download, HttpServletResponse response) throws IOException {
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
