package com.oas.server.workflow;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ErrorDefinition;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WorkflowConfigurationService {
  private static final ErrorDefinition WORKFLOW_NOT_CLEAN =
      new ErrorDefinition(
          "WORKFLOW_NOT_CLEAN",
          org.springframework.http.HttpStatus.CONFLICT,
          ErrorDefinition.FailureKind.EXPECTED,
          "Unfinished instances prevent activation.");

  public record Created(UUID id, String name, String mode, UUID versionId, long version) {}

  public record Workflow(UUID id, String name, String mode, long version) {}

  public static class StaleWorkflow extends RuntimeException {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AuditWriter audit;
  private final TransactionTemplate transactions;

  private final com.oas.server.workflow.execution.WorkflowExecution execution;
  private final com.oas.server.workflow.execution.WorkflowExecutionReader reader;

  public WorkflowConfigurationService(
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

  public Created create(UUID actor, String name, List<WorkflowTree.Node> nodes) {
    WorkflowTree.validate(nodes);
    if (nodes.stream().anyMatch(n -> n.nodeId() != null))
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.CREATION_REQUIRES_NEW_NODES);
    if (name == null || name.isBlank() || name.length() > 250)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.WORKFLOW_NAME_INVALID);
    return transactions.execute(
        status -> {
          guard.acquire(false);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='super_user'",
                  Integer.class,
                  actor)
              == 0) throw new com.oas.server.common.ForbiddenOperation();
          UUID workflow = UUID.randomUUID(), version = UUID.randomUUID();
          jdbc.update(
              "INSERT INTO workflows(id,name,mode) VALUES (?,?,'CLOSED')", workflow, name.trim());
          jdbc.update(
              "INSERT INTO workflow_versions(id,workflow_id,version_number) VALUES (?,?,1)",
              version,
              workflow);
          var affected = new HashMap<UUID, AuditWriter.Unit>();
          writeTree(workflow, version, nodes, Map.of(), affected);
          String actorSnapshot = audit.actorSnapshot(actor);
          jdbc.update(
              "INSERT INTO workflow_changes(id,workflow_id,actor_user_id,change_kind,actor_snapshot,context) VALUES (?,?,?,'CREATE',?::jsonb,jsonb_build_object('versionId',?::uuid))",
              UUID.randomUUID(),
              workflow,
              actor,
              actorSnapshot,
              version);
          audit.append(
              UUID.randomUUID(),
              actor,
              false,
              "workflow.create",
              "workflow",
              workflow,
              null,
              actorSnapshot,
              "{}",
              List.copyOf(affected.values()));
          return new Created(workflow, name.trim(), "CLOSED", version, 0);
        });
  }

  private void writeTree(
      UUID workflow,
      UUID version,
      List<WorkflowTree.Node> nodes,
      Map<UUID, UUID> previous,
      Map<UUID, AuditWriter.Unit> affected) {
    var stableIds = new HashMap<String, UUID>();
    var versionIds = new HashMap<String, UUID>();
    for (var node : nodes) {
      var unit =
          jdbc.query(
              """
          SELECT o.id,o.name FROM users u JOIN organizational_units o ON o.id=u.unit_id
          JOIN roles r ON r.id=u.role_id
          WHERE u.id=? AND u.role_id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password
            AND o.active AND NOT o.is_hr AND r.active AND r.role_key<>'super_user'
            AND 2=(SELECT count(*) FROM role_grants g JOIN permissions p ON p.id=g.permission_id
              WHERE g.role_id=r.id AND p.permission_key IN ('letter.review','letter.acknowledge'))
          """,
              (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
              node.occupantUserId(),
              node.requiredRoleId());
      if (unit.isEmpty())
        throw new com.oas.server.common.InvalidInput(
            WorkflowInputErrors.WORKFLOW_OCCUPANT_INELIGIBLE);
      affected.put(unit.getFirst().id(), unit.getFirst());
      UUID stableId = node.nodeId();
      if (stableId == null) {
        stableId = UUID.randomUUID();
        jdbc.update("INSERT INTO workflow_nodes(id,workflow_id) VALUES (?,?)", stableId, workflow);
      }
      stableIds.put(node.clientKey(), stableId);
      versionIds.put(node.clientKey(), UUID.randomUUID());
    }
    var pending = new java.util.ArrayList<>(nodes);
    var inserted = new java.util.HashSet<String>();
    while (!pending.isEmpty()) {
      var iterator = pending.iterator();
      while (iterator.hasNext()) {
        var node = iterator.next();
        if (node.parentClientKey() != null && !inserted.contains(node.parentClientKey())) continue;
        UUID stable = stableIds.get(node.clientKey());
        jdbc.update(
            """
            INSERT INTO workflow_version_nodes(id,workflow_id,version_id,node_id,parent_version_node_id,required_role_id,required_role_name_at_add,added_at)
            SELECT ?,?,?,?,?,id,display_name,clock_timestamp() FROM roles WHERE id=?
            """,
            versionIds.get(node.clientKey()),
            workflow,
            version,
            stable,
            versionIds.get(node.parentClientKey()),
            node.requiredRoleId());
        if (!node.occupantUserId().equals(previous.get(stable)))
          jdbc.update(
              """
              INSERT INTO node_occupancies(id,workflow_id,node_id,user_id,unit_id_at_start,started_at)
              SELECT ?,?,?,id,unit_id,clock_timestamp() FROM users WHERE id=?
              """,
              UUID.randomUUID(),
              workflow,
              stable,
              node.occupantUserId());
        inserted.add(node.clientKey());
        iterator.remove();
      }
    }
  }

  @org.springframework.transaction.annotation.Transactional
  public Created activate(
      UUID actor, UUID workflow, long expected, String reason, List<WorkflowTree.Node> nodes) {
    WorkflowTree.validate(nodes);
    var old = administrativeWorkflow(actor, workflow);
    checkChange(old, expected, reason);
    if (reader.unfinishedInstances(workflow) > 0)
      throw new com.oas.server.media.MediaProblem(WORKFLOW_NOT_CLEAN);
    UUID previousVersion =
        jdbc.queryForObject(
            "SELECT id FROM workflow_versions WHERE workflow_id=? AND ended_at IS NULL",
            UUID.class,
            workflow);
    var previous = new HashMap<UUID, UUID>();
    jdbc.query(
        """
        SELECT n.id,o.user_id FROM workflow_nodes n JOIN workflow_version_nodes vn ON vn.node_id=n.id
        LEFT JOIN node_occupancies o ON o.node_id=n.id AND o.ended_at IS NULL
        WHERE n.retired_at IS NULL AND vn.version_id=?
        """,
        rs -> {
          previous.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class));
        },
        previousVersion);
    var continuing = new HashMap<UUID, UUID>();
    for (var node : nodes) {
      if (node.nodeId() != null
          && (!previous.containsKey(node.nodeId())
              || continuing.putIfAbsent(node.nodeId(), node.occupantUserId()) != null))
        throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.CONTINUING_NODE_INVALID);
    }
    var affected = new HashMap<UUID, AuditWriter.Unit>();
    affectedUnits(workflow).forEach(u -> affected.put(u.id(), u));
    String snapshot = audit.actorSnapshot(actor);
    for (var entry : previous.entrySet()) {
      UUID node = entry.getKey();
      if (!java.util.Objects.equals(entry.getValue(), continuing.get(node)))
        jdbc.update(
            "UPDATE node_occupancies SET ended_at=GREATEST(clock_timestamp(),started_at) WHERE node_id=? AND ended_at IS NULL",
            node);
      if (!continuing.containsKey(node)) {
        jdbc.update(
            "UPDATE workflow_nodes SET retired_at=GREATEST(clock_timestamp(),created_at) WHERE id=?",
            node);
        execution.cancelAcknowledgements(node, actor, snapshot, reason);
      }
    }
    jdbc.update(
        "UPDATE workflow_versions SET ended_at=GREATEST(clock_timestamp(),activated_at) WHERE id=?",
        previousVersion);
    UUID next = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO workflow_versions(id,workflow_id,version_number,activated_at)
        SELECT ?,workflow_id,version_number+1,clock_timestamp() FROM workflow_versions WHERE id=?
        """,
        next,
        previousVersion);
    writeTree(workflow, next, nodes, previous, affected);
    continuing.forEach(
        (node, user) -> {
          if (!user.equals(previous.get(node))) execution.notifyInheritance(node, user);
        });
    String context =
        jdbc.queryForObject(
            """
        SELECT jsonb_build_object('beforeVersionId',?::uuid,'afterVersionId',?::uuid)::text
        """,
            String.class,
            previousVersion,
            next);
    recordChange(
        actor,
        workflow,
        UUID.randomUUID(),
        "ACTIVATE_VERSION",
        reason,
        snapshot,
        context,
        List.copyOf(affected.values()));
    return new Created(workflow, old.name(), old.mode(), next, expected + 1);
  }

  public record Termination(UUID workflowId, long version, String mode, long affectedInstances) {}

  @org.springframework.transaction.annotation.Transactional
  public Termination terminationImpact(UUID actor, UUID workflow) {
    var old = administrativeWorkflow(actor, workflow);
    return new Termination(
        workflow, old.version(), old.mode(), reader.unfinishedInstances(workflow));
  }

  @org.springframework.transaction.annotation.Transactional
  public Termination terminate(
      UUID actor, UUID workflow, long expected, String reason, boolean confirm) {
    if (!confirm)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.CONFIRMATION_REQUIRED);
    var old = administrativeWorkflow(actor, workflow);
    checkChange(old, expected, reason);
    long count = reader.unfinishedInstances(workflow);
    UUID change = UUID.randomUUID();
    String context =
        jdbc.queryForObject(
            """
        SELECT jsonb_build_object('beforeMode',?::text,'afterMode','CLOSED','affectedInstances',?::bigint)::text
        """,
            String.class,
            old.mode(),
            count);
    var units = new HashMap<UUID, AuditWriter.Unit>();
    affectedUnits(workflow).forEach(u -> units.put(u.id(), u));
    execution.unfinishedAuthorUnits(workflow).forEach(u -> units.put(u.id(), u));
    recordChange(
        actor,
        workflow,
        change,
        "TERMINATE",
        reason,
        audit.actorSnapshot(actor),
        context,
        List.copyOf(units.values()));
    execution.terminate(workflow, change);
    jdbc.update("UPDATE workflows SET mode='CLOSED' WHERE id=?", workflow);
    return new Termination(workflow, expected + 1, "CLOSED", count);
  }

  private Workflow administrativeWorkflow(UUID actor, UUID workflow) {
    guard.acquire(false);
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS(SELECT 1 FROM users u JOIN roles r ON r.id=u.role_id
        JOIN organizational_units o ON o.id=u.unit_id
        WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password
          AND r.active AND o.active AND r.role_key='super_user')
        """,
            Boolean.class,
            actor))) throw new com.oas.server.common.ForbiddenOperation();
    return jdbc.queryForObject(
        "SELECT id,name,mode,version FROM workflows WHERE id=? FOR UPDATE",
        (rs, n) ->
            new Workflow(
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4)),
        workflow);
  }

  private void checkChange(Workflow current, long expected, String reason) {
    if (expected < 0 || reason == null || reason.isBlank() || reason.length() > 1000)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.WORKFLOW_TRANSITION_INVALID);
    if (current.version() != expected) throw new StaleWorkflow();
  }

  private List<AuditWriter.Unit> affectedUnits(UUID workflow) {
    return jdbc.query(
        """
        SELECT DISTINCT o.id,o.name FROM workflow_nodes n
        LEFT JOIN LATERAL (SELECT h.user_id,h.ended_at,h.unit_id_at_start FROM node_occupancies h
          WHERE h.node_id=n.id ORDER BY h.ended_at DESC NULLS FIRST,h.started_at DESC,h.id DESC LIMIT 1) h ON true
        LEFT JOIN users u ON u.id=h.user_id AND h.ended_at IS NULL
        JOIN organizational_units o ON o.id=coalesce(u.unit_id,h.unit_id_at_start)
        WHERE n.workflow_id=? AND n.retired_at IS NULL ORDER BY o.id
        """,
        (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
        workflow);
  }

  private void recordChange(
      UUID actor,
      UUID workflow,
      UUID change,
      String kind,
      String reason,
      String snapshot,
      String context,
      List<AuditWriter.Unit> units) {
    jdbc.update(
        """
        INSERT INTO workflow_changes(id,workflow_id,actor_user_id,change_kind,reason,actor_snapshot,context,occurred_at)
        VALUES (?,?,?,?,?,?::jsonb,?::jsonb,clock_timestamp())
        """,
        change,
        workflow,
        actor,
        kind,
        reason,
        snapshot,
        context);
    jdbc.update("UPDATE workflows SET version=version+1 WHERE id=?", workflow);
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
        units);
  }

  public Workflow rename(
      UUID actor, UUID workflowId, String name, long expectedVersion, String reason) {
    if (name == null
        || name.isBlank()
        || name.length() > 250
        || reason == null
        || reason.isBlank()
        || reason.length() > 1000
        || expectedVersion < 0)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.WORKFLOW_UPDATE_INVALID);
    return transactions.execute(
        status -> {
          guard.acquire(false);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='super_user'",
                  Integer.class,
                  actor)
              == 0) throw new com.oas.server.common.ForbiddenOperation();
          Workflow old =
              jdbc.queryForObject(
                  "SELECT id,name,mode,version FROM workflows WHERE id=? FOR UPDATE",
                  (rs, n) ->
                      new Workflow(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getString(3),
                          rs.getLong(4)),
                  workflowId);
          if (old.version() != expectedVersion) throw new StaleWorkflow();
          jdbc.update(
              "UPDATE workflows SET name=?,version=version+1 WHERE id=?", name.trim(), workflowId);
          String snapshot = audit.actorSnapshot(actor);
          String context =
              jdbc.queryForObject(
                  "SELECT jsonb_build_object('beforeName',?::text,'afterName',?::text)::text",
                  String.class,
                  old.name(),
                  name.trim());
          var units =
              jdbc.query(
                  "SELECT DISTINCT o.id,o.name FROM node_occupancies no JOIN users u ON u.id=no.user_id JOIN organizational_units o ON o.id=u.unit_id WHERE no.workflow_id=? AND no.ended_at IS NULL ORDER BY o.id",
                  (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
                  workflowId);
          jdbc.update(
              "INSERT INTO workflow_changes(id,workflow_id,actor_user_id,change_kind,reason,actor_snapshot,context) VALUES (?,?,?,'RENAME',?,?::jsonb,?::jsonb)",
              UUID.randomUUID(),
              workflowId,
              actor,
              reason,
              snapshot,
              context);
          audit.append(
              UUID.randomUUID(),
              actor,
              false,
              "workflow.rename",
              "workflow",
              workflowId,
              reason,
              snapshot,
              context,
              units);
          return new Workflow(workflowId, name.trim(), old.mode(), old.version() + 1);
        });
  }

  public Workflow setDraining(
      UUID actor, UUID workflowId, long expectedVersion, String reason, boolean draining) {
    if (reason == null || reason.isBlank() || reason.length() > 1000 || expectedVersion < 0)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.WORKFLOW_TRANSITION_INVALID);
    return transactions.execute(
        status -> {
          guard.acquire(false);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='super_user'",
                  Integer.class,
                  actor)
              == 0) throw new com.oas.server.common.ForbiddenOperation();
          Workflow old =
              jdbc.queryForObject(
                  "SELECT id,name,mode,version FROM workflows WHERE id=? FOR UPDATE",
                  (rs, n) ->
                      new Workflow(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getString(3),
                          rs.getLong(4)),
                  workflowId);
          if (old.version() != expectedVersion) throw new StaleWorkflow();
          String from = draining ? "OPEN" : "DRAINING";
          String to = draining ? "DRAINING" : "OPEN";
          if (!old.mode().equals(from)) throw new InvalidMode();
          jdbc.update("UPDATE workflows SET mode=?,version=version+1 WHERE id=?", to, workflowId);
          String snapshot = audit.actorSnapshot(actor);
          String context =
              jdbc.queryForObject(
                  "SELECT jsonb_build_object('beforeMode',?::text,'afterMode',?::text)::text",
                  String.class,
                  from,
                  to);
          var units =
              jdbc.query(
                  "SELECT DISTINCT o.id,o.name FROM node_occupancies no JOIN users u ON u.id=no.user_id JOIN organizational_units o ON o.id=u.unit_id WHERE no.workflow_id=? AND no.ended_at IS NULL ORDER BY o.id",
                  (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
                  workflowId);
          jdbc.update(
              "INSERT INTO workflow_changes(id,workflow_id,actor_user_id,change_kind,reason,actor_snapshot,context) VALUES (?,?,?,?,?,?::jsonb,?::jsonb)",
              UUID.randomUUID(),
              workflowId,
              actor,
              draining ? "DRAIN" : "END_DRAIN",
              reason,
              snapshot,
              context);
          audit.append(
              UUID.randomUUID(),
              actor,
              false,
              draining ? "workflow.drain" : "workflow.end_draining",
              "workflow",
              workflowId,
              reason,
              snapshot,
              context,
              units);
          return new Workflow(workflowId, old.name(), to, old.version() + 1);
        });
  }

  public static class InvalidMode extends RuntimeException {}

  public Workflow reactivate(UUID actor, UUID workflowId, long expectedVersion, String reason) {
    if (reason == null || reason.isBlank() || reason.length() > 1000 || expectedVersion < 0)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.WORKFLOW_TRANSITION_INVALID);
    return transactions.execute(
        status -> {
          guard.acquire(false);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='super_user'",
                  Integer.class,
                  actor)
              == 0) throw new com.oas.server.common.ForbiddenOperation();
          Workflow old =
              jdbc.queryForObject(
                  "SELECT id,name,mode,version FROM workflows WHERE id=? FOR UPDATE",
                  (rs, n) ->
                      new Workflow(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getString(3),
                          rs.getLong(4)),
                  workflowId);
          if (old.version() != expectedVersion) throw new StaleWorkflow();
          if (!old.mode().equals("CLOSED")) throw new InvalidMode();
          if (reader.unfinishedInstances(workflowId) > 0) throw new InvalidMode();
          int total =
              jdbc.queryForObject(
                  "SELECT count(*) FROM workflow_version_nodes vn JOIN workflow_versions v ON v.id=vn.version_id WHERE v.workflow_id=? AND v.ended_at IS NULL AND EXISTS(SELECT 1 FROM workflow_nodes n WHERE n.id=vn.node_id AND n.retired_at IS NULL)",
                  Integer.class,
                  workflowId);
          int eligible =
              jdbc.queryForObject(
                  "SELECT count(*) FROM workflow_version_nodes vn JOIN workflow_versions v ON v.id=vn.version_id AND v.ended_at IS NULL JOIN node_occupancies no ON no.node_id=vn.node_id AND no.workflow_id=vn.workflow_id AND no.ended_at IS NULL JOIN users u ON u.id=no.user_id AND u.role_id=vn.required_role_id AND u.account_status='ACTIVE' AND NOT u.must_change_password JOIN roles r ON r.id=u.role_id AND r.active JOIN organizational_units o ON o.id=u.unit_id AND o.active AND NOT o.is_hr WHERE v.workflow_id=? AND EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=r.id AND p.permission_key='letter.review') AND EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=r.id AND p.permission_key='letter.acknowledge')",
                  Integer.class,
                  workflowId);
          int reachable =
              jdbc.queryForObject(
                  """
              WITH RECURSIVE tree AS (
                SELECT n.id,n.version_id FROM workflow_version_nodes n JOIN workflow_versions v ON v.id=n.version_id
                WHERE v.workflow_id=? AND v.ended_at IS NULL AND n.parent_version_node_id IS NULL AND EXISTS(SELECT 1 FROM workflow_nodes st WHERE st.id=n.node_id AND st.retired_at IS NULL)
                UNION
                SELECT n.id,n.version_id FROM workflow_version_nodes n JOIN tree t
                ON n.version_id=t.version_id AND n.parent_version_node_id=t.id
                WHERE EXISTS(SELECT 1 FROM workflow_nodes st WHERE st.id=n.node_id AND st.retired_at IS NULL)
              ) SELECT count(*) FROM tree
              """,
                  Integer.class,
                  workflowId);
          if (total == 0 || total != reachable || total != eligible)
            throw new com.oas.server.common.InvalidInput(
                WorkflowInputErrors.WORKFLOW_OCCUPANTS_UNAVAILABLE);
          jdbc.update("UPDATE workflows SET mode='OPEN',version=version+1 WHERE id=?", workflowId);
          String snapshot = audit.actorSnapshot(actor);
          String context = "{\"beforeMode\":\"CLOSED\",\"afterMode\":\"OPEN\"}";
          var units =
              jdbc.query(
                  "SELECT DISTINCT o.id,o.name FROM node_occupancies no JOIN users u ON u.id=no.user_id JOIN organizational_units o ON o.id=u.unit_id WHERE no.workflow_id=? AND no.ended_at IS NULL ORDER BY o.id",
                  (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
                  workflowId);
          jdbc.update(
              "INSERT INTO workflow_changes(id,workflow_id,actor_user_id,change_kind,reason,actor_snapshot,context) VALUES (?,?,?,'REACTIVATE',?,?::jsonb,?::jsonb)",
              UUID.randomUUID(),
              workflowId,
              actor,
              reason,
              snapshot,
              context);
          audit.append(
              UUID.randomUUID(),
              actor,
              false,
              "workflow.reactivate",
              "workflow",
              workflowId,
              reason,
              snapshot,
              context,
              units);
          return new Workflow(workflowId, old.name(), "OPEN", old.version() + 1);
        });
  }
}
