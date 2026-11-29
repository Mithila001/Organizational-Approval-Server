package com.oas.server.letter;

import com.oas.server.common.PageParameters;
import com.oas.server.media.MediaFiles;
import com.oas.server.orchestration.LetterUploads;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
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

@RestController
@RequestMapping("/api/v1/letters")
class LetterController {
  record Create(@Size(max = 250) String title, @Size(max = 100_000) String body) {}

  record Save(
      @NotNull @PositiveOrZero Long expectedVersion,
      @NotNull @Size(max = 250) String title,
      @NotNull @Size(max = 100_000) String body,
      @NotNull List<@NotNull UUID> attachmentIds) {}

  record UploadForm(@Schema(type = "string", format = "binary") MultipartFile file) {}

  private final LetterService letters;
  private final LetterUploads uploads;

  LetterController(LetterService letters, LetterUploads uploads) {
    this.letters = letters;
    this.uploads = uploads;
  }

  @Operation(summary = "Create an independent Letter draft")
  @ApiResponse(responseCode = "201", description = "Draft created")
  @PostMapping
  ResponseEntity<LetterService.Detail> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Create request) {
    var draft = letters.create(actor(jwt), request.title(), request.body());
    return ResponseEntity.created(URI.create("/api/v1/letters/" + draft.id())).body(draft);
  }

  @Operation(summary = "List authorized Letters; only authored drafts are available in Phase 04")
  @GetMapping
  LetterService.Page list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "accessible") LetterService.View view,
      @RequestParam(required = false) LetterService.State state,
      @RequestParam(required = false) String search,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "" + PageParameters.DEFAULT_SIZE) int size) {
    return letters.list(actor(jwt), view, state, search, page, size);
  }

  @Operation(summary = "Read an authored Letter draft")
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
      summary = "Validate, scan, and stage one private attachment",
      requestBody =
          @io.swagger.v3.oas.annotations.parameters.RequestBody(
              required = true,
              content =
                  @Content(
                      mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                      schema = @Schema(implementation = UploadForm.class))))
  @ApiResponse(responseCode = "201", description = "A clean attachment is staged")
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

  @Operation(summary = "Preview your own unexpired staged upload in this draft")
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

  @Operation(summary = "Historical attachment access begins in Phase 05")
  @ApiResponse(
      responseCode = "404",
      description = "Submitted Letter access is unavailable in Phase 04")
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

  private static LetterService.Actor actor(Jwt jwt) {
    return new LetterService.Actor(
        UUID.fromString(jwt.getSubject()),
        ((Number) jwt.getClaims().get("credential_version")).intValue());
  }
}
