package com.oas.server.media;

import com.oas.server.common.ErrorDefinition;
import org.springframework.http.HttpStatus;

public class MediaProblem extends RuntimeException {
  public final HttpStatus status;
  public final String code;
  private final ErrorDefinition definition;

  public MediaProblem(ErrorDefinition definition) {
    this(definition, null);
  }

  public MediaProblem(ErrorDefinition definition, Throwable cause) {
    super(definition.detail(), cause);
    this.definition = definition;
    this.status = definition.status();
    this.code = definition.code();
  }

  public ErrorDefinition definition() {
    return definition;
  }

  public static MediaProblem missing() {
    return new MediaProblem(MediaErrorDefinitions.RESOURCE_NOT_FOUND);
  }

  static MediaProblem unavailable() {
    return new MediaProblem(MediaErrorDefinitions.SCANNER_UNAVAILABLE);
  }

  static MediaProblem unavailable(Throwable cause) {
    return new MediaProblem(MediaErrorDefinitions.SCANNER_UNAVAILABLE, cause);
  }

  static MediaProblem storageUnavailable() {
    return new MediaProblem(MediaErrorDefinitions.STORAGE_UNAVAILABLE);
  }

  static MediaProblem storageUnavailable(Throwable cause) {
    return new MediaProblem(MediaErrorDefinitions.STORAGE_UNAVAILABLE, cause);
  }

  static MediaProblem invalid() {
    return new MediaProblem(MediaErrorDefinitions.INVALID_FILE);
  }

  static MediaProblem tooLarge() {
    return new MediaProblem(MediaErrorDefinitions.FILE_TOO_LARGE);
  }

  static MediaProblem unsupported() {
    return new MediaProblem(MediaErrorDefinitions.UNSUPPORTED_MEDIA_TYPE);
  }
}
