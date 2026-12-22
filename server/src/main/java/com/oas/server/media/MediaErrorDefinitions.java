package com.oas.server.media;

import com.oas.server.common.ErrorDefinition;
import org.springframework.http.HttpStatus;

final class MediaErrorDefinitions {
  static final ErrorDefinition RESOURCE_NOT_FOUND =
      expected("RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND, "Resource not found.");
  static final ErrorDefinition SCANNER_UNAVAILABLE =
      expected("SCANNER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, "Scanning is unavailable.");
  static final ErrorDefinition STORAGE_UNAVAILABLE =
      expected(
          "STORAGE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, "Media storage is unavailable.");
  static final ErrorDefinition INVALID_FILE =
      expected(
          "INVALID_FILE",
          HttpStatus.UNPROCESSABLE_CONTENT,
          "File content is invalid or violates the media policy.");
  static final ErrorDefinition FILE_TOO_LARGE =
      expected(
          "FILE_TOO_LARGE", HttpStatus.CONTENT_TOO_LARGE, "The upload exceeds the permitted size.");
  static final ErrorDefinition UNSUPPORTED_MEDIA_TYPE =
      expected(
          "UNSUPPORTED_MEDIA_TYPE", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Use a JPEG, PNG or PDF.");
  static final ErrorDefinition MAINTENANCE_ACTIVE =
      expected(
          "MAINTENANCE_ACTIVE",
          HttpStatus.SERVICE_UNAVAILABLE,
          "Media writes are unavailable during maintenance.");
  static final ErrorDefinition MALWARE_DETECTED =
      expected(
          "MALWARE_DETECTED",
          HttpStatus.UNPROCESSABLE_CONTENT,
          "The file was rejected by scanning.");
  static final ErrorDefinition PHOTO_UNSUPPORTED =
      expected(
          "UNSUPPORTED_MEDIA_TYPE",
          HttpStatus.UNSUPPORTED_MEDIA_TYPE,
          "Use a JPEG or PNG photograph.");
  static final ErrorDefinition RATE_LIMITED =
      expected("RATE_LIMITED", HttpStatus.TOO_MANY_REQUESTS, "Try again later.");

  private MediaErrorDefinitions() {}

  private static ErrorDefinition expected(String code, HttpStatus status, String detail) {
    return new ErrorDefinition(code, status, ErrorDefinition.FailureKind.EXPECTED, detail);
  }
}
