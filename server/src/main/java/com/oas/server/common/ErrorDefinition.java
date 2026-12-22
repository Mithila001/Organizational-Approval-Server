package com.oas.server.common;

import org.springframework.http.HttpStatus;

/** A reusable, safe HTTP error definition owned by its domain. */
public record ErrorDefinition(String code, HttpStatus status, FailureKind kind, String detail) {
  public ErrorDefinition {
    if (code == null || code.isBlank() || status == null || kind == null || detail == null)
      throw new IllegalArgumentException(
          "Error definitions require a code, status, kind and detail");
  }

  public enum FailureKind {
    EXPECTED,
    TECHNICAL
  }
}
