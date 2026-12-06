package com.oas.server.common;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class AuthorizationGuard {
  private static final ErrorDefinition MAINTENANCE_MODE =
      new ErrorDefinition(
          "MAINTENANCE_MODE",
          org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
          ErrorDefinition.FailureKind.EXPECTED,
          "Organization reset is in progress; only protected recovery operations are available.");

  private final JdbcTemplate jdbc;

  public AuthorizationGuard(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  // ponytail: one global authorization guard serializes rare security changes; partition only if
  // measured contention requires it.
  public void acquire(boolean exclusive) {
    acquire(exclusive, false);
  }

  public void acquireForProfile() {
    acquire(false, true);
  }

  public void acquireForPasswordChange() {
    acquire(true, true);
  }

  private void acquire(boolean exclusive, boolean allowForcedChange) {
    lock(exclusive);
    if (!allowForcedChange) {
      Boolean resetting;
      try {
        resetting =
            jdbc.queryForObject(
                "SELECT setup_state IN ('RESETTING','RESET_FAILED') FROM organization_settings WHERE id=1",
                Boolean.class);
      } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
        throw new IllegalStateException("Organization settings are unavailable", missing);
      }
      if (Boolean.TRUE.equals(resetting)) throw new ContractProblem(MAINTENANCE_MODE);
    }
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
          SELECT EXISTS(SELECT 1 FROM live_accounts u
          WHERE u.id=? AND u.credential_version=?
            AND (? OR NOT u.must_change_password))
          """,
                  Boolean.class,
                  java.util.UUID.fromString(jwt.getSubject()),
                  version.intValue(),
                  allowForcedChange))) throw new com.oas.server.common.ForbiddenOperation();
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
