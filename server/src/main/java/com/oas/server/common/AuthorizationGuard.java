package com.oas.server.common;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class AuthorizationGuard {
  private final JdbcTemplate jdbc;

  public AuthorizationGuard(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  // ponytail: one global authorization guard serializes rare security changes; partition only if
  // measured contention requires it.
  public void acquire(boolean exclusive) {
    if (!TransactionSynchronizationManager.isActualTransactionActive())
      throw new IllegalStateException("Transaction required");
    jdbc.execute("SET LOCAL lock_timeout = '3s'");
    jdbc.queryForObject(
        exclusive
            ? "SELECT pg_advisory_xact_lock(5711202501)"
            : "SELECT pg_advisory_xact_lock_shared(5711202501)",
        Object.class);
  }
}
