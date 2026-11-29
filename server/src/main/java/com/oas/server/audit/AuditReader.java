package com.oas.server.audit;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.oas.server.common.AuthorizationGuard;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditReader {
  public record Filter(
      UUID actorId, String targetKind, UUID targetId, String action, Instant from, Instant to) {}

  public record Event(
      UUID id,
      UUID actorId,
      String action,
      String targetKind,
      UUID targetId,
      Instant occurredAt,
      String reason,
      @JsonRawValue String actorSnapshot,
      @JsonRawValue String context,
      @JsonRawValue String affectedUnits) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "AuditPage")
  public record Page(List<Event> items, int page, int size, long totalItems, long totalPages) {}

  private static final String SCOPE =
      """
      FROM audit_events e
      WHERE (? OR (
        EXISTS(SELECT 1 FROM audit_affected_units au WHERE au.audit_event_id=e.id)
        AND EXISTS(SELECT 1 FROM hr_scopes h WHERE h.hr_user_id=? AND
          (h.scope_kind='ALL_UNITS' OR NOT EXISTS(
            SELECT 1 FROM audit_affected_units au WHERE au.audit_event_id=e.id AND NOT EXISTS(
              SELECT 1 FROM hr_scope_units hu WHERE hu.hr_user_id=h.hr_user_id AND hu.unit_id=au.unit_id))))
      ))
      """;
  private static final String PROJECTION =
      """
      SELECT e.id,e.actor_user_id,e.action_key,e.target_kind,e.target_id,e.occurred_at,e.reason,
        e.actor_snapshot::text,e.context::text,
        coalesce((SELECT jsonb_agg(jsonb_build_object('id',au.unit_id,'name',au.unit_name_at_event)
          ORDER BY au.unit_id) FROM audit_affected_units au WHERE au.audit_event_id=e.id),'[]'::jsonb)::text
      """;

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;

  public AuditReader(JdbcTemplate jdbc, AuthorizationGuard guard) {
    this.jdbc = jdbc;
    this.guard = guard;
  }

  private boolean authorize(UUID actor, int credentials) {
    guard.acquire(false);
    return jdbc
        .query(
            """
        SELECT r.role_key='SUPER_USER'
        FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units o ON o.id=u.unit_id
        WHERE u.id=? AND u.credential_version=? AND u.account_status='ACTIVE' AND NOT u.must_change_password
          AND r.active AND o.active AND (r.role_key='SUPER_USER' OR (o.is_hr
            AND EXISTS(SELECT 1 FROM hr_scopes h WHERE h.hr_user_id=u.id)
            AND EXISTS(SELECT 1 FROM permissions p WHERE p.permission_key='audit.read'
              AND (EXISTS(SELECT 1 FROM role_grants rg WHERE rg.role_id=r.id AND rg.permission_id=p.id)
                OR EXISTS(SELECT 1 FROM individual_grants ig WHERE ig.user_id=u.id AND ig.permission_id=p.id)))))
        """,
            (rs, n) -> rs.getBoolean(1),
            actor,
            credentials)
        .stream()
        .findFirst()
        .orElseThrow(() -> new SecurityException("Forbidden"));
  }

  @Transactional
  public Page list(UUID actor, int credentials, Filter filter, int page, int size) {
    boolean superUser = authorize(actor, credentials);
    if (page < 0
        || size < 1
        || size > 100
        || (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())))
      throw new IllegalArgumentException("Invalid audit filter");
    var args = new ArrayList<Object>(List.of(superUser, actor));
    var sql = new StringBuilder(SCOPE);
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
    long total = jdbc.queryForObject("SELECT count(*) " + sql, Long.class, args.toArray());
    args.add(size);
    args.add((long) page * size);
    var items =
        jdbc.query(
            PROJECTION + sql + " ORDER BY e.occurred_at DESC,e.id LIMIT ? OFFSET ?",
            AuditReader::event,
            args.toArray());
    return new Page(items, page, size, total, (total + size - 1) / size);
  }

  @Transactional
  public Event detail(UUID actor, int credentials, UUID event) {
    return jdbc.queryForObject(
        PROJECTION + SCOPE + " AND e.id=?",
        AuditReader::event,
        authorize(actor, credentials),
        actor,
        event);
  }

  private static void filter(
      StringBuilder sql, List<Object> args, String column, String comparison, Object value) {
    if (value == null) return;
    sql.append(" AND e.").append(column).append(comparison).append('?');
    args.add(value);
  }

  private static Event event(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
    return new Event(
        rs.getObject(1, UUID.class),
        rs.getObject(2, UUID.class),
        rs.getString(3),
        rs.getString(4),
        rs.getObject(5, UUID.class),
        rs.getTimestamp(6).toInstant(),
        rs.getString(7),
        rs.getString(8),
        rs.getString(9),
        rs.getString(10));
  }
}
