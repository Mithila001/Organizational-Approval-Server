package com.oas.server.notification;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ListQuery;
import com.oas.server.common.SafeFailureSummary;
import com.oas.server.letter.LetterAccessPolicy;
import java.time.Instant;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;

@Service
public class NotificationService {
  public record Recipient(UUID userId, UUID letterId) {}

  public record Preference(boolean inAppEnabled) {}

  public record Message(
      UUID id,
      String eventKey,
      UUID workflowId,
      UUID deliveryId,
      UUID letterId,
      Instant createdAt,
      Instant readAt) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "NotificationPage")
  public record Page(List<Message> items, int page, int size, long totalItems, long totalPages) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final TransactionTemplate delivery;
  private final java.util.concurrent.Executor executor;

  public NotificationService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      PlatformTransactionManager manager,
      @org.springframework.beans.factory.annotation.Qualifier("applicationTaskExecutor")
          java.util.concurrent.Executor executor) {
    this.executor = executor;
    this.jdbc = jdbc;
    this.guard = guard;
    delivery = new TransactionTemplate(manager);
    delivery.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    delivery.setTimeout(5);
  }

  public void afterCommit(String event, java.util.function.Supplier<List<Recipient>> resolve) {
    // Candidate reads run under the workflow lock. The savepoint isolates optional lookup failures.
    List<Recipient> recipients =
        jdbc.execute(
            (org.springframework.jdbc.core.ConnectionCallback<List<Recipient>>)
                connection -> {
                  var savepoint = connection.setSavepoint();
                  try {
                    return resolve.get();
                  } catch (RuntimeException failure) {
                    connection.rollback(savepoint);
                    logFailure(event, "resolve", failure);
                    return List.of();
                  } finally {
                    connection.releaseSavepoint(savepoint);
                  }
                });
    if (recipients.isEmpty()) return;
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            try {
              executor.execute(() -> deliver(event, recipients));
            } catch (RuntimeException failure) {
              logFailure(event, "schedule", failure);
            }
          }
        });
  }

  private void deliver(String event, List<Recipient> recipients) {
    try {
      delivery.executeWithoutResult(
          status -> {
            guard.lock(false);
            if (!Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "SELECT setup_state='ACTIVE' FROM organization_settings WHERE id=1",
                    Boolean.class))) return;
            jdbc.batchUpdate(
                """
          INSERT INTO notifications(id,recipient_user_id,event_key,letter_id,context)
          SELECT gen_random_uuid(),u.id,?,?, '{}'::jsonb FROM users u
          LEFT JOIN notification_preferences p ON p.user_id=u.id
          WHERE u.id=? AND u.account_status='ACTIVE' AND coalesce(p.in_app_enabled,true)
          """,
                recipients.stream()
                    .distinct()
                    .map(r -> new Object[] {event, r.letterId(), r.userId()})
                    .toList());
          });
    } catch (RuntimeException failure) {
      logFailure(event, "deliver", failure);
    }
  }

  private void logFailure(String event, String phase, RuntimeException failure) {
    Throwable cause = failure;
    String sqlState = null;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
      if (cause instanceof java.sql.SQLException sql && sql.getSQLState() != null) {
        sqlState = sql.getSQLState();
        break;
      }
    }
    LoggerFactory.getLogger(NotificationService.class)
        .warn(
            "In-app notification failed [requestId={}, event={}, phase={}, failure={}, cause={}, SQLSTATE={}]{}",
            org.slf4j.MDC.get("requestId"),
            event,
            phase,
            failure.getClass().getName(),
            failure.getCause() == null ? "none" : failure.getCause().getClass().getName(),
            sqlState,
            SafeFailureSummary.format(failure));
  }

  private void authorize(UUID user, int credentials) {
    guard.acquire(false);
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS(SELECT 1 FROM users u JOIN live_accounts a ON a.id=u.id
          WHERE u.id=? AND u.principal_kind='ORDINARY' AND a.credential_version=?
          AND NOT a.must_change_password)
        """,
            Boolean.class,
            user,
            credentials))) throw new com.oas.server.common.ForbiddenOperation();
  }

  @Transactional
  public Preference preference(UUID user, int credentials) {
    authorize(user, credentials);
    return new Preference(
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                """
        SELECT coalesce((SELECT in_app_enabled FROM notification_preferences WHERE user_id=?),true)
        """,
                Boolean.class,
                user)));
  }

  @Transactional
  public Preference setPreference(UUID user, int credentials, boolean enabled) {
    authorize(user, credentials);
    jdbc.update(
        """
        INSERT INTO notification_preferences(user_id,in_app_enabled) VALUES (?,?)
        ON CONFLICT(user_id) DO UPDATE SET in_app_enabled=excluded.in_app_enabled
        """,
        user,
        enabled);
    return new Preference(enabled);
  }

  @Transactional
  public Page list(
      UUID user,
      int credentials,
      Boolean unread,
      UUID workflowId,
      String event,
      ListQuery query,
      String sort) {
    authorize(user, credentials);
    String scope =
        " FROM notifications n LEFT JOIN workflow_dispatches d ON d.id::text=n.context->>'dispatchId'"
            + " LEFT JOIN workflow_versions v ON v.id=d.version_id"
            + " LEFT JOIN visible_letters readable ON readable.id=n.letter_id"
            + " WHERE n.recipient_user_id=? AND n.event_key ILIKE ? ESCAPE '!'"
            + (unread == null
                ? ""
                : unread ? " AND n.read_at IS NULL" : " AND n.read_at IS NOT NULL")
            + (workflowId == null ? "" : " AND v.workflow_id=?")
            + (event == null ? "" : " AND n.event_key=?");
    var args = new ArrayList<Object>();
    args.add(user);
    args.add(credentials);
    args.add(user);
    args.add(query.literalSubstring());
    if (workflowId != null) args.add(workflowId);
    if (event != null) args.add(event);
    String ctes = LetterAccessPolicy.visibleCtes();
    long total = jdbc.queryForObject(ctes + "SELECT count(*)" + scope, Long.class, args.toArray());
    String order =
        query.orderBy(sort, Map.of("createdAt", "n.created_at", "event", "n.event_key"), "n.id");
    args.add(query.size());
    args.add(query.offset());
    var items =
        jdbc.query(
            ctes
                + "SELECT n.id,n.event_key,readable.id,n.created_at,n.read_at,v.workflow_id,d.id"
                + scope
                + " ORDER BY "
                + order
                + " LIMIT ? OFFSET ?",
            (rs, n) -> {
              var read = rs.getTimestamp(5);
              UUID letter = rs.getObject(3, UUID.class);
              return new Message(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getObject(6, UUID.class),
                  letter == null ? null : rs.getObject(7, UUID.class),
                  letter,
                  rs.getTimestamp(4).toInstant(),
                  read == null ? null : read.toInstant());
            },
            args.toArray());
    return new Page(
        items, query.page(), query.size(), total, (total + query.size() - 1) / query.size());
  }

  @Transactional
  public void read(UUID user, int credentials, UUID id) {
    authorize(user, credentials);
    if (jdbc.update(
            """
        UPDATE notifications SET read_at=coalesce(read_at,clock_timestamp())
        WHERE id=? AND recipient_user_id=?
        """,
            id,
            user)
        == 0)
      throw new com.oas.server.common.ContractProblem(
          com.oas.server.common.CommonErrors.RESOURCE_NOT_FOUND);
  }
}
