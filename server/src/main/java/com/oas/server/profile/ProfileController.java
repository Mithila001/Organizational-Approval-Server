package com.oas.server.profile;

import com.oas.server.media.MediaFiles;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1")
public class ProfileController {
  @Schema(name = "EmployeeProfilePatch")
  public record Patch(
      @NotNull @PositiveOrZero Long expectedVersion,
      @Size(min = 1, max = 250) String displayName,
      @Schema(
              description =
                  "Field UUIDs mapped to string, number, boolean or null values. Null clears an editable optional field; objects and arrays are rejected.")
          @Size(max = 100)
          Map<@NotNull UUID, Object> profileValues) {}

  @Schema(name = "ProfilePhotoUploadForm")
  public record ProfilePhotoUploadForm(
      @Schema(
              type = "string",
              format = "binary",
              requiredMode = Schema.RequiredMode.REQUIRED,
              description = "One JPEG or PNG photograph, validated and scanned before publication.")
          MultipartFile file) {}

  private final ProfileService profiles;
  private final ProfilePhotoService photos;

  public ProfileController(ProfileService profiles, ProfilePhotoService photos) {
    this.profiles = profiles;
    this.photos = photos;
  }

  @GetMapping("/me/profile")
  ProfileService.Profile own(@AuthenticationPrincipal Jwt jwt) {
    return profiles.get(actor(jwt), credentials(jwt), actor(jwt), false);
  }

  @PatchMapping("/me/profile")
  ProfileService.Profile ownPatch(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Patch body) {
    return patch(jwt, actor(jwt), body);
  }

  @GetMapping("/users/{userId}/profile")
  ProfileService.Profile get(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @RequestParam(defaultValue = "false") boolean includeRetained) {
    return profiles.get(actor(jwt), credentials(jwt), userId, includeRetained);
  }

  @PatchMapping("/users/{userId}/profile")
  ProfileService.Profile patch(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId, @Valid @RequestBody Patch body) {
    return profiles.patch(
        actor(jwt),
        credentials(jwt),
        userId,
        body.expectedVersion(),
        body.displayName(),
        body.profileValues());
  }

  /** Authorized form schema before an account exists; user.create covers its initial values. */
  @GetMapping("/users/profile-fields")
  List<ProfileFieldService.Field> creation(
      @AuthenticationPrincipal Jwt jwt, @RequestParam UUID roleId, @RequestParam UUID unitId) {
    return profiles.creationFields(actor(jwt), credentials(jwt), roleId, unitId);
  }

  @ApiResponse(
      responseCode = "200",
      description = "Private current photograph",
      content = {
        @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary")),
        @Content(mediaType = "image/png", schema = @Schema(type = "string", format = "binary"))
      })
  @GetMapping("/me/profile/photo")
  void ownPhoto(@AuthenticationPrincipal Jwt jwt, HttpServletResponse response) throws IOException {
    write(photos.open(actor(jwt), credentials(jwt), actor(jwt)), response);
  }

  @ApiResponse(
      responseCode = "200",
      description = "Private current photograph in the authorized target scope",
      content = {
        @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary")),
        @Content(mediaType = "image/png", schema = @Schema(type = "string", format = "binary"))
      })
  @GetMapping("/users/{userId}/profile/photo")
  void photo(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId, HttpServletResponse response)
      throws IOException {
    write(photos.open(actor(jwt), credentials(jwt), userId), response);
  }

