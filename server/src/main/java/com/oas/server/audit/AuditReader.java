package com.oas.server.audit;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ListQuery;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Scoped operational metadata. Audit storage is never serialized as a response object. */
@Service
// READ_COMMITTED rechecks authority after a potentially blocking advisory-lock statement.
@Transactional
public class AuditReader {
  public record Filter(
      UUID actorId, String targetKind, UUID targetId, String action, Instant from, Instant to) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "AuditActorSnapshot")
  public record ActorSnapshot(
      String username,
      String displayName,
      String principalKind,
      String roleKey,
      String roleName,
      UUID unitId,
      String unitName) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "AuditContext")
  public record Context(
      UUID workflowId,
      UUID versionId,
      UUID taskId,
      String beforeStatus,
      String afterStatus,
      Long beforeVersion,
      Long afterVersion) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "AuditAffectedUnit")
  public record AffectedUnit(UUID id, String name) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "AuditEvent")
  public record Event(
      UUID id,
      UUID actorId,
      String action,
      String targetKind,
      UUID targetId,
      Instant occurredAt,
      String reason,
      ActorSnapshot actorSnapshot,
      Context context,
      List<AffectedUnit> affectedUnits) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "AuditPage")
  public record Page(List<Event> items, int page, int size, long totalItems, long totalPages) {}

  private static final JsonMapper JSON = new JsonMapper();

  private static final String SCOPE =
      """
      WITH subject AS (
        SELECT u.id,u.role_id,u.unit_id,u.principal_kind,
          COALESCE(us.mode,'OWN_UNIT') AS unit_mode,
          COALESCE(ws.mode,'SELECTED_WORKFLOWS') AS workflow_mode
        FROM users u JOIN live_accounts a ON a.id=u.id
        LEFT JOIN user_unit_scopes us ON us.user_id=u.id
        LEFT JOIN user_workflow_scopes ws ON ws.user_id=u.id
        WHERE u.id=? AND a.credential_version=? AND NOT a.must_change_password
          AND (u.principal_kind='SUPER_USER' OR EXISTS(SELECT 1 FROM effective_capabilities p
            WHERE p.user_id=u.id AND p.permission_key='audit.read'))
      ), permitted_roles AS (
        SELECT t.target_role_id FROM role_operation_targets t JOIN subject s ON s.role_id=t.role_id
          WHERE t.operation_key='user.read'
        UNION SELECT t.target_role_id FROM user_operation_target_overrides t JOIN subject s ON s.id=t.user_id
          WHERE t.operation_key='user.read' AND t.effect='ALLOW'
        EXCEPT SELECT t.target_role_id FROM user_operation_target_overrides t JOIN subject s ON s.id=t.user_id
          WHERE t.operation_key='user.read' AND t.effect='DENY'
      ), scoped AS (
        SELECT e.*,s.principal_kind,
          CASE WHEN e.target_kind='workflow' THEN target_workflow.id
            WHEN e.target_kind='letter' THEN letter.workflow_id
            WHEN e.target_kind='acknowledgement' THEN ack_version.workflow_id END AS workflow_id
        FROM audit_events e CROSS JOIN subject s
        LEFT JOIN workflows target_workflow ON e.target_kind='workflow' AND target_workflow.id=e.target_id
        LEFT JOIN letters letter ON e.target_kind='letter' AND letter.id=e.target_id
        LEFT JOIN workflow_personal_acknowledgements acknowledgement
          ON e.target_kind='acknowledgement' AND acknowledgement.id=e.target_id
        LEFT JOIN workflow_dispatches ack_dispatch ON ack_dispatch.id=acknowledgement.dispatch_id
        LEFT JOIN workflow_versions ack_version ON ack_version.id=ack_dispatch.version_id
        LEFT JOIN users target_user ON e.target_kind='user' AND target_user.id=e.target_id
        WHERE s.principal_kind='SUPER_USER' OR (
          ((e.target_kind='workflow' AND target_workflow.id IS NOT NULL AND e.action_key LIKE 'workflow.%')
            OR (e.target_kind='letter' AND letter.workflow_id IS NOT NULL AND e.action_key LIKE 'letter.%')
            OR (e.target_kind='acknowledgement' AND ack_version.workflow_id IS NOT NULL
              AND e.action_key='letter.acknowledge')
            OR (e.target_kind='unit' AND e.action_key LIKE 'unit.%'
              AND EXISTS(SELECT 1 FROM organizational_units u WHERE u.id=e.target_id))
            OR (e.target_kind='user' AND e.action_key LIKE 'user.%' AND target_user.principal_kind='ORDINARY'
              AND EXISTS(SELECT 1 FROM permitted_roles r WHERE r.target_role_id=target_user.role_id)
              AND (NOT (jsonb_exists(e.context,'beforeRole')) OR EXISTS(SELECT 1 FROM permitted_roles r
                WHERE r.target_role_id::text=e.context->>'beforeRole'))
              AND (NOT (jsonb_exists(e.context,'afterRole')) OR EXISTS(SELECT 1 FROM permitted_roles r
                WHERE r.target_role_id::text=e.context->>'afterRole'))))
          AND NOT EXISTS(SELECT 1 FROM audit_affected_units au WHERE au.audit_event_id=e.id
            AND NOT (s.unit_mode='ALL_UNITS' OR au.unit_id=s.unit_id
              OR (s.unit_mode='OWN_AND_SELECTED' AND EXISTS(SELECT 1 FROM user_unit_scope_units us
                WHERE us.user_id=s.id AND us.unit_id=au.unit_id))))
          AND (e.target_kind NOT IN ('user','unit')
            OR EXISTS(SELECT 1 FROM audit_affected_units au WHERE au.audit_event_id=e.id))
          AND (e.target_kind NOT IN ('workflow','letter','acknowledgement') OR s.workflow_mode='ALL_WORKFLOWS'
            OR EXISTS(SELECT 1 FROM user_workflow_scope_items ws WHERE ws.user_id=s.id
              AND ws.workflow_id=COALESCE(target_workflow.id,letter.workflow_id,ack_version.workflow_id)))
          AND (NOT (jsonb_exists(e.context,'workflowId')) OR EXISTS(SELECT 1 FROM workflows w
            WHERE w.id::text=e.context->>'workflowId' AND (s.workflow_mode='ALL_WORKFLOWS'
              OR EXISTS(SELECT 1 FROM user_workflow_scope_items ws WHERE ws.user_id=s.id AND ws.workflow_id=w.id))))
          AND (NOT (jsonb_exists(e.context,'workflowIds')) OR (jsonb_typeof(e.context->'workflowIds')='array'
            AND NOT EXISTS(SELECT 1 FROM jsonb_array_elements_text(
              CASE WHEN jsonb_typeof(e.context->'workflowIds')='array' THEN e.context->'workflowIds'
                ELSE '[]'::jsonb END) related(id)
              WHERE NOT EXISTS(SELECT 1 FROM workflows w WHERE w.id::text=related.id
                AND (s.workflow_mode='ALL_WORKFLOWS' OR EXISTS(SELECT 1 FROM user_workflow_scope_items ws
                  WHERE ws.user_id=s.id AND ws.workflow_id=w.id))))))
        )
      )
      """;

  /* Only allowlisted snapshot fields leave SQL. A future writer adding credentials or private
  document/profile content to context cannot accidentally publish it through this reader. */
  private static final String PROJECTION =
      """
      SELECT e.id,e.actor_user_id,e.action_key,e.target_kind,e.target_id,e.occurred_at,e.reason,e.workflow_id,
        jsonb_build_object('username',e.actor_snapshot->'username','displayName',e.actor_snapshot->'displayName',
          'principalKind',e.actor_snapshot->'principalKind','roleKey',e.actor_snapshot->'roleKey',
          'roleName',e.actor_snapshot->'roleName','unitId',e.actor_snapshot->'unitId',
          'unitName',e.actor_snapshot->'unitName')::text AS safe_actor,
        jsonb_build_object('versionId',e.context->'versionId','taskId',e.context->'taskId',
          'beforeStatus',e.context->'beforeStatus','afterStatus',e.context->'afterStatus',
          'beforeVersion',e.context->'beforeVersion','afterVersion',e.context->'afterVersion')::text AS safe_context,
        COALESCE((SELECT jsonb_agg(jsonb_build_object('id',au.unit_id,'name',au.unit_name_at_event)
          ORDER BY au.unit_id) FROM audit_affected_units au WHERE au.audit_event_id=e.id),'[]'::jsonb)::text AS affected_units
      """;

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;

  public AuditReader(JdbcTemplate jdbc, AuthorizationGuard guard) {
    this.jdbc = jdbc;
    this.guard = guard;
  }

  private void authorize(UUID actor, int credentials) {
    guard.acquire(false);
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS(SELECT 1 FROM users u JOIN live_accounts a ON a.id=u.id
          WHERE u.id=? AND a.credential_version=? AND NOT a.must_change_password
            AND (u.principal_kind='SUPER_USER' OR EXISTS(SELECT 1 FROM effective_capabilities p
              WHERE p.user_id=u.id AND p.permission_key='audit.read')))
        """,
            Boolean.class,
            actor,
            credentials))) throw new com.oas.server.common.ForbiddenOperation("Forbidden");
  }

  public Page list(UUID actor, int credentials, Filter filter, int page, int size) {
    return list(
        actor,
        credentials,
        filter,
        new ListQuery(page, size, null, ListQuery.Direction.DESC),
        "occurredAt");
  }

  public Page list(UUID actor, int credentials, Filter filter, ListQuery query, String sort) {
    authorize(actor, credentials);
    if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to()))
      throw com.oas.server.common.ContractProblem.invalid(
          "from", "The start date must not be after the end date.");
    if (filter.targetKind() != null && filter.targetKind().length() > 100)
      throw com.oas.server.common.ContractProblem.invalid(
          "targetKind", "Use at most 100 characters.");
    if (filter.action() != null && filter.action().length() > 150)
      throw com.oas.server.common.ContractProblem.invalid("action", "Use at most 150 characters.");
    var args = new ArrayList<Object>(List.of(actor, credentials));
    var sql =
        new StringBuilder(
            " FROM scoped e WHERE (e.action_key ILIKE ? ESCAPE '!' OR e.target_kind ILIKE ? ESCAPE '!')");
    args.add(query.literalSubstring());
    args.add(query.literalSubstring());
    filter(sql, args, "actor_user_id", "=", filter.actorId());
    filter(sql, args, "target_kind", "=", filter.targetKind());
    filter(sql, args, "target_id", "=", filter.targetId());
    filter(sql, args, "action_key", "=", filter.action());
    filter(
        sql,
        args,
        "occurred_at",
        ">=",
        filter.from() == null ? null : Timestamp.from(filter.from()));
    filter(sql, args, "occurred_at", "<", filter.to() == null ? null : Timestamp.from(filter.to()));
    long total = jdbc.queryForObject(SCOPE + "SELECT count(*)" + sql, Long.class, args.toArray());
    String order =
        query.orderBy(
            sort,
            Map.of(
                "occurredAt",
                "e.occurred_at",
                "action",
                "e.action_key",
                "targetKind",
                "e.target_kind"),
            "e.id");
    args.add(query.size());
    args.add(query.offset());
    var items =
        jdbc.query(
            SCOPE + PROJECTION + sql + " ORDER BY " + order + " LIMIT ? OFFSET ?",
            AuditReader::event,
            args.toArray());
    return new Page(items, query.page(), query.size(), total, Math.ceilDiv(total, query.size()));
  }

  public Event detail(UUID actor, int credentials, UUID event) {
    authorize(actor, credentials);
    return jdbc.queryForObject(
        SCOPE + PROJECTION + " FROM scoped e WHERE e.id=?",
        AuditReader::event,
        actor,
        credentials,
        event);
  }

  private static void filter(
      StringBuilder sql, List<Object> args, String column, String comparison, Object value) {
    if (value == null) return;
    sql.append(" AND e.").append(column).append(comparison).append('?');
    args.add(value);
  }

  private static Event event(ResultSet rs, int row) throws SQLException {
    JsonNode actor = JSON.readTree(rs.getString("safe_actor"));
    JsonNode context = JSON.readTree(rs.getString("safe_context"));
    var units = new ArrayList<AffectedUnit>();
    JSON.readTree(rs.getString("affected_units"))
        .forEach(unit -> units.add(new AffectedUnit(uuid(unit, "id"), value(unit, "name"))));
    return new Event(
        rs.getObject("id", UUID.class),
        rs.getObject("actor_user_id", UUID.class),
        rs.getString("action_key"),
        rs.getString("target_kind"),
        rs.getObject("target_id", UUID.class),
        rs.getTimestamp("occurred_at").toInstant(),
        rs.getString("reason"),
        new ActorSnapshot(
            value(actor, "username"),
            value(actor, "displayName"),
            value(actor, "principalKind"),
            value(actor, "roleKey"),
            value(actor, "roleName"),
            uuid(actor, "unitId"),
            value(actor, "unitName")),
        new Context(
            rs.getObject("workflow_id", UUID.class),
            uuid(context, "versionId"),
            uuid(context, "taskId"),
            status(context, "beforeStatus"),
            status(context, "afterStatus"),
            number(context, "beforeVersion"),
            number(context, "afterVersion")),
        List.copyOf(units));
  }

  private static String value(JsonNode node, String key) {
    JsonNode value = node.get(key);
    return value != null && value.isString() ? value.asString() : null;
  }

  private static UUID uuid(JsonNode node, String key) {
    String value = value(node, key);
    try {
      return value == null ? null : UUID.fromString(value);
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  private static Long number(JsonNode node, String key) {
    JsonNode value = node.get(key);
    return value != null && value.isIntegralNumber() && value.canConvertToLong()
        ? value.asLong()
        : null;
  }

  private static String status(JsonNode node, String key) {
    String value = value(node, key);
    return value != null
            && List.of("ACTIVE", "DISABLED", "SUSPENDED", "EMERGENCY_SUSPENDED").contains(value)
        ? value
        : null;
  }
}
