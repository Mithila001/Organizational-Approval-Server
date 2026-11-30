package com.oas.server.user;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AuthorizationPolicy;
import com.oas.server.security.ProtectedOperation;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SetupStatusService {
  public record Status(
      String state,
      String organizationName,
      boolean demoDesignation,
      long version,
      long policyRevision,
      OffsetDateTime finalizedAt,
      boolean readinessAvailable) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;

  public SetupStatusService(JdbcTemplate jdbc, AuthorizationGuard guard) {
    this.jdbc = jdbc;
    this.guard = guard;
  }

  @Transactional
  public Status status(UUID actor) {
    guard.acquire(false);
    AuthorizationPolicy.requireProtected(
        new AccountAuthorityReader(jdbc).read(actor), ProtectedOperation.SETUP);
    return jdbc.queryForObject(
        """
        SELECT setup_state,organization_name,demo_designation,version,policy_revision,finalized_at
        FROM organization_settings WHERE id=1
        """,
        (rs, n) ->
            new Status(
                rs.getString(1),
                rs.getString(2),
                rs.getBoolean(3),
                rs.getLong(4),
                rs.getLong(5),
                rs.getObject(6, OffsetDateTime.class),
                false));
  }
}
