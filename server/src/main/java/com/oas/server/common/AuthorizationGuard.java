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
    acquire(exclusive, false);
  }

  public void acquireForPasswordChange() {
    acquire(true, true);
  }

  private void acquire(boolean exclusive, boolean allowForcedChange) {
    lock(exclusive);
    var authentication =
        org.springframework.security.core.context.SecurityContextHolder.getContext()
            .getAuthentication();
    if (authentication
        instanceof
        org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
            token) {
      var jwt = token.getToken();
      Object claim = jwt.getClaims().get("credential_version");
      if (!(claim instanceof Number version)
          || !Boolean.TRUE.equals(
              jdbc.queryForObject(
                  """
          SELECT EXISTS(SELECT 1 FROM users u JOIN roles r ON r.id=u.role_id
          JOIN organizational_units o ON o.id=u.unit_id
          WHERE u.id=? AND u.credential_version=? AND u.account_status='ACTIVE'
            AND (? OR NOT u.must_change_password) AND r.active AND o.active)
          """,
                  Boolean.class,
                  java.util.UUID.fromString(jwt.getSubject()),
                  version.intValue(),
                  allowForcedChange))) throw new SecurityException("Inactive actor");
    }
  }

  public void lock(boolean exclusive) {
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
