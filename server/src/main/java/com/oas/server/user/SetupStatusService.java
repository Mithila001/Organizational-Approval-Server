package com.oas.server.user;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AuthorizationPolicy;
import com.oas.server.security.ProtectedOperation;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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

  public record Issue(String code, String field) {}

  public record Readiness(boolean ready, List<Issue> issues) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader accounts;
  private final ReasonPolicyService reasons;
  private final AuditWriter audit;

  public SetupStatusService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AccountAuthorityReader accounts,
      ReasonPolicyService reasons,
      AuditWriter audit) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.accounts = accounts;
    this.reasons = reasons;
    this.audit = audit;
  }

  @Transactional
  public Status status(UUID actor, int credentialVersion) {
    authorize(actor, credentialVersion, false);
    return current();
  }

  @Transactional
  public Readiness readiness(UUID actor, int credentialVersion) {
    authorize(actor, credentialVersion, false);
    return issues(current());
  }

  @Transactional
  public Status organization(
      UUID actor, int credentialVersion, long expected, String name, boolean demo) {
    authorize(actor, credentialVersion, true);
    initializing(expected);
    if (name == null || name.strip().isEmpty() || name.strip().length() > 250)
      throw new IllegalArgumentException("Invalid organization name");
    jdbc.update(
        "UPDATE organization_settings SET organization_name=?,demo_designation=?,version=version+1 WHERE id=1",
        name.strip(),
        demo);
    event(actor, "system.setup.organization", null);
    return current();
  }

  @Transactional
  public Status finalizeSetup(UUID actor, int credentialVersion, long expected, String rawReason) {
    authorize(actor, credentialVersion, true);
    Status before = initializing(expected);
    Readiness readiness = issues(before);
    if (!readiness.ready())
      throw new ContractProblem(
          HttpStatus.CONFLICT,
          "SETUP_NOT_READY",
          "Organization setup is incomplete.",
          Map.of("issues", readiness.issues()));
    String reason = reasons.check("system.setup.finalize", rawReason);
    jdbc.update(
        "UPDATE organization_settings SET setup_state='ACTIVE',finalized_at=clock_timestamp(),version=version+1 WHERE id=1");
    event(actor, "system.setup.finalize", reason);
    return current();
  }

  private void authorize(UUID id, int credentialVersion, boolean write) {
    guard.acquire(write);
    var actor = accounts.read(id);
    AuthorizationPolicy.requireProtected(actor, ProtectedOperation.SETUP);
    if (actor.mustChangePassword() || actor.credentialVersion() != credentialVersion)
      throw new SecurityException("Invalid session");
  }

  private Status current() {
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

  private Status initializing(long expected) {
    Status current = current();
    if (!current.state().equals("INITIALIZING"))
      throw new ContractProblem(
          HttpStatus.CONFLICT, "SETUP_CLOSED", "Organization setup is not open.", Map.of());
    if (current.version() != expected)
      throw new ContractProblem(
          HttpStatus.CONFLICT,
          "STALE_VERSION",
          "Organization setup has changed.",
          Map.of("version", current.version()));
    return current;
  }

  private Readiness issues(Status current) {
    var issues = new ArrayList<Issue>();
    if (current.organizationName() == null || current.organizationName().isBlank())
      issues.add(new Issue("ORGANIZATION_NAME_REQUIRED", "organizationName"));
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM organizational_units WHERE active)", Boolean.class)))
      issues.add(new Issue("ACTIVE_UNIT_REQUIRED", "units"));
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM roles WHERE active AND role_key<>'SUPER_USER')",
            Boolean.class))) issues.add(new Issue("ACTIVE_ROLE_REQUIRED", "roles"));
    return new Readiness(issues.isEmpty(), List.copyOf(issues));
  }

  private void event(UUID actor, String action, String reason) {
    audit.append(
        UUID.randomUUID(),
        actor,
        false,
        action,
        "organization",
        null,
        reason,
        audit.actorSnapshot(actor),
        "{}",
        List.of());
  }
}
