package com.oas.server.common;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SafeFailureSummaryTest {
  @Test
  void retainsBoundedDiagnosticTypesWithoutExceptionMessages() {
    var cause = new java.sql.SQLException("private SQL value", "23505");
    var failure = new IllegalStateException("private request value", cause);

    String summary = SafeFailureSummary.format(failure);

    assertTrue(summary.contains(IllegalStateException.class.getName()));
    assertTrue(summary.contains("SQLSTATE=23505"));
    assertFalse(summary.contains("private request value"));
    assertFalse(summary.contains("private SQL value"));
  }
}
