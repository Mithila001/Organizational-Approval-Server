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
      throw new IllegalArgumentException("Explicit system attribution required");
    jdbc.update(
        "INSERT INTO audit_events(id,actor_user_id,action_key,target_kind,target_id,reason,actor_snapshot,context) VALUES (?,?,?,?,?,?,?::jsonb,?::jsonb)",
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
