package com.oas.server.user;

import com.oas.server.common.ErrorDefinition;
import org.springframework.http.HttpStatus;

/** Safe input and lifecycle errors for identity administration. */
final class IdentityAdminErrorDefinitions {
  static final ErrorDefinition HR_UNIT_PROTECTED = conflict("The HR unit cannot be retired");
  static final ErrorDefinition UNIT_IN_USE =
      conflict("Unit assigned to active users cannot be retired");
  static final ErrorDefinition PROTECTED_ROLE_KEY = invalid("Protected role key");
  static final ErrorDefinition PROTECTED_ROLE = conflict("Protected role cannot be retired");
  static final ErrorDefinition ROLE_IN_USE =
      conflict("Role assigned to active users cannot be retired");
  static final ErrorDefinition ROLE_UNAVAILABLE = invalid("Role unavailable");
  static final ErrorDefinition UNIT_UNAVAILABLE = invalid("Unit unavailable");
  static final ErrorDefinition PROTECTED_GRANTS = invalid("Protected grants are fixed");
  static final ErrorDefinition DUPLICATE_PERMISSION = invalid("Duplicate permission");
  static final ErrorDefinition PERMISSION_UNAVAILABLE = invalid("Permission unavailable");
  static final ErrorDefinition PERMISSION_NOT_GRANTABLE =
      invalid("Permission not individually grantable");
  static final ErrorDefinition REVIEW_CAPABILITY_REQUIRED =
      conflict("Grant change removes required review capability");
  static final ErrorDefinition ACKNOWLEDGEMENT_CAPABILITY_REQUIRED =
      conflict("Grant change removes required acknowledgement capability");
  static final ErrorDefinition TARGET_NOT_HR = invalid("Target is not HR");
  static final ErrorDefinition INVALID_SCOPE = invalid("Invalid scope");
  static final ErrorDefinition SELECTED_SCOPE_REQUIRES_UNITS =
      invalid("Selected scope must include units");
  static final ErrorDefinition ALL_UNITS_SCOPE_HAS_NO_UNITS =
      invalid("All-units scope has no unit list");
  static final ErrorDefinition DUPLICATE_SCOPE_UNIT = invalid("Duplicate unit");
  static final ErrorDefinition SCOPE_UNIT_UNAVAILABLE =
      invalid("Scope contains an unavailable unit");
  static final ErrorDefinition PASSWORD_LENGTH =
      invalid("Password length must be 12 to 128 characters");
  static final ErrorDefinition ROLE_MEMBERSHIP_CONFLICT =
      conflict("Role change would invalidate an active workflow membership");
  static final ErrorDefinition LAST_SUPER_USER = conflict("Cannot disable the last Super User");
  static final ErrorDefinition ACCOUNT_ASSIGNMENT_UNAVAILABLE =
      invalid("Account role or unit is inactive");
  static final ErrorDefinition ACCOUNT_CANNOT_RESET = conflict("Account cannot be reset");
  static final ErrorDefinition VALUE_REQUIRED = invalid("Value cannot be blank");

  private IdentityAdminErrorDefinitions() {}

  private static ErrorDefinition invalid(String detail) {
    return new ErrorDefinition(
        "INVALID_REQUEST", HttpStatus.BAD_REQUEST, ErrorDefinition.FailureKind.EXPECTED, detail);
  }

  private static ErrorDefinition conflict(String detail) {
    return new ErrorDefinition(
        "INVALID_STATE", HttpStatus.BAD_REQUEST, ErrorDefinition.FailureKind.EXPECTED, detail);
  }
}
