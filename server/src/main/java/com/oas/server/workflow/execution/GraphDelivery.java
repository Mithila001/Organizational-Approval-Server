package com.oas.server.workflow.execution;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.common.SafeFailureSummary;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.workflow.WorkflowInputErrors;
import java.util.List;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class GraphDelivery {
  private static final ErrorDefinition RECIPIENT_LIMIT =
      new ErrorDefinition(
          "RECIPIENT_LIMIT",
          HttpStatus.CONFLICT,
          ErrorDefinition.FailureKind.EXPECTED,
          "Delivery audience exceeds its bound.");
  private static final ErrorDefinition ACKNOWLEDGEMENT_NOT_FOUND =
      new ErrorDefinition(
          "ACKNOWLEDGEMENT_NOT_FOUND",
          HttpStatus.NOT_FOUND,
          ErrorDefinition.FailureKind.EXPECTED,
          "Acknowledgement was not found.");

  private record Target(UUID workflow, UUID version, UUID group, UUID letter) {}

  private record Dispatch(
      UUID checkpoint,
      String type,
      UUID revision,
      String reference,
      String acknowledgement,
      String selector,
      int limit,
      UUID role) {}

  private record Recipient(UUID id, String skip) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final GraphExecution execution;
  private final AccountAuthorityReader authority;
  private final TransactionTemplate transactions;

  public GraphDelivery(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      GraphExecution execution,
      AccountAuthorityReader authority,
      PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.execution = execution;
    this.authority = authority;
    transactions = new TransactionTemplate(manager);
    transactions.setTimeout(10);
  }

  @Scheduled(fixedDelayString = "${oas.workflow.delivery-delay:PT5S}")
  public void deliverPending() {
    var candidates =
        jdbc.queryForList(
            """
        SELECT d.id FROM workflow_dispatches d JOIN workflow_versions v ON v.id=d.version_id
        JOIN workflows w ON w.id=v.workflow_id
        WHERE d.state='PENDING' AND d.next_attempt_at<=now()
          AND d.destination_type IN ('PASSIVE_DELIVERY','WORKFLOW_NOTIFICATION')
          AND w.suspended_at IS NULL AND w.terminated_at IS NULL
          AND v.suspended_at IS NULL AND v.lifecycle='PUBLISHED'
        ORDER BY d.next_attempt_at,d.id LIMIT 20
        """,
            UUID.class);
    for (UUID id : candidates) {
      try {
        transactions.executeWithoutResult(status -> deliver(id));
      } catch (RuntimeException failure) {
        String diagnostic =
            failure instanceof ContractProblem problem ? problem.code() : "DELIVERY_RETRY";
        var logger = LoggerFactory.getLogger(GraphDelivery.class);
        if (failure instanceof ContractProblem) {
          logger.debug("Workflow dispatch rejected [dispatchId={}, code={}]", id, diagnostic);
        } else {
          var cause = failure.getCause();
          logger.warn(
              "Workflow dispatch will retry [dispatchId={}, failure={}, cause={}, SQLSTATE={}]{}",
              id,
              failure.getClass().getName(),
              cause == null ? "none" : cause.getClass().getName(),
              sqlState(failure),
              SafeFailureSummary.format(failure));
        }
        try {
          transactions.executeWithoutResult(status -> retry(id, diagnostic));
        } catch (RuntimeException retryFailure) {
          logger.error(
              "Unable to reschedule workflow dispatch [dispatchId={}, deliveryFailure={}, deliverySQLSTATE={}, rescheduleFailure={}, rescheduleSQLSTATE={}]",
              id,
              failure.getClass().getName(),
              sqlState(failure),
              retryFailure.getClass().getName(),
              sqlState(retryFailure));
        }
      }
    }
  }

  private static String sqlState(Throwable failure) {
    // ponytail: inspect at most 8 wrappers; increase this bound if supported persistence wrappers
    // deepen.
    Throwable cause = failure;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
      if (cause instanceof java.sql.SQLException sql) return sql.getSQLState();
    }
    return null;
  }

  private Target lockTarget(UUID id) {
    guard.lock(false);
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT setup_state='ACTIVE' FROM organization_settings WHERE id=1", Boolean.class)))
      return null;
    var rows =
        jdbc.query(
            """
        SELECT i.workflow_id,d.version_id,i.group_id,d.letter_id
        FROM workflow_dispatches d JOIN review_actions a ON a.id=d.action_id
        JOIN workflow_instances i ON i.id=a.instance_id WHERE d.id=? AND d.state='PENDING'
        """,
            (rs, n) ->
                new Target(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class),
                    rs.getObject(4, UUID.class)),
            id);
    if (rows.isEmpty()) return null;
    Target target = rows.getFirst();
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT suspended_at IS NULL AND terminated_at IS NULL FROM workflows WHERE id=? FOR UPDATE",
            Boolean.class,
            target.workflow()))) return null;
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT suspended_at IS NULL AND lifecycle='PUBLISHED' FROM workflow_versions WHERE id=? FOR UPDATE",
            Boolean.class,
            target.version()))) return null;
    jdbc.queryForObject(
        "SELECT id FROM execution_groups WHERE id=? FOR UPDATE", UUID.class, target.group());
    jdbc.queryForObject(
        "SELECT id FROM letters WHERE id=? FOR UPDATE", UUID.class, target.letter());
    return target;
  }

  private void deliver(UUID id) {
    Target target = lockTarget(id);
    if (target == null) return;
    var rows =
        jdbc.query(
            """
        SELECT c.id,d.destination_type,d.source_revision_id,c.reference_mode,c.acknowledgement_mode,
          COALESCE(c.recipient_selector,'{}'::jsonb)::text,c.recipient_limit,c.required_role_id
        FROM workflow_dispatches d JOIN workflow_checkpoints c ON c.id=d.destination_id
        WHERE d.id=? AND d.state='PENDING' AND d.next_attempt_at<=now() FOR UPDATE OF d
        """,
            (rs, n) ->
                new Dispatch(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getObject(3, UUID.class),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getString(6),
                    rs.getInt(7),
                    rs.getObject(8, UUID.class)),
            id);
    if (rows.isEmpty()) return;
    Dispatch dispatch = rows.getFirst();
    List<Recipient> audience = audience(target, dispatch);
    if (audience.size() > dispatch.limit()
        || jdbc.update(
                """
        UPDATE execution_groups SET recipient_record_count=recipient_record_count+?
        WHERE id=? AND recipient_record_count+?<=1000
        """,
                audience.size(),
                target.group(),
                audience.size())
            != 1) throw new ContractProblem(RECIPIENT_LIMIT);

    jdbc.update(
        """
        INSERT INTO workflow_deliveries(dispatch_id,destination_type,reference_mode,acknowledgement_mode,selector_context)
        VALUES (?,?,?,?,?::jsonb)
        """,
        id,
        dispatch.type(),
        dispatch.reference(),
        dispatch.acknowledgement(),
        dispatch.selector());
    int delivered = 0;
    for (Recipient recipient : audience) {
      boolean available = recipient.skip() == null;
      jdbc.update(
          """
          INSERT INTO workflow_delivery_recipients(dispatch_id,user_id,outcome,skip_code) VALUES (?,?,?,?)
          """,
          id,
          recipient.id(),
          available ? "DELIVERED" : "SKIPPED",
          recipient.skip());
      if (!available) continue;
      delivered++;
      UUID acknowledgement = null;
      if ("PERSONAL".equals(dispatch.acknowledgement())) {
        acknowledgement = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO workflow_personal_acknowledgements(id,dispatch_id,user_id) VALUES (?,?,?)",
            acknowledgement,
            id,
            recipient.id());
      }
      jdbc.update(
          """
          INSERT INTO notifications(id,recipient_user_id,event_key,letter_id,context)
          VALUES (gen_random_uuid(),?,'workflow.delivery',?,
            jsonb_strip_nulls(jsonb_build_object('dispatchId',?::uuid,'ackId',?::uuid)))
          """,
          recipient.id(),
          dispatch.reference() == null ? null : target.letter(),
          id,
          acknowledgement);
    }
    jdbc.update(
        """
        UPDATE workflow_dispatches SET state='COMPLETED',resolved_at=GREATEST(clock_timestamp(),created_at),diagnostic=?
        WHERE id=?
        """,
        delivered == 0 ? "NO_ELIGIBLE_RECIPIENTS" : null,
        id);
    execution.completeGroup(target.group());
  }

  private List<Recipient> audience(Target target, Dispatch dispatch) {
    return jdbc.query(
        """
        WITH RECURSIVE selector AS (SELECT ?::jsonb AS value),
        ancestry AS (
          SELECT l.id,l.author_user_id,l.source_letter_id,l.source_relationship,1 AS depth
          FROM letters l,selector s WHERE l.id=? AND s.value @> '{"originatingCreator":true}'
          UNION ALL
          SELECT p.id,p.author_user_id,p.source_letter_id,p.source_relationship,a.depth+1
          FROM ancestry a JOIN letters p ON p.id=a.source_letter_id
          WHERE a.source_relationship='DERIVED' AND a.depth<100
        ), audience(id) AS (
          SELECT author_user_id FROM ancestry WHERE source_relationship IS DISTINCT FROM 'DERIVED'
          UNION
          SELECT p.user_id FROM letter_participation p,selector s
            WHERE p.letter_id=? AND s.value @> '{"actualParticipants":true}'
          UNION
          SELECT u.id FROM selector s CROSS JOIN LATERAL jsonb_array_elements_text(s.value->'accountIds') a
            JOIN users u ON u.id=a.value::uuid
          UNION
          SELECT st.user_id FROM selector s
            CROSS JOIN LATERAL jsonb_array_elements_text(s.value->'roleIds') r
            JOIN workflow_checkpoints c ON c.required_role_id=r.value::uuid
            JOIN workflow_staffing st ON st.checkpoint_id=c.id AND st.ended_at IS NULL
            WHERE c.version_id=?
          UNION
          SELECT user_id FROM workflow_staffing WHERE checkpoint_id=? AND ended_at IS NULL
        )
        SELECT u.id,CASE
          WHEN live.id IS NULL OR live.must_change_password OR u.principal_kind<>'ORDINARY'
            THEN 'ACCOUNT_UNAVAILABLE'
          WHEN ?::uuid IS NOT NULL AND u.role_id IS DISTINCT FROM ?::uuid THEN 'ROLE_MISMATCH'
          WHEN ? AND NOT EXISTS(SELECT 1 FROM effective_capabilities p
            WHERE p.user_id=u.id AND p.permission_key='letter.read') THEN 'READ_REQUIRED'
          WHEN ? AND NOT EXISTS(SELECT 1 FROM effective_capabilities p
            WHERE p.user_id=u.id AND p.permission_key='letter.acknowledge') THEN 'ACK_REQUIRED'
          END
        FROM audience a JOIN users u ON u.id=a.id LEFT JOIN live_accounts live ON live.id=u.id
        ORDER BY u.id LIMIT ?
        """,
        (rs, n) -> new Recipient(rs.getObject(1, UUID.class), rs.getString(2)),
        dispatch.selector(),
        target.letter(),
        target.letter(),
        target.version(),
        dispatch.checkpoint(),
        dispatch.role(),
        dispatch.role(),
        dispatch.reference() != null,
        "PERSONAL".equals(dispatch.acknowledgement()),
        dispatch.limit() + 1);
  }

  private void retry(UUID id, String diagnostic) {
    if (lockTarget(id) == null) return;
    jdbc.update(
        """
        UPDATE workflow_dispatches SET attempts=LEAST(attempts,999999)+1,diagnostic=?,
          next_attempt_at=clock_timestamp()+LEAST(300, 5 * (1 << LEAST(attempts,6))) * interval '1 second'
        WHERE id=? AND state='PENDING' AND next_attempt_at<=now()
        """,
        diagnostic,
        id);
  }

  public record Acknowledgement(
      UUID id,
      UUID letterId,
      String label,
      java.time.Instant deliveredAt,
      java.time.Instant acknowledgedAt) {}

  @Transactional(readOnly = true)
  public List<Acknowledgement> acknowledgements(
      UUID actor, int credentialVersion, boolean completed, int page, int size) {
    if (page < 0 || size < 1 || size > 100)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.PAGE_INVALID);
    guard.acquire(false);
    var account = authority.read(actor);
    if (!account.available()
        || account.system()
        || account.mustChangePassword()
        || account.credentialVersion() != credentialVersion
        || !account.capabilities().contains("letter.acknowledge"))
      throw new com.oas.server.common.ForbiddenOperation();
    return jdbc.query(
        """
        SELECT a.id,CASE WHEN d.reference_mode IS NOT NULL THEN s.letter_id END,
          c.label,d.delivered_at,a.acknowledged_at
        FROM workflow_personal_acknowledgements a JOIN workflow_deliveries d ON d.dispatch_id=a.dispatch_id
        JOIN workflow_dispatches s ON s.id=d.dispatch_id AND s.state='COMPLETED'
        JOIN workflow_checkpoints c ON c.id=s.destination_id
        WHERE a.user_id=? AND (a.acknowledged_at IS NOT NULL)=?
          AND (d.reference_mode IS NULL OR ?)
        ORDER BY d.delivered_at DESC,a.id LIMIT ? OFFSET ?
        """,
        (rs, n) -> {
          var acknowledged = rs.getTimestamp(5);
          return new Acknowledgement(
              rs.getObject(1, UUID.class),
              rs.getObject(2, UUID.class),
              rs.getString(3),
              rs.getTimestamp(4).toInstant(),
              acknowledged == null ? null : acknowledged.toInstant());
        },
        actor,
        completed,
        account.capabilities().contains("letter.read"),
        size,
        (long) page * size);
  }

  @Transactional
  public void acknowledge(
      UUID actor, int credentialVersion, UUID acknowledgement, String rawReason) {
    guard.acquire(false);
    var account = authority.read(actor);
    if (!account.available()
        || account.system()
        || account.mustChangePassword()
        || account.credentialVersion() != credentialVersion
        || !account.capabilities().contains("letter.acknowledge"))
      throw new ContractProblem(ACKNOWLEDGEMENT_NOT_FOUND);
    var workflow =
        jdbc.query(
            """
        SELECT w.id FROM workflow_personal_acknowledgements a
        JOIN workflow_dispatches d ON d.id=a.dispatch_id AND d.state='COMPLETED'
        JOIN workflow_versions v ON v.id=d.version_id
        JOIN workflows w ON w.id=v.workflow_id
        JOIN workflow_deliveries delivery ON delivery.dispatch_id=d.id
        WHERE a.id=? AND a.user_id=? AND (delivery.reference_mode IS NULL OR ?)
        FOR UPDATE OF w
        """,
            (rs, n) -> rs.getObject(1, UUID.class),
            acknowledgement,
            actor,
            account.capabilities().contains("letter.read"));
    if (workflow.isEmpty()) throw new ContractProblem(ACKNOWLEDGEMENT_NOT_FOUND);
    String reason =
        new com.oas.server.policy.ReasonPolicyService(jdbc).check("letter.acknowledge", rawReason);
    int updated =
        jdbc.update(
            """
            UPDATE workflow_personal_acknowledgements a SET acknowledged_at=clock_timestamp()
            FROM workflow_deliveries d JOIN workflow_dispatches s ON s.id=d.dispatch_id
            WHERE a.id=? AND a.user_id=? AND a.dispatch_id=d.dispatch_id AND s.state='COMPLETED'
              AND (d.reference_mode IS NULL OR ?) AND a.acknowledged_at IS NULL
            """,
            acknowledgement,
            actor,
            account.capabilities().contains("letter.read"));
    if (updated == 1) {
      var audit = new com.oas.server.audit.AuditWriter(jdbc);
      audit.append(
          UUID.randomUUID(),
          actor,
          false,
          "letter.acknowledge",
          "acknowledgement",
          acknowledgement,
          reason,
          audit.actorSnapshot(actor),
          "{}",
          List.of());
    }
  }
}
