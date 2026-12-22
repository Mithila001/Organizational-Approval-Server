package com.oas.server.workflow.execution;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.oas.server.workflow.WorkflowInputErrors;
import com.oas.server.workflow.WorkflowMembershipReader.RouteNode;
import com.oas.server.workflow.WorkflowQueries;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class WorkflowExecution {
  public enum Decision {
    VERIFY,
    APPROVE,
    REJECT
  }

  public record Step(UUID id, UUID versionNodeId, boolean root) {}

  public record Policy(boolean requireRejectionAck, boolean requireApprovalAck) {}

  public record Acknowledgement(
      UUID id,
      UUID letterId,
      UUID stepId,
      String outcome,
      String state,
      Instant createdAt,
      UUID resolvedBy,
      Instant resolvedAt,
      boolean inherited) {}

  public record AcknowledgementPage(
      List<Acknowledgement> items, int page, int size, long totalItems, long totalPages) {}

  public record HistoryInstance(
      UUID id,
      UUID workflowId,
      UUID versionId,
      String state,
      Instant startedAt,
      Instant endedAt,
      Boolean ackRequiredAtOutcome,
      UUID terminationChangeId,
      String terminationReason) {}

  public record HistoryStep(
      UUID id, UUID nodeId, UUID versionNodeId, int sequenceNumber, String requiredRoleNameAtAdd) {}

  public record HistoryAction(
      UUID id,
      UUID stepId,
      UUID revisionId,
      UUID actorUserId,
      String kind,
      Instant occurredAt,
      String reason,
      @JsonRawValue String actorSnapshot) {}

  public record HistoryAcknowledgement(
      UUID id,
      UUID stepId,
      String state,
      Instant createdAt,
      UUID resolvedBy,
      Instant resolvedAt,
      String resolutionReason,
      @JsonRawValue String actorSnapshot) {}

  public record History(
      HistoryInstance instance,
      List<HistoryStep> steps,
      List<HistoryAction> actions,
      List<HistoryAcknowledgement> acknowledgements) {}

  private static final String TASKS =
      """
      FROM outcome_acknowledgements a JOIN instance_steps s ON s.id=a.step_id
      JOIN workflow_instances i ON i.id=s.instance_id
      JOIN workflow_version_nodes vn ON vn.id=s.version_node_id
      """;
  private static final String OWNED =
      """
      EXISTS (SELECT 1 FROM (
      """
          + WorkflowQueries.CURRENT_ELIGIBLE_OCCUPANTS
          + """
      ) occ WHERE occ.node_id=vn.node_id AND occ.user_id=?)
      """;

  private final com.oas.server.notification.NotificationService notifications;
  private final JdbcTemplate jdbc;

  public WorkflowExecution(
      JdbcTemplate jdbc, com.oas.server.notification.NotificationService notifications) {
    this.notifications = notifications;
    this.jdbc = jdbc;
  }

  public Instant now() {
    return jdbc.queryForObject("SELECT clock_timestamp()", Timestamp.class).toInstant();
  }

  public Instant outcomeTime(UUID instance) {
    return jdbc.queryForObject(
            "SELECT GREATEST(clock_timestamp(), started_at) FROM workflow_instances WHERE id=?",
            Timestamp.class,
            instance)
        .toInstant();
  }

  public UUID workflowForLetter(UUID letter) {
    return jdbc
        .query(
            """
        SELECT v.workflow_id FROM workflow_instances i JOIN workflow_versions v ON v.id=i.version_id
        WHERE i.letter_id=?
        """,
            (rs, n) -> rs.getObject(1, UUID.class),
            letter)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public UUID letterForOwnedTask(UUID task, UUID actor) {
    return jdbc.queryForObject(
        "SELECT i.letter_id " + TASKS + " WHERE a.id=? AND " + OWNED, UUID.class, task, actor);
  }

  public UUID lockInstance(UUID letter) {
    return jdbc.queryForObject(
        "SELECT id FROM workflow_instances WHERE letter_id=? FOR UPDATE", UUID.class, letter);
  }

  public Step lockCurrent(UUID instance) {
    return jdbc
        .query(
            """
        SELECT s.id,s.version_node_id,n.parent_version_node_id IS NULL
        FROM instance_steps s JOIN (
        """
                + WorkflowExecutionReader.CURRENT_STEP
                + """
        ) cs ON cs.id=s.id JOIN workflow_version_nodes n ON n.id=s.version_node_id
        WHERE s.instance_id=? FOR UPDATE OF s
        """,
            (rs, n) ->
                new Step(
                    rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBoolean(3)),
            instance)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public UUID start(UUID letter, UUID version, List<RouteNode> route, Instant time) {
    UUID instance = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO workflow_instances(id,letter_id,version_id,state,started_at) VALUES(?,?,?,'ACTIVE',?)",
        instance,
        letter,
        version,
        Timestamp.from(time));
    for (int sequence = 0; sequence < route.size(); sequence++) {
      jdbc.update(
          """
          INSERT INTO instance_steps(id,instance_id,version_id,version_node_id,sequence_number)
          VALUES(?,?,?,?,?)
          """,
          UUID.randomUUID(),
          instance,
          version,
          route.get(sequence).versionNodeId(),
          sequence);
    }
    return instance;
  }

  public UUID origin(UUID instance) {
    return jdbc.queryForObject(
        "SELECT id FROM instance_steps WHERE instance_id=? AND sequence_number=0",
        UUID.class,
        instance);
  }

  public void action(
      UUID instance,
      UUID step,
      UUID letter,
      UUID revision,
      UUID actor,
      String kind,
      String reason,
      String snapshot,
      Instant time) {
    jdbc.update(
        """
        INSERT INTO review_actions(id,step_id,instance_id,letter_id,revision_id,actor_user_id,
            action_kind,reason,actor_snapshot,occurred_at)
        VALUES(?,?,?,?,?,?,?,?,?::jsonb,?)
        """,
        UUID.randomUUID(),
        step,
        instance,
        letter,
        revision,
        actor,
        kind,
        reason,
        snapshot,
        Timestamp.from(time));
  }

  public Policy policy() {
    try {
      return jdbc.queryForObject(
          """
        SELECT require_rejection_ack,require_approval_ack FROM acknowledgement_policy WHERE id=1
        """,
          (rs, n) -> new Policy(rs.getBoolean(1), rs.getBoolean(2)));
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Acknowledgement policy is unavailable", missing);
    }
  }

  public void setPolicy(Policy policy) {
    jdbc.update(
        """
        UPDATE acknowledgement_policy SET require_rejection_ack=?,require_approval_ack=?,
          updated_at=clock_timestamp() WHERE id=1
        """,
        policy.requireRejectionAck(),
        policy.requireApprovalAck());
  }

  public void notifyReview(UUID instance) {
    notifications.afterCommit(
        "REVIEW_READY",
        () ->
            jdbc.query(
                """
        SELECT occ.user_id,i.letter_id FROM (
        """
                    + WorkflowExecutionReader.CURRENT_STEP
                    + """
        ) step JOIN workflow_instances i ON i.id=step.instance_id JOIN (
        """
                    + WorkflowQueries.ELIGIBLE_OCCUPANTS
                    + """
        ) occ ON occ.version_node_id=step.version_node_id
        WHERE i.id=?
        """,
                WorkflowExecution::recipient,
                instance));
  }

  public void notifyInheritance(UUID node, UUID occupant) {
    notifications.afterCommit(
        "RESPONSIBILITY_INHERITED",
        () ->
            jdbc.query(
                """
        SELECT DISTINCT ?::uuid,i.letter_id
        FROM workflow_instances i JOIN instance_steps s ON s.instance_id=i.id
        JOIN workflow_version_nodes vn ON vn.id=s.version_node_id
        WHERE vn.node_id=? AND (s.id IN (SELECT current_step.id FROM (
        """
                    + WorkflowExecutionReader.CURRENT_STEP
                    + """
        ) current_step) OR EXISTS(SELECT 1 FROM outcome_acknowledgements a WHERE a.step_id=s.id AND a.state='OUTSTANDING'))
        """,
                WorkflowExecution::recipient,
                occupant,
                node));
  }

  private static com.oas.server.notification.NotificationService.Recipient recipient(
      ResultSet rs, int row) throws SQLException {
    return new com.oas.server.notification.NotificationService.Recipient(
        rs.getObject(1, UUID.class), rs.getObject(2, UUID.class));
  }

  public void cancelAcknowledgements(UUID node, UUID actor, String snapshot, String reason) {
    jdbc.update(
        """
        UPDATE outcome_acknowledgements a SET state='NO_LONGER_REQUIRED',resolved_at=clock_timestamp(),
          resolved_by=?,actor_snapshot=?::jsonb,resolution_reason=?
        FROM instance_steps s JOIN workflow_version_nodes vn ON vn.id=s.version_node_id
        WHERE a.step_id=s.id AND vn.node_id=? AND a.state='OUTSTANDING'
        """,
        actor,
        snapshot,
        reason,
        node);
  }

  public List<com.oas.server.audit.AuditWriter.Unit> unfinishedAuthorUnits(UUID workflow) {
    return jdbc.query(
        """
        SELECT DISTINCT o.id,o.name FROM workflow_instances i
        JOIN workflow_versions v ON v.id=i.version_id JOIN letters l ON l.id=i.letter_id
        JOIN users u ON u.id=l.author_user_id JOIN organizational_units o ON o.id=u.unit_id
        WHERE v.workflow_id=? AND i.state='ACTIVE'
        """,
        (rs, n) ->
            new com.oas.server.audit.AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
        workflow);
  }

  public void terminate(UUID workflow, UUID change) {
    jdbc.update(
        """
        UPDATE workflow_instances i SET state='TERMINATED',ended_at=GREATEST(clock_timestamp(),i.started_at),termination_change_id=?
        FROM workflow_versions v WHERE i.version_id=v.id AND v.workflow_id=? AND i.state='ACTIVE'
        """,
        change,
        workflow);
    notifications.afterCommit(
        "WORKFLOW_TERMINATED",
        () ->
            jdbc.query(
                """
        SELECT l.author_user_id,i.letter_id FROM workflow_instances i
        JOIN letters l ON l.id=i.letter_id WHERE i.termination_change_id=?
        """,
                WorkflowExecution::recipient,
                change));
  }

  public void finish(UUID instance, boolean approved, Instant time) {
    var policy = policy();
    boolean required = approved ? policy.requireApprovalAck() : policy.requireRejectionAck();
    jdbc.update(
        "UPDATE workflow_instances SET state=?,ended_at=?,ack_required_at_outcome=? WHERE id=?",
        approved ? "APPROVED" : "REJECTED",
        Timestamp.from(time),
        required,
        instance);
    notifications.afterCommit(
        approved ? "LETTER_APPROVED" : "LETTER_REJECTED",
        () ->
            jdbc.query(
                """
        SELECT l.author_user_id,l.id FROM letters l JOIN workflow_instances i ON i.letter_id=l.id WHERE i.id=?
        """,
                WorkflowExecution::recipient,
                instance));
    if (!required) return;
    jdbc.update(
        """
        INSERT INTO outcome_acknowledgements(id,step_id,state,created_at,resolved_at,resolution_reason)
        SELECT gen_random_uuid(),s.id,
          CASE WHEN n.retired_at IS NULL THEN 'OUTSTANDING' ELSE 'NO_LONGER_REQUIRED' END,
          ?,
          CASE WHEN n.retired_at IS NOT NULL THEN ?::timestamptz END,
          CASE WHEN n.retired_at IS NOT NULL THEN 'Participating node retired' END
        FROM instance_steps s JOIN workflow_version_nodes vn ON vn.id=s.version_node_id
        JOIN workflow_nodes n ON n.id=vn.node_id
        WHERE s.instance_id=? AND EXISTS (SELECT 1 FROM review_actions a WHERE a.step_id=s.id)
        """,
        Timestamp.from(time),
        Timestamp.from(time),
        instance);
    notifications.afterCommit(
        "RESPONSIBILITY_INHERITED",
        () ->
            jdbc.query(
                """
        SELECT DISTINCT occ.user_id,i.letter_id
        """
                    + TASKS
                    + """
        JOIN (
        """
                    + WorkflowQueries.CURRENT_ELIGIBLE_OCCUPANTS
                    + """
        ) occ ON occ.node_id=vn.node_id
        WHERE i.id=? AND a.state='OUTSTANDING' AND NOT EXISTS(
          SELECT 1 FROM review_actions ra WHERE ra.step_id=s.id AND ra.actor_user_id=occ.user_id)
        """,
                WorkflowExecution::recipient,
                instance));
  }

  public static final String OUTSTANDING_QUEUE =
      """
      SELECT a.id,i.letter_id,a.created_at,true AS actionable,
        NOT EXISTS(SELECT 1 FROM review_actions ra WHERE ra.step_id=s.id AND ra.actor_user_id=v.id) AS inherited,
        'ACKNOWLEDGEMENTS' AS kind,NULL::text AS restriction
      """
          + TASKS
          + """
      CROSS JOIN viewer v WHERE a.state='OUTSTANDING'
      AND EXISTS(SELECT 1 FROM current_occupants occ WHERE occ.node_id=vn.node_id AND occ.user_id=v.id)
      """;

  public AcknowledgementPage acknowledgements(UUID actor, boolean completed, int page, int size) {
    if (page < 0 || size < 1 || size > 100)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.PAGINATION_INVALID);
    String filter =
        completed
            ? " WHERE a.state='COMPLETED' AND a.resolved_by=?"
            : " WHERE a.state='OUTSTANDING' AND " + OWNED;
    long count = jdbc.queryForObject("SELECT count(*) " + TASKS + filter, Long.class, actor);
    var tasks =
        jdbc.query(
            taskProjection() + TASKS + filter + " ORDER BY a.created_at DESC,a.id LIMIT ? OFFSET ?",
            WorkflowExecution::mapTask,
            actor,
            actor,
            size,
            (long) page * size);
    return new AcknowledgementPage(tasks, page, size, count, (count + size - 1) / size);
  }

  public String lockOwnedTask(UUID task, UUID actor) {
    return jdbc.queryForObject(
        "SELECT a.state " + TASKS + " WHERE a.id=? AND " + OWNED + " FOR UPDATE OF a",
        String.class,
        task,
        actor);
  }

  public Acknowledgement complete(UUID task, UUID actor, String snapshot) {
    jdbc.update(
        """
        UPDATE outcome_acknowledgements SET state='COMPLETED',resolved_by=?,
          resolved_at=clock_timestamp(),actor_snapshot=?::jsonb WHERE id=?
        """,
        actor,
        snapshot,
        task);
    return jdbc.queryForObject(
        taskProjection() + TASKS + " WHERE a.id=?", WorkflowExecution::mapTask, actor, task);
  }

  private static String taskProjection() {
    return """
        SELECT a.id,i.letter_id,a.step_id,i.state,a.state,a.created_at,a.resolved_by,a.resolved_at,
          NOT EXISTS(SELECT 1 FROM review_actions ra WHERE ra.step_id=s.id AND ra.actor_user_id=?) AS inherited
        """;
  }

  private static Acknowledgement mapTask(java.sql.ResultSet rs, int n)
      throws java.sql.SQLException {
    var resolved = rs.getTimestamp(8);
    return new Acknowledgement(
        rs.getObject(1, UUID.class),
        rs.getObject(2, UUID.class),
        rs.getObject(3, UUID.class),
        rs.getString(4),
        rs.getString(5),
        rs.getTimestamp(6).toInstant(),
        rs.getObject(7, UUID.class),
        resolved == null ? null : resolved.toInstant(),
        rs.getBoolean(9));
  }

  public History history(UUID letter) {
    var instances =
        jdbc.query(
            """
        SELECT i.id,v.workflow_id,i.version_id,i.state,i.started_at,i.ended_at,i.ack_required_at_outcome,
          i.termination_change_id,c.reason
        FROM workflow_instances i JOIN workflow_versions v ON v.id=i.version_id
        LEFT JOIN workflow_changes c ON c.id=i.termination_change_id WHERE i.letter_id=?
        """,
            (rs, n) ->
                new HistoryInstance(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class),
                    rs.getString(4),
                    instant(rs, 5),
                    instant(rs, 6),
                    rs.getObject(7, Boolean.class),
                    rs.getObject(8, UUID.class),
                    rs.getString(9)),
            letter);
    if (instances.isEmpty()) return new History(null, List.of(), List.of(), List.of());
    var instance = instances.getFirst();
    var steps =
        jdbc.query(
            """
        SELECT s.id,vn.node_id,s.version_node_id,s.sequence_number,vn.required_role_name_at_add
        FROM instance_steps s JOIN workflow_version_nodes vn ON vn.id=s.version_node_id
        WHERE s.instance_id=? ORDER BY s.sequence_number
        """,
            (rs, n) ->
                new HistoryStep(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class),
                    rs.getInt(4),
                    rs.getString(5)),
            instance.id());
    var actions =
        jdbc.query(
            """
        SELECT a.id,a.step_id,a.revision_id,a.actor_user_id,a.action_kind,a.occurred_at,a.reason,
          a.actor_snapshot::text
        FROM review_actions a JOIN instance_steps s ON s.id=a.step_id WHERE a.instance_id=?
        ORDER BY s.sequence_number,CASE WHEN a.action_kind='SUBMIT' THEN 0 ELSE 1 END
        """,
            (rs, n) ->
                new HistoryAction(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class),
                    rs.getObject(4, UUID.class),
                    rs.getString(5),
                    instant(rs, 6),
                    rs.getString(7),
                    rs.getString(8)),
            instance.id());
    var acknowledgements =
        jdbc.query(
            """
        SELECT a.id,a.step_id,a.state,a.created_at,a.resolved_by,a.resolved_at,a.resolution_reason,
          a.actor_snapshot::text
        """
                + TASKS
                + " WHERE i.id=? ORDER BY s.sequence_number",
            (rs, n) ->
                new HistoryAcknowledgement(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getString(3),
                    instant(rs, 4),
                    rs.getObject(5, UUID.class),
                    instant(rs, 6),
                    rs.getString(7),
                    rs.getString(8)),
            instance.id());
    return new History(instance, steps, actions, acknowledgements);
  }

  private static Instant instant(ResultSet rs, int index) throws SQLException {
    Timestamp timestamp = rs.getTimestamp(index);
    return timestamp == null ? null : timestamp.toInstant();
  }
}
