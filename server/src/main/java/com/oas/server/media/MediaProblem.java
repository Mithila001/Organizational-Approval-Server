package com.oas.server.media;

import org.springframework.http.HttpStatus;

public class MediaProblem extends RuntimeException {
  public final HttpStatus status;
  public final String code;

  public MediaProblem(HttpStatus status, String code, String message) {
    super(message);
    this.status = status;
    this.code = code;
  }

  public MediaProblem(HttpStatus status, String code, String message, Throwable cause) {
    super(message, cause);
    this.status = status;
    this.code = code;
  }

  public static MediaProblem missing() {
    return new MediaProblem(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found.");
  }

  static MediaProblem unavailable() {
    return new MediaProblem(
        HttpStatus.SERVICE_UNAVAILABLE, "SCANNER_UNAVAILABLE", "Scanning is unavailable.");
  }

  static MediaProblem unavailable(Throwable cause) {
    return new MediaProblem(
        HttpStatus.SERVICE_UNAVAILABLE, "SCANNER_UNAVAILABLE", "Scanning is unavailable.", cause);
  }

  static MediaProblem storageUnavailable() {
    return new MediaProblem(
        HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE", "Media storage is unavailable.");
  }

  static MediaProblem storageUnavailable(Throwable cause) {
    return new MediaProblem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "STORAGE_UNAVAILABLE",
        "Media storage is unavailable.",
        cause);
  }

  static MediaProblem invalid() {
    return new MediaProblem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "INVALID_FILE",
        "File content is invalid or violates the media policy.");
  }

  static MediaProblem tooLarge() {
    return new MediaProblem(
        HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "The upload exceeds the permitted size.");
  }

  static MediaProblem unsupported() {
    return new MediaProblem(
        HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Use a JPEG, PNG or PDF.");
  }
}
