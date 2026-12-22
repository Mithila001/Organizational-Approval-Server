package com.oas.server.workflow;

import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.workflow.definition.WorkflowCoverage;
import com.oas.server.workflow.validation.AuthorityChangeSet;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class WorkflowIntegrityValidator {
  private static final ErrorDefinition ASSIGNMENTS_REQUIRE_REPLACEMENT =
      conflict(
          "ASSIGNMENTS_REQUIRE_REPLACEMENT", "Remove or replace operational assignments first.");
  private static final ErrorDefinition WORKFLOW_INTEGRITY_CONFLICT =
      conflict("WORKFLOW_INTEGRITY_CONFLICT", "Required workflow coverage would be lost.");

  private final JdbcTemplate jdbc;
  private final WorkflowCoverage coverage;
  private final com.oas.server.common.AuthorizationGuard guard;

  public WorkflowIntegrityValidator(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
    this.coverage = new WorkflowCoverage(jdbc);
    this.guard = new com.oas.server.common.AuthorizationGuard(jdbc);
  }

  public void validateProspectiveChange(AuthorityChangeSet change) {
    boolean reassign = change.kind() == AuthorityChangeSet.Kind.ROLE_CHANGE;
    boolean graphConflict =
        reassign
            ? change.proposedActors().keySet().stream()
                .anyMatch(coverage::hasOperationalAssignments)
            : coverage.losesCoverage(change);
    if (graphConflict) {
      throw new ContractProblem(
          reassign ? ASSIGNMENTS_REQUIRE_REPLACEMENT : WORKFLOW_INTEGRITY_CONFLICT);
    }
  }

  private static ErrorDefinition conflict(String code, String detail) {
    return new ErrorDefinition(
        code, HttpStatus.CONFLICT, ErrorDefinition.FailureKind.EXPECTED, detail);
  }

  public record SuspensionImpact(java.util.UUID accountId, long version) {}

  @org.springframework.transaction.event.TransactionalEventListener
  @org.springframework.transaction.annotation.Transactional(
      propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
  public void recomputeAfterSuspension(SuspensionImpact impact) {
    guard.lock(false);
    if (!activeOrganization()) return;
    reconcile(impact);
  }

  @org.springframework.scheduling.annotation.Scheduled(
      fixedDelayString = "${oas.workflow.coverage-delay:PT1M}")
  @org.springframework.transaction.annotation.Transactional
  public void reconcilePendingSuspensions() {
    guard.lock(false);
    if (!activeOrganization()) return;
    var impacts =
        jdbc.query(
            """
        SELECT user_id,account_version FROM account_security_impacts
        ORDER BY coverage_checked_at NULLS FIRST,created_at LIMIT 20
        """,
            (rs, n) -> new SuspensionImpact(rs.getObject(1, java.util.UUID.class), rs.getLong(2)));
    for (var impact : impacts) reconcile(impact);
  }

  private boolean activeOrganization() {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT setup_state='ACTIVE' FROM organization_settings WHERE id=1", Boolean.class));
  }

  private void reconcile(SuspensionImpact impact) {
    var uncovered = coverage.uncoveredForAccount(impact.accountId());
    if (uncovered.isEmpty()) {
      jdbc.update(
          "DELETE FROM account_security_impacts WHERE user_id=? AND account_version=?",
          impact.accountId(),
          impact.version());
    } else {
      jdbc.update(
          """
          UPDATE account_security_impacts SET coverage_checked_at=clock_timestamp(),
            uncovered_checkpoint_ids=?::uuid[] WHERE user_id=? AND account_version=?
          """,
          pgArray(java.util.Set.copyOf(uncovered)),
          impact.accountId(),
          impact.version());
    }
  }

  private static String pgArray(java.util.Set<java.util.UUID> ids) {
    return ids.stream()
        .map(java.util.UUID::toString)
        .collect(java.util.stream.Collectors.joining(",", "{", "}"));
  }
}
