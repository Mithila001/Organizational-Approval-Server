package com.oas.server.user;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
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
  private static final ErrorDefinition SETUP_NOT_READY =
      new ErrorDefinition(
          "SETUP_NOT_READY",
          HttpStatus.CONFLICT,
          ErrorDefinition.FailureKind.EXPECTED,
          "Organization setup is incomplete.");
  private static final ErrorDefinition SETUP_CLOSED =
      new ErrorDefinition(
          "SETUP_CLOSED",
          HttpStatus.CONFLICT,
          ErrorDefinition.FailureKind.EXPECTED,
          "Organization setup is not open.");
  private static final ErrorDefinition STALE_VERSION =
      new ErrorDefinition(
          "STALE_VERSION",
          HttpStatus.CONFLICT,
          ErrorDefinition.FailureKind.EXPECTED,
          "Organization setup has changed.");

  @io.swagger.v3.oas.annotations.media.Schema(name = "OrganizationSetupStatus")
  public record Status(
      String state,
      String organizationName,
      boolean demoDesignation,
      long version,
      long policyRevision,
      OffsetDateTime finalizedAt,
      boolean readinessAvailable) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "OrganizationSetupIssue")
  public record Issue(String code, String field) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "OrganizationSetupReadiness")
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
      throw ContractProblem.invalid("name", "Enter an organization name of up to 250 characters.");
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
      throw new ContractProblem(SETUP_NOT_READY, Map.of("issues", readiness.issues()), null);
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
      throw new com.oas.server.common.ForbiddenOperation();
  }

  private Status current() {
    try {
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
                  true));
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Organization settings are unavailable", missing);
    }
  }

  private Status initializing(long expected) {
    Status current = current();
    if (!current.state().equals("INITIALIZING")) throw new ContractProblem(SETUP_CLOSED);
    if (current.version() != expected)
      throw new ContractProblem(STALE_VERSION, Map.of("version", current.version()), null);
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
            "SELECT EXISTS(SELECT 1 FROM roles WHERE active AND role_key<>'super_user')",
            Boolean.class))) issues.add(new Issue("ACTIVE_ROLE_REQUIRED", "roles"));
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM profile_field_definitions WHERE lifecycle='DRAFT')",
            Boolean.class))) issues.add(new Issue("PROFILE_DRAFT_FIELDS", "profileFields"));
    // Use the same capability invariant as role writes. Empty roles are valid; an action
    // requiring Letter read access cannot be activated without that prerequisite.
    for (UUID role :
        jdbc.queryForList(
            "SELECT id FROM roles WHERE active AND role_key<>'super_user'", UUID.class)) {
      var capabilities =
          new java.util.HashSet<>(
              jdbc.queryForList(
                  """
                  SELECT p.permission_key FROM role_grants g JOIN permissions p ON p.id=g.permission_id
                  WHERE g.role_id=? AND p.ordinary_capability
                  """,
                  String.class,
                  role));
      try {
        AuthorizationPolicy.validateCapabilities(capabilities);
      } catch (ContractProblem invalid) {
        issues.add(new Issue("INVALID_ROLE_CAPABILITIES", "roles/" + role));
      }
    }
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
            SELECT EXISTS(SELECT 1 FROM role_operation_targets t
              JOIN roles r ON r.id=t.target_role_id WHERE r.role_key='super_user')
            OR EXISTS(SELECT 1 FROM role_delegable_permissions d
              JOIN permissions p ON p.id=d.permission_id WHERE NOT p.ordinary_capability OR p.permission_key NOT LIKE 'letter.%')
            """,
            Boolean.class))) issues.add(new Issue("INVALID_DELEGATION", "delegation"));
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
