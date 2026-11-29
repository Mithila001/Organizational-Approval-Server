package com.oas.server.notification;

import com.oas.server.common.AuthorizationGuard;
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
      UUID id, String eventKey, UUID letterId, Instant createdAt, Instant readAt) {}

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
                    logFailure(event);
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
              logFailure(event);
            }
          }
        });
  }

  private void deliver(String event, List<Recipient> recipients) {
    try {
      delivery.executeWithoutResult(
          status ->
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
                      .toList()));
    } catch (RuntimeException failure) {
      logFailure(event);
    }
  }

  private void logFailure(String event) {
    LoggerFactory.getLogger(NotificationService.class)
        .warn("In-app notification delivery failed for {}", event);
  }

  private void authorize(UUID user, int credentials) {
    guard.acquire(false);
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS(SELECT 1 FROM users u JOIN roles r ON r.id=u.role_id
          JOIN organizational_units o ON o.id=u.unit_id WHERE u.id=? AND u.credential_version=?
          AND u.account_status='ACTIVE' AND NOT u.must_change_password AND r.active AND o.active)
        """,
            Boolean.class,
            user,
            credentials))) throw new SecurityException("Forbidden");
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
  public Page list(UUID user, int credentials, Boolean unread, int page, int size) {
    authorize(user, credentials);
    if (page < 0 || size < 1 || size > 100)
      throw new IllegalArgumentException("Invalid pagination");
    String scope =
        " FROM notifications WHERE recipient_user_id=?"
            + (unread == null ? "" : unread ? " AND read_at IS NULL" : " AND read_at IS NOT NULL");
    long total = jdbc.queryForObject("SELECT count(*)" + scope, Long.class, user);
    var items =
        jdbc.query(
            "SELECT id,event_key,letter_id,created_at,read_at"
                + scope
                + " ORDER BY created_at DESC,id LIMIT ? OFFSET ?",
            (rs, n) -> {
              var read = rs.getTimestamp(5);
              return new Message(
                  rs.getObject(1, UUID.class),
                  rs.getString(2),
                  rs.getObject(3, UUID.class),
                  rs.getTimestamp(4).toInstant(),
                  read == null ? null : read.toInstant());
            },
            user,
            size,
            (long) page * size);
    return new Page(items, page, size, total, (total + size - 1) / size);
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
        == 0) throw new org.springframework.dao.EmptyResultDataAccessException(1);
  }
}