  @Operation(
      summary = "Validate, scan and replace the authenticated account's photograph",
      requestBody =
          @io.swagger.v3.oas.annotations.parameters.RequestBody(
              required = true,
              content =
                  @Content(
                      mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                      schema = @Schema(implementation = ProfilePhotoUploadForm.class))))
  @ApiResponse(
      responseCode = "200",
      description = "Current photograph replaced",
      content =
          @Content(
              mediaType = MediaType.APPLICATION_JSON_VALUE,
              schema = @Schema(implementation = ProfilePhotoService.Photo.class)))
  @ApiResponse(responseCode = "409", description = "Stale account version")
  @ApiResponse(responseCode = "413", description = "Image exceeds the byte limit")
  @ApiResponse(responseCode = "415", description = "Only JPEG and PNG are permitted")
  @ApiResponse(responseCode = "422", description = "Invalid image or malware detected")
  @ApiResponse(responseCode = "429", description = "Upload rate limit exceeded")
  @ApiResponse(responseCode = "503", description = "Scanner, storage or maintenance unavailable")
  @PostMapping(value = "/me/profile/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  ProfilePhotoService.Photo ownReplace(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam @PositiveOrZero long expectedVersion,
      MultipartHttpServletRequest request) {
    return photos.replace(
        actor(jwt), credentials(jwt), actor(jwt), expectedVersion, () -> oneFile(request));
  }

  @Operation(
      summary = "Validate, scan and replace a photograph in the authorized target scope",
      requestBody =
          @io.swagger.v3.oas.annotations.parameters.RequestBody(
              required = true,
              content =
                  @Content(
                      mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                      schema = @Schema(implementation = ProfilePhotoUploadForm.class))))
  @ApiResponse(
      responseCode = "200",
      description = "Current photograph replaced",
      content =
          @Content(
              mediaType = MediaType.APPLICATION_JSON_VALUE,
              schema = @Schema(implementation = ProfilePhotoService.Photo.class)))
  @ApiResponse(responseCode = "409", description = "Stale account version")
  @ApiResponse(responseCode = "413", description = "Image exceeds the byte limit")
  @ApiResponse(responseCode = "415", description = "Only JPEG and PNG are permitted")
  @ApiResponse(responseCode = "422", description = "Invalid image or malware detected")
  @ApiResponse(responseCode = "429", description = "Upload rate limit exceeded")
  @ApiResponse(responseCode = "503", description = "Scanner, storage or maintenance unavailable")
  @PostMapping(
      value = "/users/{userId}/profile/photo",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  ProfilePhotoService.Photo replace(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @RequestParam @PositiveOrZero long expectedVersion,
      MultipartHttpServletRequest request) {
    return photos.replace(
        actor(jwt), credentials(jwt), userId, expectedVersion, () -> oneFile(request));
  }

  @DeleteMapping("/me/profile/photo")
  ProfilePhotoService.Photo ownRemove(
      @AuthenticationPrincipal Jwt jwt, @RequestParam @PositiveOrZero long expectedVersion) {
    return photos.remove(actor(jwt), credentials(jwt), actor(jwt), expectedVersion);
  }

  @DeleteMapping("/users/{userId}/profile/photo")
  ProfilePhotoService.Photo remove(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID userId,
      @RequestParam @PositiveOrZero long expectedVersion) {
    return photos.remove(actor(jwt), credentials(jwt), userId, expectedVersion);
  }

  static UUID actor(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }

  static int credentials(Jwt jwt) {
    Object value = jwt.getClaims().get("credential_version");
    if (!(value instanceof Number version)) throw new com.oas.server.common.ForbiddenOperation();
    return version.intValue();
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
    } catch (IOException error) {
      throw new java.io.UncheckedIOException(error);
    } catch (ServletException error) {
      throw new com.oas.server.common.InvalidInput(
          com.oas.server.common.CommonErrors.INVALID_MULTIPART_BODY, error);
    }
  }

  private static void write(MediaFiles.Download download, HttpServletResponse response)
      throws IOException {
    try (download) {
      var file = download.attachment();
      String extension =
          switch (file.mediaType()) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            default -> throw new IllegalStateException("Invalid profile photograph type");
          };
      response.setContentType(file.mediaType());
      response.setContentLengthLong(file.sizeBytes());
      response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
      response.setHeader("X-Content-Type-Options", "nosniff");
      response.setHeader(
          HttpHeaders.CONTENT_DISPOSITION,
          ContentDisposition.inline().filename("profile-photo" + extension).build().toString());
      download.input().transferTo(response.getOutputStream());
    }
  }
}
