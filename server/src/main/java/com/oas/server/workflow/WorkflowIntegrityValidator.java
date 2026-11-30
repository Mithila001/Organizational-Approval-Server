package com.oas.server.workflow;

import com.oas.server.common.ContractProblem;
import com.oas.server.workflow.validation.AuthorityChangeSet;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class WorkflowIntegrityValidator {
  private final JdbcTemplate jdbc;

  public WorkflowIntegrityValidator(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public void validateProspectiveChange(AuthorityChangeSet change) {
    var workflows =
        jdbc.queryForList(
            """
        SELECT id FROM workflows WHERE id IN (
          SELECT n.workflow_id FROM node_occupancies n JOIN users u ON u.id=n.user_id
          WHERE n.ended_at IS NULL AND (n.user_id=ANY(?::uuid[]) OR u.role_id=ANY(?::uuid[])))
        ORDER BY id FOR UPDATE
        """,
            java.util.UUID.class,
            pgArray(change.proposedActors().keySet()),
            pgArray(change.affectedRoleIds()));
    if (!workflows.isEmpty()) {
      boolean reassign = change.kind() == AuthorityChangeSet.Kind.ROLE_CHANGE;
      throw new ContractProblem(
          HttpStatus.CONFLICT,
          reassign ? "ASSIGNMENTS_REQUIRE_REPLACEMENT" : "WORKFLOW_INTEGRITY_CONFLICT",
          reassign
              ? "Remove or replace operational assignments first."
              : "Coverage cannot be verified for affected legacy assignments.",
          Map.of());
    }
  }

  public record SuspensionImpact(java.util.UUID accountId, long version) {}

  @org.springframework.transaction.event.TransactionalEventListener
  @org.springframework.transaction.annotation.Transactional(
      propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
  public void recomputeAfterSuspension(SuspensionImpact impact) {
    new com.oas.server.common.AuthorizationGuard(jdbc).lock(false);
    // Legacy coverage cannot be proven for assigned accounts. Keep those markers for
    // reconciliation.
    jdbc.update(
        """
        DELETE FROM account_security_impacts i WHERE i.user_id=? AND i.account_version=?
          AND NOT EXISTS(SELECT 1 FROM node_occupancies n WHERE n.user_id=i.user_id AND n.ended_at IS NULL)
        """,
        impact.accountId(),
        impact.version());
  }

  private static String pgArray(java.util.Set<java.util.UUID> ids) {
    return ids.stream()
        .map(java.util.UUID::toString)
        .collect(java.util.stream.Collectors.joining(",", "{", "}"));
  }
}
