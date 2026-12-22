package com.oas.server.workflow;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ErrorDefinition;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WorkflowStaffingService {
  private static final ErrorDefinition NODE_RETIREMENT_CONFLICT =
      new ErrorDefinition(
          "NODE_RETIREMENT_CONFLICT",
          org.springframework.http.HttpStatus.CONFLICT,
          ErrorDefinition.FailureKind.EXPECTED,
          "Only a non-root leaf without unfinished dependencies can retire.");

  public record Assignment(
      UUID workflowId,
      UUID nodeId,
      UUID expectedOccupantId,
      @com.fasterxml.jackson.annotation.JsonProperty(required = true) long expectedVersion) {}

  private record Occupant(UUID userId, UUID unitId, String unitName) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AuditWriter audit;
  private final com.oas.server.workflow.execution.WorkflowExecution execution;
  private final com.oas.server.workflow.execution.WorkflowExecutionReader reader;
  private final TransactionTemplate transactions;

  public WorkflowStaffingService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AuditWriter audit,
      com.oas.server.workflow.execution.WorkflowExecution execution,
      com.oas.server.workflow.execution.WorkflowExecutionReader reader,
      org.springframework.transaction.PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.audit = audit;
    this.execution = execution;
    this.reader = reader;
    this.transactions = new TransactionTemplate(manager);
  }

  public void replace(UUID actor, Assignment assignment, UUID replacement, String reason) {
    validate(assignment, reason);
    if (replacement == null)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.REPLACEMENT_REQUIRED);
    transactions.executeWithoutResult(
        status -> {
          guard.acquire(false);
          lockWorkflow(assignment);
          Occupant old = current(assignment);
          Occupant next = eligible(assignment, replacement);
          Occupant source = old == null ? previousUnit(assignment) : old;
          authorize(actor, "workflow.occupant_manage", source, next);
          if (old != null && old.userId().equals(replacement))
            throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.SAME_OCCUPANT);
          close(assignment);
          open(assignment, next);
          execution.notifyInheritance(assignment.nodeId(), next.userId());
          record(actor, assignment, "REPLACE_OCCUPANT", reason, source, next, true);
        });
  }

  public void swap(UUID actor, Assignment first, Assignment second, String reason) {
    validate(first, reason);
    validate(second, reason);
    if (first.nodeId().equals(second.nodeId())
        || first.expectedOccupantId() == null
        || second.expectedOccupantId() == null
        || first.expectedOccupantId().equals(second.expectedOccupantId()))
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.SWAP_INVALID);
    transactions.executeWithoutResult(
        status -> {
          guard.acquire(false);
          List<Assignment> ordered =
              java.util.stream.Stream.of(first, second)
                  .sorted(java.util.Comparator.comparing(a -> a.workflowId().toString()))
                  .toList();
          lockWorkflow(ordered.getFirst());
          if (!first.workflowId().equals(second.workflowId())) lockWorkflow(ordered.getLast());
          else if (first.expectedVersion() != second.expectedVersion())
            throw new WorkflowConfigurationService.StaleWorkflow();
          Occupant a = current(first), b = current(second);
          if (a == null || b == null) throw new WorkflowConfigurationService.StaleWorkflow();
          Occupant nextA = eligible(first, b.userId()), nextB = eligible(second, a.userId());
          authorize(actor, "workflow.occupant_manage", a, b);
          close(first);
          close(second);
          open(first, nextA);
          open(second, nextB);
          execution.notifyInheritance(first.nodeId(), nextA.userId());
          execution.notifyInheritance(second.nodeId(), nextB.userId());
          record(actor, first, "SWAP_OCCUPANTS", reason, a, b, true);
          record(
              actor,
              second,
              "SWAP_OCCUPANTS",
              reason,
              b,
              a,
              !first.workflowId().equals(second.workflowId()));
        });
  }

  public UUID addLeaf(
      UUID actor, UUID workflow, UUID parent, UUID role, UUID user, long version, String reason) {
    var parentAssignment = new Assignment(workflow, parent, null, version);
    validate(parentAssignment, reason);
    return transactions.execute(
        status -> {
          guard.acquire(false);
          lockWorkflow(parentAssignment);
          var parentRow =
              jdbc.queryForMap(
                  """
          SELECT vn.id AS parent_id,v.id AS version_id,o.user_id
          FROM workflow_version_nodes vn JOIN workflow_versions v ON v.id=vn.version_id
          JOIN workflow_nodes n ON n.id=vn.node_id AND n.retired_at IS NULL
          LEFT JOIN node_occupancies o ON o.node_id=n.id AND o.ended_at IS NULL
          WHERE v.workflow_id=? AND v.ended_at IS NULL AND n.id=?
          """,
                  workflow,
                  parent);
          var parentOccupant = eligible(parentAssignment, (UUID) parentRow.get("user_id"));
          UUID node = UUID.randomUUID();
          var assignment = new Assignment(workflow, node, null, version);
          jdbc.update("INSERT INTO workflow_nodes(id,workflow_id) VALUES (?,?)", node, workflow);
          jdbc.update(
              """
          INSERT INTO workflow_version_nodes(id,workflow_id,version_id,node_id,parent_version_node_id,required_role_id,required_role_name_at_add)
          SELECT ?,?,?,?,?,id,display_name FROM roles WHERE id=?
          """,
              UUID.randomUUID(),
              workflow,
              parentRow.get("version_id"),
              node,
              parentRow.get("parent_id"),
              role);
          Occupant next = eligible(assignment, user);
          authorize(actor, "workflow.leaf_manage", parentOccupant, next);
          open(assignment, next);
          record(actor, assignment, "ADD_LEAF", reason, null, next, true, parentOccupant);
          return node;
        });
  }

  public void retire(UUID actor, UUID workflow, UUID node, long version, String reason) {
    var target = new Assignment(workflow, node, null, version);
    validate(target, reason);
    transactions.executeWithoutResult(
        status -> {
          guard.acquire(false);
          lockWorkflow(target);
          var old = scopeOccupant(target);
          var shape =
              jdbc.queryForMap(
                  """
          SELECT p.node_id AS parent,EXISTS(
            SELECT 1 FROM workflow_version_nodes child JOIN workflow_nodes cn ON cn.id=child.node_id
            WHERE child.parent_version_node_id=vn.id AND cn.retired_at IS NULL
          ) AS has_children
          FROM workflow_version_nodes vn JOIN workflow_versions v ON v.id=vn.version_id
          LEFT JOIN workflow_version_nodes p ON p.id=vn.parent_version_node_id
          WHERE v.workflow_id=? AND v.ended_at IS NULL AND vn.node_id=?
          """,
                  workflow,
                  node);
          UUID parent = (UUID) shape.get("parent");
          var parentOccupant =
              parent == null
                  ? null
                  : scopeOccupant(new Assignment(workflow, parent, null, version));
          authorize(actor, "workflow.leaf_manage", old, parentOccupant);
          if (parent == null
              || Boolean.TRUE.equals(shape.get("has_children"))
              || reader.hasUnfinishedDependency(workflow, node))
            throw new com.oas.server.media.MediaProblem(NODE_RETIREMENT_CONFLICT);
          close(target);
          jdbc.update(
              "UPDATE workflow_nodes SET retired_at=GREATEST(clock_timestamp(),created_at) WHERE id=?",
              node);
          execution.cancelAcknowledgements(node, actor, audit.actorSnapshot(actor), reason);
          record(actor, target, "RETIRE_NODE", reason, old, null, true, parentOccupant);
        });
  }

  private Occupant scopeOccupant(Assignment assignment) {
    Occupant active = currentOccupant(assignment);
    return active == null ? previousUnit(assignment) : active;
  }

  public UUID pause(UUID actor, UUID workflow, UUID pauseId, long version, String reason) {
    var assignment = new Assignment(workflow, workflow, null, version);
    validate(assignment, reason);
    return transactions.execute(
        status -> {
          guard.acquire(false);
          lockWorkflow(assignment);
          boolean superUser =
              Boolean.TRUE.equals(
                  jdbc.queryForObject(
                      """
          SELECT EXISTS(SELECT 1 FROM users u JOIN roles r ON r.id=u.role_id
          WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='super_user')
          """,
                      Boolean.class,
                      actor));
          var affected =
              jdbc.query(
                  """
          SELECT DISTINCT unit.id,unit.name
          FROM workflow_nodes n
          LEFT JOIN node_occupancies o ON o.node_id=n.id AND o.ended_at IS NULL
          LEFT JOIN users u ON u.id=o.user_id
          LEFT JOIN LATERAL (
            SELECT unit_id_at_start FROM node_occupancies h WHERE h.node_id=n.id
            ORDER BY h.ended_at DESC NULLS LAST,h.started_at DESC,h.id DESC LIMIT 1
          ) last ON true
          LEFT JOIN organizational_units unit ON unit.id=COALESCE(u.unit_id,last.unit_id_at_start)
          WHERE n.workflow_id=? AND (EXISTS (
            SELECT 1 FROM workflow_version_nodes vn JOIN workflow_versions v ON v.id=vn.version_id
            WHERE vn.node_id=n.id AND v.ended_at IS NULL AND n.retired_at IS NULL
          ) OR EXISTS (
            SELECT 1 FROM workflow_version_nodes vn JOIN instance_steps s ON s.version_node_id=vn.id
            JOIN workflow_instances i ON i.id=s.instance_id AND i.state='ACTIVE'
            WHERE vn.node_id=n.id AND NOT EXISTS(SELECT 1 FROM review_actions a WHERE a.step_id=s.id)
          ))
          """,
                  (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
                  workflow);
          if (!superUser) {
            if (affected.isEmpty() || affected.stream().anyMatch(u -> u.id() == null))
              throw new com.oas.server.common.ForbiddenOperation();
            authorize(
                actor,
                "workflow.pause",
                affected.stream()
                    .map(u -> new Occupant(null, u.id(), u.name()))
                    .toArray(Occupant[]::new));
          }
          String authority = superUser ? "SUPER_USER" : "HR";
          UUID id = pauseId == null ? UUID.randomUUID() : pauseId;
          if (pauseId == null) {
            jdbc.update(
                "INSERT INTO workflow_pauses(id,workflow_id,authority_class,imposed_by,impose_reason) VALUES (?,?,?,?,?)",
                id,
                workflow,
                authority,
                actor,
                reason);
          } else {
            authority =
                jdbc.queryForObject(
                    "SELECT authority_class FROM workflow_pauses WHERE id=? AND workflow_id=? AND lifted_at IS NULL",
                    String.class,
                    id,
                    workflow);
            if (!superUser && !"HR".equals(authority))
              throw new com.oas.server.common.ForbiddenOperation();
            jdbc.update(
                "UPDATE workflow_pauses SET lifted_at=clock_timestamp(),lifted_by=?,lift_reason=? WHERE id=?",
                actor,
                reason,
                id);
          }
          jdbc.update("UPDATE workflows SET version=version+1 WHERE id=?", workflow);
          String snapshot = audit.actorSnapshot(actor);
          String context =
              jdbc.queryForObject(
                  "SELECT jsonb_build_object('pauseId',?::uuid,'authorityClass',?::text)::text",
                  String.class,
                  id,
                  authority);
          String kind = pauseId == null ? "PAUSE" : "LIFT_PAUSE";
          jdbc.update(
              "INSERT INTO workflow_changes(id,workflow_id,actor_user_id,change_kind,reason,actor_snapshot,context) VALUES (?,?,?,?,?,?::jsonb,?::jsonb)",
              UUID.randomUUID(),
              workflow,
              actor,
              kind,
              reason,
              snapshot,
              context);
          audit.append(
              UUID.randomUUID(),
              actor,
              false,
              "workflow." + kind.toLowerCase(java.util.Locale.ROOT),
              "workflow",
              workflow,
              reason,
              snapshot,
              context,
              affected.stream().anyMatch(u -> u.id() == null) ? List.of() : affected);
          return id;
        });
  }

  private void validate(Assignment assignment, String reason) {
    if (assignment == null
        || assignment.workflowId() == null
        || assignment.nodeId() == null
        || assignment.expectedVersion() < 0
        || reason == null
        || reason.isBlank()
        || reason.length() > 1000)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.ASSIGNMENT_INVALID);
  }

  private void lockWorkflow(Assignment a) {
    Long version =
        jdbc.queryForObject(
            "SELECT version FROM workflows WHERE id=? FOR UPDATE", Long.class, a.workflowId());
    if (version != a.expectedVersion()) throw new WorkflowConfigurationService.StaleWorkflow();
  }

  private Occupant current(Assignment a) {
    Occupant old = currentOccupant(a);
    if (!java.util.Objects.equals(old == null ? null : old.userId(), a.expectedOccupantId()))
      throw new WorkflowConfigurationService.StaleWorkflow();
    return old;
  }

  private Occupant currentOccupant(Assignment a) {
    var nodes =
        jdbc.query(
            "SELECT no.user_id,u.unit_id,o.name FROM workflow_version_nodes vn JOIN workflow_versions v ON v.id=vn.version_id AND v.ended_at IS NULL LEFT JOIN node_occupancies no ON no.node_id=vn.node_id AND no.workflow_id=vn.workflow_id AND no.ended_at IS NULL LEFT JOIN users u ON u.id=no.user_id LEFT JOIN organizational_units o ON o.id=u.unit_id WHERE vn.workflow_id=? AND vn.node_id=? AND EXISTS(SELECT 1 FROM workflow_nodes n WHERE n.id=vn.node_id AND n.retired_at IS NULL)",
            (rs, n) ->
                new Occupant(
                    rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)),
            a.workflowId(),
            a.nodeId());
    if (nodes.isEmpty())
      throw new com.oas.server.common.ContractProblem(
          com.oas.server.common.CommonErrors.RESOURCE_NOT_FOUND);
    Occupant old = nodes.getFirst();
    return old.userId() == null ? null : old;
  }

  private Occupant previousUnit(Assignment a) {
    return jdbc
        .query(
            """
        SELECT o.id,o.name FROM node_occupancies h JOIN organizational_units o ON o.id=h.unit_id_at_start
        WHERE h.workflow_id=? AND h.node_id=? AND h.ended_at IS NOT NULL
        ORDER BY h.ended_at DESC,h.started_at DESC,h.id DESC LIMIT 1
        """,
            (rs, n) -> new Occupant(null, rs.getObject(1, UUID.class), rs.getString(2)),
            a.workflowId(),
            a.nodeId())
        .stream()
        .findFirst()
        .orElse(null);
  }

  private Occupant eligible(Assignment a, UUID user) {
    var rows =
        jdbc.query(
            "SELECT u.id,u.unit_id,o.name FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units o ON o.id=u.unit_id JOIN workflow_version_nodes vn ON vn.required_role_id=u.role_id JOIN workflow_versions v ON v.id=vn.version_id AND v.ended_at IS NULL WHERE vn.workflow_id=? AND vn.node_id=? AND u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.active AND r.role_key<>'super_user' AND o.active AND o.is_hr=false AND EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=u.role_id AND p.permission_key='letter.review') AND EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=u.role_id AND p.permission_key='letter.acknowledge')",
            (rs, n) ->
                new Occupant(
                    rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)),
            a.workflowId(),
            a.nodeId(),
            user);
    if (rows.isEmpty())
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.OCCUPANT_INELIGIBLE);
    if (jdbc.queryForObject(
            "SELECT count(*) FROM workflow_version_nodes vn JOIN instance_steps st ON st.version_node_id=vn.id JOIN workflow_instances wi ON wi.id=st.instance_id AND wi.state='ACTIVE' JOIN users u ON u.id=? WHERE vn.workflow_id=? AND vn.node_id=? AND vn.required_role_id<>u.role_id",
            Integer.class,
            user,
            a.workflowId(),
            a.nodeId())
        > 0)
      throw new com.oas.server.common.InvalidInput(
          WorkflowInputErrors.CONTINUING_RESPONSIBILITY_MISMATCH);
    return rows.getFirst();
  }

  private void authorize(UUID actor, String capability, Occupant... affected) {
    if (jdbc.queryForObject(
            "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='super_user'",
            Integer.class,
            actor)
        > 0) return;
    for (Occupant occupant : affected) {
      if (occupant == null
          || jdbc.queryForObject(
                  "SELECT count(*) FROM users a JOIN organizational_units au ON au.id=a.unit_id JOIN hr_scopes hs ON hs.hr_user_id=a.id WHERE a.id=? AND a.account_status='ACTIVE' AND NOT a.must_change_password AND au.active AND au.is_hr AND EXISTS(SELECT 1 FROM roles ar WHERE ar.id=a.role_id AND ar.active) AND (EXISTS(SELECT 1 FROM individual_grants ig JOIN permissions p ON p.id=ig.permission_id WHERE ig.user_id=a.id AND p.permission_key=?) OR EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=a.role_id AND p.permission_key=?)) AND (hs.scope_kind='ALL_UNITS' OR EXISTS(SELECT 1 FROM hr_scope_units hu WHERE hu.hr_user_id=a.id AND hu.unit_id=?))",
                  Integer.class,
                  actor,
                  capability,
                  capability,
                  occupant.unitId())
              == 0) throw new com.oas.server.common.ForbiddenOperation();
    }
  }

  private void close(Assignment a) {
    jdbc.update(
        "UPDATE node_occupancies SET ended_at=GREATEST(clock_timestamp(),started_at) WHERE workflow_id=? AND node_id=? AND ended_at IS NULL",
        a.workflowId(),
        a.nodeId());
  }

  private void open(Assignment a, Occupant occupant) {
    jdbc.update(
        """
        INSERT INTO node_occupancies(id,workflow_id,node_id,user_id,unit_id_at_start,started_at)
        VALUES (?,?,?,?,?,GREATEST(clock_timestamp(),COALESCE((
          SELECT max(action.occurred_at)+interval '1 microsecond'
          FROM review_actions action
          JOIN instance_steps step ON step.id=action.step_id
          JOIN workflow_version_nodes node ON node.id=step.version_node_id
          JOIN workflow_instances instance ON instance.id=step.instance_id
          WHERE node.node_id=? AND instance.state='ACTIVE'
        ),'-infinity'::timestamptz)))
        """,
        UUID.randomUUID(),
        a.workflowId(),
        a.nodeId(),
        occupant.userId(),
        occupant.unitId(),
        a.nodeId());
  }

  private void record(
      UUID actor,
      Assignment assignment,
      String kind,
      String reason,
      Occupant old,
      Occupant next,
      boolean incrementVersion,
      Occupant... additional) {
    UUID workflow = assignment.workflowId();
    if (incrementVersion)
      jdbc.update("UPDATE workflows SET version=version+1 WHERE id=?", workflow);
    String snapshot = audit.actorSnapshot(actor);
    String context =
        jdbc.queryForObject(
            "SELECT jsonb_build_object('nodeId',?::uuid,'oldUserId',?::uuid,'newUserId',?::uuid,'oldUnitId',?::uuid,'newUnitId',?::uuid)::text",
            String.class,
            assignment.nodeId(),
            old == null ? null : old.userId(),
            next == null ? null : next.userId(),
            old == null ? null : old.unitId(),
            next == null ? null : next.unitId());
    jdbc.update(
        "INSERT INTO workflow_changes(id,workflow_id,actor_user_id,change_kind,reason,actor_snapshot,context) VALUES (?,?,?,?,?,?::jsonb,?::jsonb)",
        UUID.randomUUID(),
        workflow,
        actor,
        kind,
        reason,
        snapshot,
        context);
    var units = new java.util.LinkedHashMap<UUID, AuditWriter.Unit>();
    if (old != null) units.put(old.unitId(), new AuditWriter.Unit(old.unitId(), old.unitName()));
    if (next != null)
      units.put(next.unitId(), new AuditWriter.Unit(next.unitId(), next.unitName()));
    for (var unit : additional)
      if (unit != null)
        units.put(unit.unitId(), new AuditWriter.Unit(unit.unitId(), unit.unitName()));
    audit.append(
        UUID.randomUUID(),
        actor,
        false,
        "workflow." + kind.toLowerCase(java.util.Locale.ROOT),
        "workflow",
        workflow,
        reason,
        snapshot,
        context,
        (old == null && !kind.equals("ADD_LEAF"))
                || java.util.Arrays.stream(additional).anyMatch(java.util.Objects::isNull)
            ? List.of()
            : List.copyOf(units.values()));
  }
}
