package com.oas.server.common;

import org.springframework.http.HttpStatus;

/** Common privacy-preserving failures shared by domain boundaries. */
public final class CommonErrors {
  public static final ErrorDefinition FORBIDDEN =
      new ErrorDefinition(
          "FORBIDDEN", HttpStatus.FORBIDDEN, ErrorDefinition.FailureKind.EXPECTED, "Access denied");
  public static final ErrorDefinition RESOURCE_NOT_FOUND =
      new ErrorDefinition(
          "RESOURCE_NOT_FOUND",
          HttpStatus.NOT_FOUND,
          ErrorDefinition.FailureKind.EXPECTED,
          "Resource not found");
  public static final ErrorDefinition INVALID_MULTIPART_COUNT =
      new ErrorDefinition(
          "INVALID_MULTIPART_REQUEST",
          HttpStatus.BAD_REQUEST,
          ErrorDefinition.FailureKind.EXPECTED,
          "Exactly one multipart file is required");
  public static final ErrorDefinition INVALID_MULTIPART_BODY =
      new ErrorDefinition(
          "INVALID_MULTIPART_REQUEST",
          HttpStatus.BAD_REQUEST,
          ErrorDefinition.FailureKind.EXPECTED,
          "Invalid multipart request");

  private CommonErrors() {}
}
