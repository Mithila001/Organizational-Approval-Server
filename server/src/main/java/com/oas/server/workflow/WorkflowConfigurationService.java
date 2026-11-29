package com.oas.server.workflow;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WorkflowConfigurationService {
  public record Created(UUID id, String name, String mode, UUID versionId, long version) {}

  public record Workflow(UUID id, String name, String mode, long version) {}

  public static class StaleWorkflow extends RuntimeException {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AuditWriter audit;
  private final TransactionTemplate transactions;

  public WorkflowConfigurationService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AuditWriter audit,
      org.springframework.transaction.PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.audit = audit;
    this.transactions = new TransactionTemplate(manager);
  }

  public Created create(UUID actor, String name, List<WorkflowTree.Node> nodes) {
    WorkflowTree.validate(nodes);
    if (name == null || name.isBlank() || name.length() > 250)
      throw new IllegalArgumentException("Invalid workflow name");
    return transactions.execute(
        status -> {
          guard.acquire(false);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='SUPER_USER'",
                  Integer.class,
                  actor)
              == 0) throw new SecurityException("Forbidden");
          Map<UUID, AuditWriter.Unit> affected = new HashMap<>();
          Map<String, UUID> nodeIds = new HashMap<>();
          Map<String, UUID> versionNodeIds = new HashMap<>();
          for (var node : nodes) {
            var eligible =
                jdbc.query(
                    "SELECT o.id,o.name FROM users u JOIN organizational_units o ON o.id=u.unit_id JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.role_id=? AND u.account_status='ACTIVE' AND o.active AND NOT o.is_hr AND r.active AND r.role_key<>'SUPER_USER' AND EXISTS (SELECT 1 FROM permissions p WHERE p.permission_key='letter.review' AND (EXISTS(SELECT 1 FROM role_grants rg WHERE rg.role_id=u.role_id AND rg.permission_id=p.id) OR EXISTS(SELECT 1 FROM individual_grants ig WHERE ig.user_id=u.id AND ig.permission_id=p.id)))",
                    (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
                    node.occupantUserId(),
                    node.requiredRoleId());
            if (eligible.isEmpty())
              throw new IllegalArgumentException("Ineligible workflow occupant");
            if (jdbc.queryForObject(
                    "SELECT count(*) FROM permissions p JOIN role_grants g ON g.permission_id=p.id WHERE g.role_id=? AND p.permission_key='letter.acknowledge'",
                    Integer.class,
                    node.requiredRoleId())
                == 0) throw new IllegalArgumentException("Occupant cannot acknowledge outcomes");
            affected.put(eligible.getFirst().id(), eligible.getFirst());
            nodeIds.put(node.clientKey(), UUID.randomUUID());
            versionNodeIds.put(node.clientKey(), UUID.randomUUID());
          }
          UUID workflow = UUID.randomUUID(), version = UUID.randomUUID();
          jdbc.update(
              "INSERT INTO workflows(id,name,mode) VALUES (?,?,'CLOSED')", workflow, name.trim());
          jdbc.update(
              "INSERT INTO workflow_versions(id,workflow_id,version_number) VALUES (?,?,1)",
              version,
              workflow);
          for (var node : nodes)
            jdbc.update(
                "INSERT INTO workflow_nodes(id,workflow_id) VALUES (?,?)",
                nodeIds.get(node.clientKey()),
                workflow);
          // Parents must exist before their children because the version-node parent FK is
          // immediate.
          var pending = new java.util.ArrayList<>(nodes);
          var inserted = new java.util.HashSet<String>();
          while (!pending.isEmpty()) {
            var iterator = pending.iterator();
            while (iterator.hasNext()) {
              var node = iterator.next();
              if (node.parentClientKey() != null && !inserted.contains(node.parentClientKey()))
                continue;
              jdbc.update(
                  "INSERT INTO workflow_version_nodes(id,workflow_id,version_id,node_id,parent_version_node_id,required_role_id,required_role_name_at_add) SELECT ?,?,?,?,?,id,display_name FROM roles WHERE id=?",
                  versionNodeIds.get(node.clientKey()),
                  workflow,
                  version,
                  nodeIds.get(node.clientKey()),
                  versionNodeIds.get(node.parentClientKey()),
                  node.requiredRoleId());
              jdbc.update(
                  "INSERT INTO node_occupancies(id,workflow_id,node_id,user_id,unit_id_at_start) SELECT ?,?,?,id,unit_id FROM users WHERE id=?",
                  UUID.randomUUID(),
                  workflow,
                  nodeIds.get(node.clientKey()),
                  node.occupantUserId());
              inserted.add(node.clientKey());
              iterator.remove();
            }
          }
          String actorSnapshot =
              jdbc.queryForObject(
                  "SELECT jsonb_build_object('username',u.username,'displayName',u.display_name,'roleKey',r.role_key,'roleName',r.display_name)::text FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=?",
                  String.class,
                  actor);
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

  public Workflow rename(
      UUID actor, UUID workflowId, String name, long expectedVersion, String reason) {
    if (name == null
        || name.isBlank()
        || name.length() > 250
        || reason == null
        || reason.isBlank()
        || reason.length() > 1000
        || expectedVersion < 0) throw new IllegalArgumentException("Invalid workflow update");
    return transactions.execute(
        status -> {
          guard.acquire(false);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='SUPER_USER'",
                  Integer.class,
                  actor)
              == 0) throw new SecurityException("Forbidden");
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
          String snapshot =
              jdbc.queryForObject(
                  "SELECT jsonb_build_object('username',u.username,'displayName',u.display_name,'roleKey',r.role_key,'roleName',r.display_name)::text FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=?",
                  String.class,
                  actor);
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
      throw new IllegalArgumentException("Invalid workflow transition");
    return transactions.execute(
        status -> {
          guard.acquire(false);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='SUPER_USER'",
                  Integer.class,
                  actor)
              == 0) throw new SecurityException("Forbidden");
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
          String snapshot =
              jdbc.queryForObject(
                  "SELECT jsonb_build_object('username',u.username,'displayName',u.display_name,'roleKey',r.role_key,'roleName',r.display_name)::text FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=?",
                  String.class,
                  actor);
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
      throw new IllegalArgumentException("Invalid workflow transition");
    return transactions.execute(
        status -> {
          guard.acquire(false);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.role_key='SUPER_USER'",
                  Integer.class,
                  actor)
              == 0) throw new SecurityException("Forbidden");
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
          if (new com.oas.server.workflow.execution.WorkflowExecutionReader(jdbc)
                  .unfinishedInstances(workflowId)
              > 0) throw new InvalidMode();
          int total =
              jdbc.queryForObject(
                  "SELECT count(*) FROM workflow_version_nodes vn JOIN workflow_versions v ON v.id=vn.version_id WHERE v.workflow_id=? AND v.ended_at IS NULL",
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
                WHERE v.workflow_id=? AND v.ended_at IS NULL AND n.parent_version_node_id IS NULL
                UNION
                SELECT n.id,n.version_id FROM workflow_version_nodes n JOIN tree t
                ON n.version_id=t.version_id AND n.parent_version_node_id=t.id
              ) SELECT count(*) FROM tree
              """,
                  Integer.class,
                  workflowId);
          if (total == 0 || total != reachable || total != eligible)
            throw new IllegalArgumentException("Workflow has unavailable occupants");
          jdbc.update("UPDATE workflows SET mode='OPEN',version=version+1 WHERE id=?", workflowId);
          String snapshot =
              jdbc.queryForObject(
                  "SELECT jsonb_build_object('username',u.username,'displayName',u.display_name,'roleKey',r.role_key,'roleName',r.display_name)::text FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=?",
                  String.class,
                  actor);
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
