package com.oas.server.workflow;

import com.oas.server.common.AuthorizationGuard;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WorkflowQueries {
  private static final String ADMIN =
      """
      SELECT u.id,u.role_id,r.role_key,o.is_hr
      FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units o ON o.id=u.unit_id
      WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.active AND o.active
      """;
  private static final String GRANTS =
      """
      EXISTS (SELECT 1 FROM permissions p WHERE p.permission_key=?
        AND (EXISTS(SELECT 1 FROM role_grants g WHERE g.role_id=a.role_id AND g.permission_id=p.id)
          OR EXISTS(SELECT 1 FROM individual_grants g WHERE g.user_id=a.id AND g.permission_id=p.id)))
      """;
  private static final String VISIBLE =
      """
      FROM workflows w CROSS JOIN actor a
      WHERE a.role_key='SUPER_USER' OR (a.is_hr AND EXISTS (
        SELECT 1 FROM hr_scopes h WHERE h.hr_user_id=a.id AND (h.scope_kind='ALL_UNITS' OR EXISTS (
          SELECT 1 FROM node_occupancies occ JOIN users u ON u.id=occ.user_id
          JOIN hr_scope_units hu ON hu.hr_user_id=a.id AND hu.unit_id=u.unit_id
          WHERE occ.workflow_id=w.id AND occ.ended_at IS NULL
        ))
      ) AND (
      """
          + GRANTS
          + " OR "
          + GRANTS
          + " OR "
          + GRANTS
          + "))";
  private static final String SCOPE =
      """
      EXISTS(SELECT 1 FROM hr_scopes h WHERE h.hr_user_id=a.id AND
        (h.scope_kind='ALL_UNITS' OR EXISTS(SELECT 1 FROM hr_scope_units hu WHERE hu.hr_user_id=a.id AND hu.unit_id=u.unit_id)))
      """;
  private static final String USABLE =
      """
      u.account_status='ACTIVE' AND NOT u.must_change_password AND r.active AND ou.active
      AND NOT ou.is_hr AND r.role_key<>'SUPER_USER' AND u.role_id=vn.required_role_id
      AND 2=(SELECT count(*) FROM role_grants g JOIN permissions p ON p.id=g.permission_id
        WHERE g.role_id=u.role_id AND p.permission_key IN ('letter.review','letter.acknowledge'))
      """;
  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final TransactionTemplate tx;
  private final WorkflowMembershipReader membership;

  public WorkflowQueries(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      WorkflowMembershipReader membership,
      org.springframework.transaction.PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.membership = membership;
    tx = new TransactionTemplate(manager);
  }

  private <T> T read(Supplier<T> work) {
    return tx.execute(
        status -> {
          guard.acquire(false);
          return work.get();
        });
  }

  private Object[] visibleArgs(UUID actor) {
    return new Object[] {
      actor, "workflow.occupant_manage", "workflow.leaf_manage", "workflow.pause"
    };
  }

  private Map<String, Object> scoped(UUID actor, UUID workflow) {
    return jdbc.queryForMap(
        "WITH actor AS ("
            + ADMIN
            + ") SELECT * FROM (SELECT w.id,w.name,w.mode,w.version,a.role_key AS authority "
            + VISIBLE
            + ") allowed WHERE id=?",
        append(visibleArgs(actor), workflow));
  }

  Page list(UUID actor, int page, int size) {
    return read(
        () ->
            page(
                "WITH actor AS ("
                    + ADMIN
                    + ") SELECT w.id,w.name,w.mode,w.version,"
                    + "(SELECT count(*) FROM workflow_instances i JOIN workflow_versions v ON v.id=i.version_id WHERE v.workflow_id=w.id AND i.state='ACTIVE') AS \"unfinishedCount\" "
                    + VISIBLE,
                "name,id",
                page,
                size,
                visibleArgs(actor)));
  }

  Map<String, Object> detail(UUID actor, UUID workflow) {
    return read(
        () -> {
          var summary = scoped(actor, workflow);
          boolean su = "SUPER_USER".equals(summary.remove("authority"));
          var version =
              jdbc.queryForMap(
                  "SELECT id,version_number AS \"versionNumber\",activated_at AS \"activatedAt\" FROM workflow_versions WHERE workflow_id=? AND ended_at IS NULL",
                  workflow);
          summary.put("structuralVersion", version);
          summary.put("nodes", nodes(actor, (UUID) version.get("id"), true));
          summary.put(
              "activePauses",
              jdbc.queryForList(
                  "SELECT id,authority_class AS \"authorityClass\",imposed_at AS \"imposedAt\""
                      + (su ? ",imposed_by AS \"imposedBy\",impose_reason AS reason" : "")
                      + " FROM workflow_pauses WHERE workflow_id=? AND lifted_at IS NULL ORDER BY imposed_at,id",
                  workflow));
          return summary;
        });
  }

  Map<String, Object> version(UUID actor, UUID workflow, UUID version) {
    return read(
        () -> {
          scoped(actor, workflow);
          var result =
              jdbc.queryForMap(
                  """
          SELECT id,version_number AS "versionNumber",activated_at AS "activatedAt",ended_at AS "endedAt"
          FROM workflow_versions WHERE workflow_id=? AND id=?
          """,
                  workflow,
                  version);
          result.put("nodes", nodes(actor, version, false));
          return result;
        });
  }

  private List<Map<String, Object>> nodes(UUID actor, UUID version, boolean current) {
    return jdbc.queryForList(
        "WITH actor AS ("
            + ADMIN
            + """
        )
        SELECT vn.node_id AS "nodeId",vn.id AS "versionNodeId",parent.node_id AS "parentNodeId",
               vn.required_role_id AS "requiredRoleId",vn.required_role_name_at_add AS "requiredRoleNameAtAdd",
               vn.added_at AS "addedAt",n.retired_at AS "retiredAt"
        """
            + (current
                ? ", CASE WHEN a.role_key='SUPER_USER' OR "
                    + SCOPE
                    + " THEN u.id END AS \"occupantUserId\", CASE WHEN a.role_key='SUPER_USER' OR "
                    + SCOPE
                    + " THEN u.display_name END AS \"occupantDisplayName\", COALESCE(("
                    + USABLE
                    + "),false) AS available\n"
                : "")
            + """
        FROM workflow_version_nodes vn CROSS JOIN actor a JOIN workflow_nodes n ON n.id=vn.node_id
        LEFT JOIN workflow_version_nodes parent ON parent.id=vn.parent_version_node_id
        LEFT JOIN node_occupancies occ ON occ.node_id=n.id AND occ.ended_at IS NULL
        LEFT JOIN users u ON u.id=occ.user_id LEFT JOIN roles r ON r.id=u.role_id
        LEFT JOIN organizational_units ou ON ou.id=u.unit_id
        WHERE vn.version_id=?
        """
            + (current ? " AND n.retired_at IS NULL" : "")
            + " ORDER BY vn.added_at,vn.id",
        actor,
        version);
  }

  Page history(UUID actor, UUID workflow, boolean changes, int page, int size) {
    return read(
        () -> {
          boolean su = "SUPER_USER".equals(scoped(actor, workflow).get("authority"));
          if (changes)
            return page(
                "SELECT id,change_kind AS kind,occurred_at AS \"occurredAt\""
                    + (su
                        ? ",reason,actor_snapshot::text AS \"actorSnapshot\",context::text AS context"
                        : "")
                    + " FROM workflow_changes WHERE workflow_id=?",
                "\"occurredAt\" DESC,id",
                page,
                size,
                workflow);
          return page(
              "SELECT id,version_number AS \"versionNumber\",activated_at AS \"activatedAt\",ended_at AS \"endedAt\" FROM workflow_versions WHERE workflow_id=?",
              "\"versionNumber\" DESC,id",
              page,
              size,
              workflow);
        });
  }

  public Page eligible(UUID actor, int page, int size) {
    return read(
        () -> {
          var result =
              page(
                  "WITH actor AS ("
                      + ADMIN
                      + """
          )
          SELECT w.id,w.name,w.mode,v.id AS "versionId",vn.node_id AS "nodeId",
                 EXISTS(SELECT 1 FROM workflow_pauses p WHERE p.workflow_id=w.id AND p.lifted_at IS NULL) AS paused
          FROM actor a JOIN node_occupancies occ ON occ.user_id=a.id AND occ.ended_at IS NULL
          JOIN workflows w ON w.id=occ.workflow_id JOIN workflow_versions v ON v.workflow_id=w.id AND v.ended_at IS NULL
          JOIN workflow_version_nodes vn ON vn.version_id=v.id AND vn.node_id=occ.node_id
          JOIN workflow_nodes n ON n.id=vn.node_id AND n.retired_at IS NULL
          WHERE NOT a.is_hr AND a.role_key<>'SUPER_USER' AND a.role_id=vn.required_role_id AND
          """
                      + GRANTS
                      + " AND "
                      + GRANTS,
                  "name,id",
                  page,
                  size,
                  actor,
                  "letter.create",
                  "letter.submit");
          for (var row : result.items()) {
            String reason =
                Boolean.TRUE.equals(row.remove("paused"))
                    ? "WORKFLOW_PAUSED"
                    : !"OPEN".equals(row.get("mode"))
                        ? "WORKFLOW_NOT_OPEN"
                        : routeAvailable((UUID) row.get("versionId"), (UUID) row.get("nodeId"))
                            ? null
                            : "ROUTE_UNAVAILABLE";
            row.put("available", reason == null);
            row.put("unavailableReason", reason);
          }
          return result;
        });
  }

  public record LockedWorkflow(UUID id, String mode, UUID versionId, boolean paused) {}

  public LockedWorkflow lockForExecution(UUID id) {
    String mode =
        jdbc.queryForObject("SELECT mode FROM workflows WHERE id=? FOR UPDATE", String.class, id);
    return jdbc.queryForObject(
        """
        SELECT (SELECT id FROM workflow_versions WHERE workflow_id=w.id AND ended_at IS NULL),
               EXISTS (SELECT 1 FROM workflow_pauses p WHERE p.workflow_id=w.id AND p.lifted_at IS NULL)
        FROM workflows w WHERE w.id=?
        """,
        (rs, n) -> new LockedWorkflow(id, mode, rs.getObject(1, UUID.class), rs.getBoolean(2)),
        id);
  }

  public boolean routeAvailable(UUID version, UUID entry) {
    var path = membership.routeToRoot(version, entry);
    return !path.isEmpty()
        && path.stream().allMatch(node -> occupantAvailable(node.versionNodeId()));
  }

  public boolean occupantAvailable(UUID versionNodeId) {
    return eligibleOccupant(versionNodeId) != null;
  }

  public UUID eligibleOccupant(UUID versionNodeId) {
    return jdbc
        .query(
            "SELECT user_id FROM (" + ELIGIBLE_OCCUPANTS + ") eligible WHERE version_node_id=?",
            (rs, n) -> rs.getObject(1, UUID.class),
            versionNodeId)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public static final String ELIGIBLE_OCCUPANTS =
      """
      SELECT vn.id AS version_node_id,vn.version_id,vn.node_id,u.id AS user_id FROM workflow_version_nodes vn
      JOIN workflow_nodes n ON n.id=vn.node_id AND n.retired_at IS NULL
      JOIN node_occupancies occ ON occ.node_id=n.id AND occ.ended_at IS NULL
      JOIN users u ON u.id=occ.user_id JOIN roles r ON r.id=u.role_id
      JOIN organizational_units ou ON ou.id=u.unit_id WHERE
      """
          + USABLE;

  public static final String CURRENT_ELIGIBLE_OCCUPANTS =
      """
      SELECT occ.node_id,occ.user_id FROM (
      """
          + ELIGIBLE_OCCUPANTS
          + """
      ) occ JOIN workflow_versions v ON v.id=occ.version_id AND v.ended_at IS NULL
      """;

  @io.swagger.v3.oas.annotations.media.Schema(name = "WorkflowPage")
  public record Page(
      List<Map<String, Object>> items, int page, int size, long totalItems, long totalPages) {}

  private Page page(String query, String order, int page, int size, Object... args) {
    if (page < 0 || size < 1 || size > 100)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.PAGINATION_INVALID);
    long total =
        jdbc.queryForObject("SELECT count(*) FROM (" + query + ") result", Long.class, args);
    var items =
        jdbc.queryForList(
            query + " ORDER BY " + order + " LIMIT ? OFFSET ?",
            append(args, size, (long) page * size));
    return new Page(items, page, size, total, (total + size - 1) / size);
  }

  private static Object[] append(Object[] args, Object... extra) {
    var result = Arrays.copyOf(args, args.length + extra.length);
    System.arraycopy(extra, 0, result, args.length, extra.length);
    return result;
  }
}
