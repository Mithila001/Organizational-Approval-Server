package com.oas.server.policy;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AuthorizationPolicy;
import com.oas.server.security.ProtectedOperation;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PolicyMetadataService {
  private static final ErrorDefinition STALE_POLICY =
      new ErrorDefinition(
          "STALE_POLICY",
          HttpStatus.CONFLICT,
          ErrorDefinition.FailureKind.EXPECTED,
          "Policy has changed.");

  public record Policies(long policyRevision, Map<String, ReasonPolicyService.Mode> operations) {}

  public record Metadata(
      long policyRevision,
      List<ReasonPolicyService.Mode> supportedModes,
      java.util.Set<String> capabilities,
      Map<String, ReasonPolicyService.Mode> operations) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader accounts;
  private final ReasonPolicyService reasons;
  private final AuditWriter audit;

  public PolicyMetadataService(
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
  public Metadata metadata(UUID id, int credentialVersion) {
    guard.acquire(false);
    var actor = accounts.read(id);
    if (!actor.available()
        || actor.mustChangePassword()
        || actor.credentialVersion() != credentialVersion)
      throw new com.oas.server.common.ForbiddenOperation();
    Policies all = current();
    var applicable = new TreeMap<String, ReasonPolicyService.Mode>();
    all.operations()
        .forEach(
            (key, value) -> {
              if (actor.system() ? key.startsWith("system.") : actor.capabilities().contains(key))
                applicable.put(key, value);
            });
    return new Metadata(
        all.policyRevision(),
        List.of(ReasonPolicyService.Mode.values()),
        actor.capabilities(),
        Map.copyOf(applicable));
  }

  @Transactional
  public Policies policies(UUID id, int credentialVersion) {
    protect(id, credentialVersion, false);
    return current();
  }

  @Transactional
  public Policies update(
      UUID id,
      int credentialVersion,
      long expected,
      Map<String, ReasonPolicyService.Mode> operations,
      String rawReason) {
    protect(id, credentialVersion, true);
    Policies before = current();
    if (before.policyRevision() != expected)
      throw new ContractProblem(
          STALE_POLICY, Map.of("policyRevision", before.policyRevision()), null);
    if (operations == null
        || !operations.keySet().equals(ReasonPolicyService.defaults().keySet())
        || operations.containsValue(null))
      throw ContractProblem.invalid(
          "operations", "Supply the complete supported policy catalogue.");
    String reason = reasons.check("system.policy.update", rawReason);
    String previous = overrides();
    jdbc.update("DELETE FROM reason_policy_overrides");
    var defaults = ReasonPolicyService.defaults();
    operations.forEach(
        (key, mode) -> {
          if (mode != defaults.get(key))
            jdbc.update(
                "INSERT INTO reason_policy_overrides(operation_key,mode) VALUES (?,?)",
                key,
                mode.name());
        });
    jdbc.update("UPDATE organization_settings SET policy_revision=policy_revision+1 WHERE id=1");
    String context;
    try {
      context =
          jdbc.queryForObject(
              "SELECT jsonb_build_object('policyRevision',policy_revision,'before',?::jsonb,'after',?::jsonb)::text FROM organization_settings WHERE id=1",
              String.class,
              previous,
              overrides());
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Organization settings are unavailable", missing);
    }
    audit.append(
        UUID.randomUUID(),
        id,
        false,
        "system.policy.update",
        "organization",
        null,
        reason,
        audit.actorSnapshot(id),
        context,
        List.of());
    return current();
  }

  private void protect(UUID id, int credentialVersion, boolean write) {
    guard.acquire(write);
    var actor = accounts.read(id);
    AuthorizationPolicy.requireProtected(actor, ProtectedOperation.SETUP);
    if (actor.mustChangePassword() || actor.credentialVersion() != credentialVersion)
      throw new com.oas.server.common.ForbiddenOperation();
  }

  private Policies current() {
    long revision =
        java.util.Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT (SELECT policy_revision FROM organization_settings WHERE id=1)",
                Long.class),
            "Organization settings are unavailable");
    var effective = new TreeMap<>(ReasonPolicyService.defaults());
    jdbc.query(
        "SELECT operation_key,mode FROM reason_policy_overrides",
        rs -> {
          effective.put(rs.getString(1), ReasonPolicyService.Mode.valueOf(rs.getString(2)));
        });
    return new Policies(revision, Map.copyOf(effective));
  }

  private String overrides() {
    return jdbc.queryForObject(
        "SELECT COALESCE(jsonb_object_agg(operation_key,mode),'{}'::jsonb)::text FROM reason_policy_overrides",
        String.class);
  }
}
