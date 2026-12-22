package com.oas.server.user;

import com.oas.server.common.ErrorDefinition;
import org.springframework.http.HttpStatus;

final class IdentityErrorDefinitions {
  static final ErrorDefinition INVALID_DELEGATION_TARGET =
      invalid("The delegation target is invalid.");
  static final ErrorDefinition INVALID_DELEGATION_PERMISSION =
      invalid("The delegation permission is invalid.");
  static final ErrorDefinition INVALID_DELEGATION_EFFECT =
      invalid("The delegation effect is not allowed for this configuration.");
  static final ErrorDefinition INVALID_SCOPE_MODE =
      invalidScope("Selected IDs do not match scope mode.");
  static final ErrorDefinition INVALID_SCOPE_WORKFLOW = invalidScope("Invalid workflow scope.");
  static final ErrorDefinition INVALID_CAPABILITY =
      new ErrorDefinition(
          "INVALID_CAPABILITY",
          HttpStatus.BAD_REQUEST,
          ErrorDefinition.FailureKind.EXPECTED,
          "Invalid capability.");
  static final ErrorDefinition PROTECTED_TARGET =
      new ErrorDefinition(
          "PROTECTED_TARGET",
          HttpStatus.FORBIDDEN,
          ErrorDefinition.FailureKind.EXPECTED,
          "Protected target.");

  private IdentityErrorDefinitions() {}

  private static ErrorDefinition invalid(String detail) {
    return new ErrorDefinition(
        "INVALID_REQUEST", HttpStatus.BAD_REQUEST, ErrorDefinition.FailureKind.EXPECTED, detail);
  }

  private static ErrorDefinition invalidScope(String detail) {
    return new ErrorDefinition(
        "INVALID_SCOPE", HttpStatus.BAD_REQUEST, ErrorDefinition.FailureKind.EXPECTED, detail);
  }
}
