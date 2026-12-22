package com.oas.server.workflow.definition;

import com.oas.server.workflow.validation.AuthorityChangeSet;
import com.oas.server.workflow.validation.AuthorityChangeSet.Actor;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

public final class WorkflowCoverage {
  private final JdbcTemplate jdbc;

  public WorkflowCoverage(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  private static final String OPERATIONAL_CHECKPOINTS =
      """
      WITH RECURSIVE reachable(version_id, checkpoint_id) AS (
        SELECT t.version_id, t.checkpoint_id
        FROM workflow_tasks t JOIN workflow_instances i ON i.id=t.instance_id
        WHERE t.state='PENDING' AND i.state='ACTIVE'
        UNION
        SELECT e.version_id, e.destination_id
        FROM reachable r
        JOIN workflow_edges e ON e.version_id=r.version_id AND e.source_id=r.checkpoint_id
      ), operational AS (
        SELECT c.id
        FROM workflow_checkpoints c JOIN workflow_versions v ON v.id=c.version_id
        JOIN workflows w ON w.id=v.workflow_id
        WHERE v.lifecycle='PUBLISHED' AND (w.current_version_id=v.id OR v.source_admission)
        UNION
        SELECT checkpoint_id FROM reachable
      )
      """;

  boolean requiresCoverage(UUID checkpointId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            OPERATIONAL_CHECKPOINTS + "SELECT EXISTS(SELECT 1 FROM operational WHERE id=?)",
            Boolean.class,
            checkpointId));
  }

  Set<String> requiredCheckpointKeys(UUID versionId) {
    return Set.copyOf(
        jdbc.queryForList(
            OPERATIONAL_CHECKPOINTS
                + """
        SELECT c.client_key FROM workflow_checkpoints c JOIN operational o ON o.id=c.id
        WHERE c.version_id=? AND c.checkpoint_type IN ('ENTRY','HUMAN')
        """,
            String.class,
            versionId));
  }

  public boolean hasOperationalAssignments(UUID userId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            OPERATIONAL_CHECKPOINTS
                + """
                SELECT EXISTS (
                  SELECT 1 FROM workflow_staffing s JOIN operational o ON o.id=s.checkpoint_id
                  WHERE s.user_id=? AND s.ended_at IS NULL)
                """,
            Boolean.class,
            userId));
  }

  public boolean losesCoverage(AuthorityChangeSet change) {
    return !uncovered(
            """
        SELECT DISTINCT s.checkpoint_id
        FROM workflow_staffing s JOIN operational o ON o.id=s.checkpoint_id
        JOIN users u ON u.id=s.user_id
        WHERE s.ended_at IS NULL AND (u.id=ANY(?::uuid[]) OR u.role_id=ANY(?::uuid[]))
        """,
            change.proposedActors(),
            pgArray(change.proposedActors().keySet()),
            pgArray(change.affectedRoleIds()))
        .isEmpty();
  }

  public List<UUID> uncoveredForAccount(UUID account) {
    return uncovered(
        """
        SELECT s.checkpoint_id FROM workflow_staffing s JOIN operational o ON o.id=s.checkpoint_id
        WHERE s.ended_at IS NULL AND s.user_id=?
        """,
        Map.of(),
        account);
  }

  List<UUID> uncoveredForVersion(UUID version) {
    return uncovered(
        """
        SELECT o.id AS checkpoint_id FROM operational o JOIN workflow_checkpoints c ON c.id=o.id
        WHERE c.version_id=?
        """,
        Map.of(),
        version);
  }

  private List<UUID> uncovered(String selection, Map<UUID, Actor> proposed, Object... args) {
    return jdbc.query(
        OPERATIONAL_CHECKPOINTS
            + ", affected AS ("
            + selection
            + ") "
            + """
                SELECT c.id, c.checkpoint_type, c.required_role_id, c.editing_enabled,
                  ARRAY(SELECT a.action_kind FROM workflow_checkpoint_actions a
                    WHERE a.checkpoint_id=c.id) AS actions,
                  u.id AS user_id, u.role_id, u.unit_id, u.principal_kind='ORDINARY' AS ordinary,
                  l.id IS NOT NULL AND NOT l.must_change_password AS available,
                  COALESCE(u.must_change_password, false) AS forced_change,
                  ARRAY(SELECT e.permission_key FROM effective_capabilities e
                    WHERE e.user_id=u.id) AS capabilities
                FROM affected f JOIN workflow_checkpoints c ON c.id=f.checkpoint_id
                LEFT JOIN workflow_staffing s ON s.checkpoint_id=c.id AND s.ended_at IS NULL
                LEFT JOIN users u ON u.id=s.user_id
                LEFT JOIN live_accounts l ON l.id=u.id
                WHERE c.checkpoint_type IN ('ENTRY','HUMAN')
                ORDER BY c.id
                """,
        result -> {
          return uncovered(result, proposed);
        },
        args);
  }

  private static List<UUID> uncovered(ResultSet rows, Map<UUID, Actor> proposed)
      throws SQLException {
    List<UUID> missing = new ArrayList<>();
    UUID current = null;
    boolean covered = false;
    UUID roleId = null;
    Set<String> required = Set.of();
    while (rows.next()) {
      UUID checkpointId = rows.getObject("id", UUID.class);
      if (!checkpointId.equals(current)) {
        if (current != null && !covered) missing.add(current);
        current = checkpointId;
        covered = false;
        roleId = rows.getObject("required_role_id", UUID.class);
        var actions =
            Arrays.stream((String[]) rows.getArray("actions").getArray())
                .map(WorkflowGraph.Action::valueOf)
                .collect(Collectors.toSet());
        required =
            WorkflowEligibility.requiredCapabilities(
                WorkflowGraph.Type.valueOf(rows.getString("checkpoint_type")),
                actions,
                rows.getBoolean("editing_enabled"));
      }
      UUID userId = rows.getObject("user_id", UUID.class);
      if (covered || userId == null || rows.getBoolean("forced_change")) continue;
      Actor actor = proposed.get(userId);
      if (actor == null) {
        actor =
            new Actor(
                userId,
                rows.getBoolean("ordinary"),
                rows.getBoolean("available"),
                rows.getObject("role_id", UUID.class),
                rows.getObject("unit_id", UUID.class),
                Set.of((String[]) rows.getArray("capabilities").getArray()));
      }
      covered = WorkflowEligibility.eligible(roleId, required, actor);
    }
    if (current != null && !covered) missing.add(current);
    return missing;
  }

  private static String pgArray(Set<UUID> ids) {
    return ids.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
  }
}
