package com.oas.server.audit;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditWriter {
  private final JdbcTemplate jdbc;

  public AuditWriter(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public String actorSnapshot(UUID actor) {
    try {
      return jdbc.queryForObject(
          """
        SELECT jsonb_build_object('username',u.username,'displayName',u.display_name,
          'principalKind',u.principal_kind,'roleKey',r.role_key,'roleName',r.display_name,'unitId',o.id,'unitName',o.name)::text
        FROM users u LEFT JOIN roles r ON r.id=u.role_id LEFT JOIN organizational_units o ON o.id=u.unit_id
        WHERE u.id=?
        """,
          String.class,
          actor);
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Audit actor is unavailable", missing);
    }
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void letterEvent(
      UUID actor,
      String action,
      String targetKind,
      UUID target,
      String reason,
      String snapshot,
      String context,
      UUID letter) {
    var units =
        jdbc.query(
            """
        SELECT o.id,o.name FROM organizational_units o
        WHERE o.id IN (SELECT unit_id FROM users WHERE id=? OR id=(SELECT author_user_id FROM letters WHERE id=?))
        ORDER BY o.id
        """,
            (rs, n) -> new Unit(rs.getObject(1, UUID.class), rs.getString(2)),
            actor,
            letter);
    append(
        UUID.randomUUID(),
        actor,
        false,
        action,
        targetKind,
        target,
        reason,
        snapshot,
        context,
        units);
  }

  public record Unit(UUID id, String name) {}

  @Transactional(propagation = Propagation.MANDATORY)
  public void append(
      UUID id,
      UUID actor,
      boolean systemAction,
      String action,
      String targetKind,
      UUID targetId,
      String reason,
      String actorSnapshotJson,
      String contextJson,
      List<Unit> units) {
    if ((actor == null) != systemAction)
      throw new IllegalStateException("Explicit system attribution required");
    jdbc.update(
        "INSERT INTO audit_events(id,actor_user_id,action_key,target_kind,target_id,reason,actor_snapshot,context,occurred_at) VALUES (?,?,?,?,?,?,?::jsonb,?::jsonb,clock_timestamp())",
        id,
        actor,
        action,
        targetKind,
        targetId,
        reason,
        actorSnapshotJson,
        contextJson);
    for (Unit unit : units)
      jdbc.update(
          "INSERT INTO audit_affected_units(audit_event_id,unit_id,unit_name_at_event) VALUES (?,?,?)",
          id,
          unit.id(),
          unit.name());
  }
}
