package com.oas.server.common;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;

public final class UniqueConstraintErrors {
  private static final ErrorDefinition DUPLICATE_USERNAME =
      createDefinition(
          "DUPLICATE_USERNAME", "This username is already in use. Choose another username.");
  private static final ErrorDefinition DUPLICATE_UNIT_NAME =
      createDefinition(
          "DUPLICATE_UNIT_NAME", "A unit with this name already exists. Choose another name.");
  private static final ErrorDefinition DUPLICATE_ROLE_KEY =
      createDefinition(
          "DUPLICATE_ROLE_KEY", "This role key is already in use. Choose another key.");
  private static final ErrorDefinition DUPLICATE_PROFILE_FIELD_KEY =
      createDefinition(
          "DUPLICATE_PROFILE_FIELD_KEY",
          "This profile field key is already in use. Choose another key.");

  private UniqueConstraintErrors() {}

  public static ContractProblem translate(Throwable failure, String constraint) {
    Throwable cause = failure;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
      if (cause instanceof org.postgresql.util.PSQLException sql
          && "23505".equals(sql.getSQLState())
          && sql.getServerErrorMessage() != null
          && constraint.equals(sql.getServerErrorMessage().getConstraint())) {
        var definition = definition(constraint);
        return new ContractProblem(
            definition,
            Map.of(
                "errors",
                List.of(
                    Map.of(
                        "field", field(constraint),
                        "code", definition.code(),
                        "detail", definition.detail()))),
            failure);
      }
    }
    return null;
  }

  private static ErrorDefinition definition(String constraint) {
    return switch (constraint) {
      case "users_username" -> DUPLICATE_USERNAME;
      case "units_name" -> DUPLICATE_UNIT_NAME;
      case "roles_role_key_key" -> DUPLICATE_ROLE_KEY;
      case "profile_field_definitions_field_key_key" -> DUPLICATE_PROFILE_FIELD_KEY;
      default -> throw new IllegalArgumentException("Unsupported unique constraint");
    };
  }

  private static String field(String constraint) {
    return switch (constraint) {
      case "users_username" -> "username";
      case "units_name" -> "name";
      case "roles_role_key_key" -> "key";
      case "profile_field_definitions_field_key_key" -> "definition.key";
      default -> throw new IllegalArgumentException("Unsupported unique constraint");
    };
  }

  private static ErrorDefinition createDefinition(String code, String detail) {
    return new ErrorDefinition(
        code, HttpStatus.CONFLICT, ErrorDefinition.FailureKind.EXPECTED, detail);
  }
}
