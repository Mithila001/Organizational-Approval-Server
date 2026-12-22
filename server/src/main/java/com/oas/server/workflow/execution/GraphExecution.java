package com.oas.server.workflow.execution;

import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.workflow.definition.WorkflowGraph.Action;
import com.oas.server.workflow.definition.WorkflowGraph.Type;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class GraphExecution {
  private static final ErrorDefinition TASK_ALREADY_COMPLETED =
      conflictDefinition("TASK_ALREADY_COMPLETED", "This task has already been completed.");
  private static final ErrorDefinition INSTANCE_LIMIT =
      conflictDefinition("INSTANCE_LIMIT", "This workflow has reached its Letter instance limit.");
  private static final ErrorDefinition ROUTE_UNAVAILABLE =
      conflictDefinition("ROUTE_UNAVAILABLE", "The workflow route is currently unavailable.");

  public record Position(UUID workflow, UUID version, UUID group, UUID letter, UUID instance) {}

  public record Destination(UUID checkpoint, Type type, boolean continuing) {}

  public record Fork(UUID letter, UUID revision) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "LetterActionReceipt")
  public record Receipt(
      UUID letterId, UUID instanceId, UUID groupId, UUID revisionId, UUID taskId, String state) {}

  private final JdbcTemplate jdbc;

  public GraphExecution(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public List<Destination> destinations(UUID version, UUID checkpoint, Action action) {
    var rows =
        jdbc.query(
            """
        SELECT es.destination_id,es.destination_type,COALESCE(p.edge_id=es.edge_id,false)
        FROM workflow_edge_signals es LEFT JOIN workflow_primary_routes p
          ON p.version_id=es.version_id AND p.source_id=es.source_id AND p.signal=es.signal
        WHERE es.version_id=? AND es.source_id=? AND es.signal=?
        ORDER BY es.destination_id
        """,
            (rs, n) ->
                new Destination(
                    rs.getObject(1, UUID.class), Type.valueOf(rs.getString(2)), rs.getBoolean(3)),
            version,
            checkpoint,
            action.signal.name());
    if (rows.stream().filter(Destination::continuing).count() != 1
        || rows.stream().anyMatch(row -> !row.continuing() && row.type() == Type.END)
        || rows.stream().filter(row -> row.type() == Type.END || row.type() == Type.HUMAN).count()
            > com.oas.server.workflow.definition.WorkflowGraph.MAX_ACTIONABLE_DESTINATIONS)
      throw conflict("ROUTE_UNAVAILABLE");
    return rows;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public Position start(UUID workflow, UUID version, UUID letter) {
    UUID group = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO execution_groups(id,workflow_id,version_id,instance_count) VALUES (?,?,?,1)",
        group,
        workflow,
        version);
    return startInstance(workflow, version, group, letter);
  }

  private Position startInstance(UUID workflow, UUID version, UUID group, UUID letter) {
    UUID instance = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO workflow_instances(id,letter_id,workflow_id,version_id,group_id,state)
        VALUES (?,?,?,?,?,'ACTIVE')
        """,
        instance,
        letter,
        workflow,
        version,
        group);
    return new Position(workflow, version, group, letter, instance);
  }

  public UUID createTask(Position position, UUID checkpoint, Type type, UUID revision) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO workflow_tasks(id,instance_id,version_id,letter_id,checkpoint_id,
          checkpoint_type,input_revision_id,state)
        VALUES (?,?,?,?,?,?,?,'PENDING')
        """,
        id,
        position.instance(),
        position.version(),
        position.letter(),
        checkpoint,
        type.name(),
        revision);
    return id;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public Receipt advance(
      Position position,
      UUID task,
      UUID inputRevision,
      UUID revision,
      UUID actor,
      Action action,
      String reason,
      String actorSnapshot,
      List<Destination> destinations,
      String state,
      Map<UUID, Fork> forks) {
    if (jdbc.update(
            "UPDATE workflow_tasks SET state='COMPLETED',resolved_at=GREATEST(clock_timestamp(),created_at),version=version+1 WHERE id=? AND state='PENDING'",
            task)
        != 1) throw conflict("TASK_ALREADY_COMPLETED");

    UUID actionId = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO review_actions(id,task_id,instance_id,version_id,letter_id,revision_id,
          actor_user_id,action_kind,reason,actor_snapshot)
        VALUES (?,?,?,?,?,?,?,?,?,?::jsonb)
        """,
        actionId,
        task,
        position.instance(),
        position.version(),
        position.letter(),
        revision,
        actor,
        action.name(),
        reason,
        actorSnapshot);
    jdbc.update(
        """
        INSERT INTO letter_participation(task_id,instance_id,version_id,letter_id,user_id,
          received_revision_id,committed_revision_id)
        VALUES (?,?,?,?,?,?,?)
        """,
        task,
        position.instance(),
        position.version(),
        position.letter(),
        actor,
        inputRevision,
        revision);
    var primary = destinations.stream().filter(Destination::continuing).findFirst().orElseThrow();
    UUID next = null;
    if (primary.type() == Type.END) {
      jdbc.update(
          "UPDATE workflow_instances SET state='FINISHING' WHERE id=?", position.instance());
    } else {
      next = createTask(position, primary.checkpoint(), Type.HUMAN, revision);
    }

    for (var destination : destinations) {
      if (destination.continuing()) continue;
      boolean derived = destination.type() == Type.HUMAN;
      if (derived) derive(position, destination.checkpoint(), forks.get(destination.checkpoint()));
      jdbc.update(
          """
          INSERT INTO workflow_dispatches(id,action_id,version_id,letter_id,source_revision_id,
            destination_id,destination_type,state,source_status,resolved_at)
          VALUES (?,?,?,?,?,?,?,?,?,CASE WHEN ? THEN now() END)
          """,
          UUID.randomUUID(),
          actionId,
          position.version(),
          position.letter(),
          revision,
          destination.checkpoint(),
          destination.type().name(),
          derived ? "COMPLETED" : "PENDING",
          state,
          derived);
    }
    completeGroup(position.group());
    return new Receipt(
        position.letter(), position.instance(), position.group(), revision, next, state);
  }

  private void derive(Position parent, UUID checkpoint, Fork fork) {
    if (jdbc.update(
            "UPDATE execution_groups SET instance_count=instance_count+1 WHERE id=? AND instance_count<100",
            parent.group())
        != 1) throw conflict("INSTANCE_LIMIT");
    var position =
        startInstance(parent.workflow(), parent.version(), parent.group(), fork.letter());
    createTask(position, checkpoint, Type.HUMAN, fork.revision());
  }

  public void completeGroup(UUID group) {
    jdbc.update(
        """
        UPDATE workflow_instances i SET state='COMPLETED',ended_at=GREATEST(clock_timestamp(),i.started_at)
        WHERE i.group_id=? AND i.state='FINISHING' AND NOT EXISTS(
          SELECT 1 FROM review_actions a JOIN workflow_dispatches d ON d.action_id=a.id
          WHERE a.instance_id=i.id AND d.state='PENDING')
        """,
        group);
    jdbc.update(
        """
        UPDATE execution_groups g SET completed_at=GREATEST(clock_timestamp(),g.started_at)
        WHERE g.id=? AND g.completed_at IS NULL AND g.terminated_at IS NULL
          AND NOT EXISTS(SELECT 1 FROM workflow_instances i WHERE i.group_id=g.id AND i.state IN ('ACTIVE','FINISHING'))
          AND NOT EXISTS(
            SELECT 1 FROM workflow_instances i JOIN review_actions a ON a.instance_id=i.id
            JOIN workflow_dispatches d ON d.action_id=a.id WHERE i.group_id=g.id AND d.state='PENDING')
        """,
        group);
  }

  private static ContractProblem conflict(String code) {
    var definition =
        switch (code) {
          case "TASK_ALREADY_COMPLETED" -> TASK_ALREADY_COMPLETED;
          case "INSTANCE_LIMIT" -> INSTANCE_LIMIT;
          case "ROUTE_UNAVAILABLE" -> ROUTE_UNAVAILABLE;
          default -> throw new IllegalArgumentException("Unsupported workflow action conflict");
        };
    return new ContractProblem(definition);
  }

  private static ErrorDefinition conflictDefinition(String code, String detail) {
    return new ErrorDefinition(
        code,
        org.springframework.http.HttpStatus.CONFLICT,
        ErrorDefinition.FailureKind.EXPECTED,
        detail);
  }
}
