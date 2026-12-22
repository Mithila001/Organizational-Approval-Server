package com.oas.server.system;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.media.MediaFiles;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AuthorizationPolicy;
import com.oas.server.security.LoginThrottle;
import com.oas.server.security.ProtectedOperation;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Durable, deliberately small reset coordinator. No destructive work occurs in prepare(). */
@Service
public class FactoryResetService {
  private static final ErrorDefinition STALE_VERSION =
      conflict("STALE_VERSION", "Organization state has changed.");
  private static final ErrorDefinition RESET_MEDIA_UNSAFE =
      new ErrorDefinition(
          "RESET_MEDIA_UNSAFE",
          HttpStatus.SERVICE_UNAVAILABLE,
          ErrorDefinition.FailureKind.EXPECTED,
          "Managed media storage is not safe to reset.");
  private static final ErrorDefinition RESET_LEASE_CHANGED =
      conflict("RESET_LEASE_CHANGED", "Reset recovery owns this operation.");
  private static final ErrorDefinition RESET_BUSY =
      conflict(
          "RESET_BUSY", "Reset is still running; recovery is available after its lease expires.");
  private static final ErrorDefinition RESET_STATE_CHANGED =
      conflict("RESET_STATE_CHANGED", "Organization state does not permit this reset operation.");
  private static final ErrorDefinition RESET_AUTHORIZATION_INVALID =
      conflict("RESET_AUTHORIZATION_INVALID", "Reset authorization is invalid or expired.");

  @io.swagger.v3.oas.annotations.media.Schema(name = "FactoryResetPrepared")
  public record Prepared(
      String token,
      String confirmation,
      String environment,
      String organizationName,
      long expectedVersion,
      OffsetDateTime expiresAt,
      UUID operationId) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "FactoryResetStatus")
  public record Status(
      UUID operationId,
      String state,
      String step,
      String failureCode,
      OffsetDateTime startedAt,
      OffsetDateTime updatedAt,
      OffsetDateTime completedAt,
      boolean requiresFreshLogin,
      long organizationVersion) {}

  private record Organization(String state, String name, long version) {}

  private record Operation(
      UUID id,
      String state,
      boolean databaseCleared,
      String rootFingerprint,
      UUID lease,
      OffsetDateTime leaseExpiresAt) {}

  private record Started(UUID operation, UUID lease) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader accounts;
  private final ReasonPolicyService reasons;
  private final LoginThrottle throttle;
  private final ManagedMediaReset media;
  private final MediaFiles uploads;
  private final Environment environment;
  private final TransactionTemplate tx;
  private final SecureRandom random = new SecureRandom();
  private final Argon2PasswordEncoder passwords =
      Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

  public FactoryResetService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AccountAuthorityReader accounts,
      ReasonPolicyService reasons,
      LoginThrottle throttle,
      ManagedMediaReset media,
      MediaFiles uploads,
      Environment environment,
      PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.accounts = accounts;
    this.reasons = reasons;
    this.throttle = throttle;
    this.media = media;
    this.uploads = uploads;
    this.environment = environment;
    this.tx = new TransactionTemplate(manager);
    this.tx.setTimeout(60);
  }

  public Prepared prepare(
      UUID actor, int credential, String session, String password, UUID resumeOperation) {
    String throttleKey = "factory-reset:" + actor;
    throttle.check(throttleKey);
    return tx.execute(
        ignored -> {
          guard.lock(true);
          authorize(actor, credential);
          Organization organization = organization();
          if (resumeOperation == null) requireState(organization, "ACTIVE", "INITIALIZING");
          else {
            requireState(organization, "RESETTING", "RESET_FAILED");
            Operation operation = operation(resumeOperation);
            if (operation.state().equals("COMPLETED")) throw invalidAuthorization();
            requireExpiredLease(operation);
          }
          if (password == null
              || password.length() > 128
              || !passwords.matches(
                  password,
                  jdbc.queryForObject(
                      "SELECT password_hash FROM users WHERE id=?", String.class, actor))) {
            throttle.failed(throttleKey);
            throw new com.oas.server.common.ForbiddenOperation();
          }
          throttle.succeeded(throttleKey);
          String sessionHash = sessionHash(session);
          String confirmation =
              resumeOperation == null
                  ? "RESET "
                      + (organization.name() == null || organization.name().isBlank()
                          ? "UNCONFIGURED ORGANIZATION"
                          : organization.name())
                  : "RESUME RESET " + resumeOperation;
          byte[] bytes = new byte[32];
          random.nextBytes(bytes);
          String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
          OffsetDateTime expiry = OffsetDateTime.now(java.time.ZoneOffset.UTC).plusMinutes(5);
          jdbc.update("DELETE FROM system_reset_authorizations WHERE expires_at<clock_timestamp()");
          // At most one live authorization per protected identity; preparing again revokes the old
          // one.
          jdbc.update("DELETE FROM system_reset_authorizations WHERE actor_id=?", actor);
          jdbc.update(
              """
              INSERT INTO system_reset_authorizations(token_hash,actor_id,session_hash,
                credential_version,organization_version,purpose,operation_id,confirmation,expires_at)
              VALUES (?,?,?,?,?,?,?,?,?)
              """,
              ManagedMediaReset.digest(token),
              actor,
              sessionHash,
              credential,
              organization.version(),
              resumeOperation == null ? "RESET" : "RESUME",
              resumeOperation,
              confirmation,
              expiry);
          return new Prepared(
              token,
              confirmation,
              runtimeEnvironment(),
              organization.name(),
              organization.version(),
              expiry,
              resumeOperation);
        });
  }

  public Status reset(
      UUID actor,
      int credential,
      String session,
      String token,
      String confirmation,
      long expectedVersion,
      String reason,
      boolean resume) {
    Started started =
        tx.execute(
            ignored -> {
              // This must precede even reading the one-use token: ordinary writes drain first.
              guard.lock(true);
              authorize(actor, credential);
              Organization organization = organization();
              if (organization.version() != expectedVersion) throw problem(STALE_VERSION);
              if (resume) requireState(organization, "RESETTING", "RESET_FAILED");
              else requireState(organization, "ACTIVE", "INITIALIZING");
              if (token == null || !token.matches("[A-Za-z0-9_-]{43}"))
                throw invalidAuthorization();
              var authorizations =
                  jdbc.query(
                      """
                      SELECT operation_id FROM system_reset_authorizations
                      WHERE token_hash=? AND actor_id=? AND session_hash=? AND credential_version=?
                        AND organization_version=? AND purpose=? AND confirmation=?
                        AND expires_at>clock_timestamp() AND consumed_at IS NULL FOR UPDATE
                      """,
                      (rs, row) -> rs.getObject(1, UUID.class),
                      ManagedMediaReset.digest(token),
                      actor,
                      sessionHash(session),
                      credential,
                      expectedVersion,
                      resume ? "RESUME" : "RESET",
                      confirmation);
              if (authorizations.size() != 1) throw invalidAuthorization();
              String checkedReason = reasons.check("system.factory_reset", reason);
              UUID operationId = resume ? authorizations.getFirst() : UUID.randomUUID();
              UUID lease = UUID.randomUUID();
              if (resume) {
                Operation operation = operation(operationId);
                if (operation.state().equals("COMPLETED")) throw invalidAuthorization();
                requireExpiredLease(operation);
                jdbc.update(
                    """
                    UPDATE system_reset_operations SET state='RESETTING',failure_code=NULL,
                      lease_id=?,lease_expires_at=clock_timestamp()+interval '90 seconds',
                      updated_at=clock_timestamp() WHERE id=?
                    """,
                    lease,
                    operationId);
              } else {
                String fingerprint;
                try {
                  fingerprint = media.fingerprint();
                } catch (IOException unsafe) {
                  throw problem(RESET_MEDIA_UNSAFE);
                }
                jdbc.update(
                    """
                    INSERT INTO system_reset_operations(id,actor_id,organization_version,environment,
                      organization_name,reason,media_root_fingerprint,state,lease_id,lease_expires_at)
                    VALUES (?,?,?,?,?,?,?,'RESETTING',?,clock_timestamp()+interval '90 seconds')
                    """,
                    operationId,
                    actor,
                    expectedVersion,
                    runtimeEnvironment(),
                    organization.name(),
                    checkedReason,
                    fingerprint,
                    lease);
              }
              jdbc.update(
                  "UPDATE system_reset_authorizations SET consumed_at=clock_timestamp() WHERE token_hash=?",
                  ManagedMediaReset.digest(token));
              jdbc.update(
                  "UPDATE organization_settings SET setup_state='RESETTING',version=version+1 WHERE id=1");
              event(operationId, resume ? "RESUMED" : "AUTHORIZED", checkedReason);
              return new Started(operationId, lease);
            });
    continueReset(started);
    return tx.execute(ignored -> statusOf(started.operation()));
  }

  /** Local one-shot entry point. There is no HTTP route for this operation. */
  public void resetForOperator() {
    if (!"reset-application-data".equals(environment.getProperty("OAS_ONESHOT")))
      throw new IllegalStateException("Operator reset requires the explicit one-shot mode");

    Started started =
        tx.execute(
            ignored -> {
              guard.lock(true);
              Organization organization = organization();
              requireState(organization, "ACTIVE", "INITIALIZING");
              UUID actor =
                  jdbc.queryForObject(
                      "SELECT id FROM users WHERE principal_kind='SUPER_USER' AND account_status='ACTIVE'",
                      UUID.class);
              String fingerprint;
              try {
                fingerprint = media.fingerprint();
              } catch (IOException unsafe) {
                throw problem(RESET_MEDIA_UNSAFE);
              }
              UUID operation = UUID.randomUUID();
              UUID lease = UUID.randomUUID();
              jdbc.update(
                  """
          INSERT INTO system_reset_operations(id,actor_id,organization_version,environment,
            organization_name,reason,media_root_fingerprint,state,lease_id,lease_expires_at)
          VALUES (?,?,?,?,?,'Operator application-data reset',?,'RESETTING',?,
            clock_timestamp()+interval '90 seconds')
          """,
                  operation,
                  actor,
                  organization.version(),
                  runtimeEnvironment(),
                  organization.name(),
                  fingerprint,
                  lease);
              jdbc.update(
                  "UPDATE organization_settings SET setup_state='RESETTING',version=version+1 WHERE id=1");
              event(operation, "OPERATOR_AUTHORIZED", null);
              return new Started(operation, lease);
            });
    continueReset(started);
    if (!tx.execute(ignored -> statusOf(started.operation())).state().equals("COMPLETED"))
      throw new IllegalStateException(
          "Application-data reset is incomplete; use protected reset recovery");
  }

  public Status status(UUID actor, int credential) {
    return tx.execute(
        ignored -> {
          guard.lock(false);
          authorize(actor, credential);
          var ids =
              jdbc.queryForList(
                  "SELECT id FROM system_reset_operations ORDER BY started_at DESC,id DESC LIMIT 1",
                  UUID.class);
          Organization organization = organization();
          return ids.isEmpty()
              ? new Status(
                  null,
                  organization.state(),
                  "IDLE",
                  null,
                  null,
                  null,
                  null,
                  false,
                  organization.version())
              : statusOf(ids.getFirst());
        });
  }

  private void continueReset(Started started) {
    try {
      awaitUploads();
      String root =
          tx.execute(
              ignored -> {
                guard.lock(true);
                Operation operation = leased(started);
                if (!operation.databaseCleared()) {
                  clearOrganization();
                  jdbc.update(
                      """
                      UPDATE users SET credential_version=credential_version+1,version=version+1,
                        updated_at=clock_timestamp() WHERE principal_kind='SUPER_USER'
                      """);
                  jdbc.update(
                      """
                      UPDATE system_reset_operations SET database_cleared=true,updated_at=clock_timestamp(),
                        lease_expires_at=clock_timestamp()+interval '90 seconds' WHERE id=?
                      """,
                      operation.id());
                  event(operation.id(), "DATABASE_CLEARED", null);
                }
                return operation.rootFingerprint();
              });
      // A separate committed maintenance state survives a crash during filesystem deletion.
      media.clean(root);
      tx.executeWithoutResult(
          ignored -> {
            guard.lock(true);
            leased(started);
            jdbc.update(
                """
                UPDATE organization_settings SET setup_state='INITIALIZING',organization_name=NULL,
                  demo_designation=false,finalized_at=NULL,policy_revision=policy_revision+1,
                  version=version+1 WHERE id=1
                """);
            jdbc.update(
                """
                UPDATE system_reset_operations SET state='COMPLETED',failure_code=NULL,lease_id=NULL,
                  lease_expires_at=NULL,updated_at=clock_timestamp(),completed_at=clock_timestamp() WHERE id=?
                """,
                started.operation());
            event(started.operation(), "COMPLETED", null);
          });
    } catch (Exception failure) {
      // Never emit raw database, path, or configuration errors into a client response or log.
      String code =
          failure instanceof ContractProblem problem && problem.code().equals("RESET_LEASE_CHANGED")
              ? "RESET_LEASE_CHANGED"
              : failure instanceof UploadsInProgress
                  ? "UPLOADS_IN_PROGRESS"
                  : failure instanceof IOException
                      ? "MEDIA_CLEANUP_FAILED"
                      : "DATABASE_RESET_FAILED";
      org.slf4j.LoggerFactory.getLogger(FactoryResetService.class)
          .warn(
              "Factory reset {} failed, code={}, cause={}{}",
              started.operation(),
              code,
              failure.getClass().getName(),
              com.oas.server.common.SafeFailureSummary.format(failure));
      try {
        tx.executeWithoutResult(
            ignored -> {
              guard.lock(true);
              int changed =
                  jdbc.update(
                      """
                    UPDATE system_reset_operations SET state='RESET_FAILED',failure_code=?,lease_id=NULL,
                      lease_expires_at=NULL,updated_at=clock_timestamp()
                    WHERE id=? AND lease_id=? AND state='RESETTING'
                    """,
                      code,
                      started.operation(),
                      started.lease());
              if (changed == 1) {
                jdbc.update(
                    "UPDATE organization_settings SET setup_state='RESET_FAILED' WHERE id=1");
                event(started.operation(), code, null);
              }
            });
      } catch (RuntimeException persistenceFailure) {
        org.slf4j.LoggerFactory.getLogger(FactoryResetService.class)
            .error(
                "Unable to record factory reset failure, operation={}, originalCause={}, persistenceCause={}{}{}",
                started.operation(),
                failure.getClass().getName(),
                persistenceFailure.getClass().getName(),
                com.oas.server.common.SafeFailureSummary.format(failure),
                com.oas.server.common.SafeFailureSummary.format(persistenceFailure));
        throw persistenceFailure;
      }
    }
  }

  private void awaitUploads() throws UploadsInProgress {
    long deadline = System.nanoTime() + java.time.Duration.ofSeconds(10).toNanos();
    while (uploads.uploadsInProgress()) {
      if (System.nanoTime() >= deadline) throw new UploadsInProgress();
      try {
        Thread.sleep(50);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
        throw new UploadsInProgress();
      }
    }
  }

  private static final class UploadsInProgress extends Exception {}

  private Operation leased(Started started) {
    Operation operation = operation(started.operation());
    if (!operation.state().equals("RESETTING") || !started.lease().equals(operation.lease()))
      throw problem(RESET_LEASE_CHANGED);
    requireState(organization(), "RESETTING");
    return operation;
  }

  private void authorize(UUID actor, int credential) {
    var authority = accounts.read(actor);
    AuthorizationPolicy.requireProtected(authority, ProtectedOperation.SETUP);
    if (authority.mustChangePassword() || authority.credentialVersion() != credential)
      throw new com.oas.server.common.ForbiddenOperation();
  }

  private Organization organization() {
    try {
      return jdbc.queryForObject(
          "SELECT setup_state,organization_name,version FROM organization_settings WHERE id=1",
          (rs, n) -> new Organization(rs.getString(1), rs.getString(2), rs.getLong(3)));
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Organization settings are unavailable", missing);
    }
  }

  private Operation operation(UUID id) {
    var operations =
        jdbc.query(
            """
            SELECT id,state,database_cleared,media_root_fingerprint,lease_id,lease_expires_at
            FROM system_reset_operations WHERE id=?
            """,
            (rs, n) ->
                new Operation(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getBoolean(3),
                    rs.getString(4),
                    rs.getObject(5, UUID.class),
                    rs.getObject(6, OffsetDateTime.class)),
            id);
    if (operations.size() != 1) throw invalidAuthorization();
    return operations.getFirst();
  }

  private Status statusOf(UUID id) {
    return jdbc.queryForObject(
        """
        SELECT o.id,o.state,o.database_cleared,o.failure_code,o.started_at,o.updated_at,o.completed_at,s.version
        FROM system_reset_operations o CROSS JOIN organization_settings s WHERE o.id=? AND s.id=1
        """,
        (rs, n) ->
            new Status(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(2).equals("COMPLETED")
                    ? "COMPLETE"
                    : rs.getBoolean(3) ? "MEDIA" : "DATABASE",
                rs.getString(4),
                rs.getObject(5, OffsetDateTime.class),
                rs.getObject(6, OffsetDateTime.class),
                rs.getObject(7, OffsetDateTime.class),
                rs.getBoolean(3),
                rs.getLong(8)),
        id);
  }

  private void event(UUID operation, String action, String reason) {
    jdbc.update(
        "INSERT INTO system_reset_events(id,operation_id,event_key,reason) VALUES (?,?,?,?)",
        UUID.randomUUID(),
        operation,
        action,
        reason);
  }

  private String runtimeEnvironment() {
    var selected =
        java.util.Arrays.stream(environment.getActiveProfiles())
            .filter(Set.of("dev", "demo", "prod")::contains)
            .toList();
    if (selected.size() != 1)
      throw new IllegalStateException("A single deployment profile is required");
    return selected.getFirst();
  }

  private static void requireExpiredLease(Operation operation) {
    if (operation.lease() != null
        && operation.leaseExpiresAt() != null
        && operation.leaseExpiresAt().isAfter(OffsetDateTime.now())) throw problem(RESET_BUSY);
  }

  private static void requireState(Organization organization, String... allowed) {
    if (!Set.of(allowed).contains(organization.state())) throw problem(RESET_STATE_CHANGED);
  }

  private static String sessionHash(String session) {
    if (session == null || session.isBlank() || session.length() > 256)
      throw new com.oas.server.common.ForbiddenOperation();
    return ManagedMediaReset.digest(session);
  }

  private static ContractProblem invalidAuthorization() {
    return problem(RESET_AUTHORIZATION_INVALID);
  }

  private static ContractProblem problem(ErrorDefinition definition) {
    return new ContractProblem(definition);
  }

  private static ErrorDefinition conflict(String code, String detail) {
    return new ErrorDefinition(
        code, HttpStatus.CONFLICT, ErrorDefinition.FailureKind.EXPECTED, detail);
  }

  // Each table has an explicit owner and deletion order. Unknown schema additions fail closed.
  private static final List<String> ORGANIZATION_TABLES =
      List.of(
          "notifications",
          "notification_preferences",
          "workflow_personal_acknowledgements",
          "workflow_delivery_recipients",
          "workflow_deliveries",
          "workflow_dispatches",
          "letter_participation",
          "review_actions",
          "outcome_acknowledgements",
          "instance_steps",
          "user_profile_photos",
          "draft_files",
          "revision_files",
          "media_files",
          "workflow_tasks",
          "workflow_instances",
          "execution_groups",
          "letter_drafts",
          "letter_revisions",
          "letters",
          "workflow_staffing",
          "workflow_primary_routes",
          "workflow_edge_signals",
          "workflow_edges",
          "workflow_checkpoint_actions",
          "workflow_checkpoints",
          "node_occupancies",
          "workflow_version_nodes",
          "workflow_changes",
          "workflow_pauses",
          "workflow_versions",
          "workflow_nodes",
          "user_workflow_scope_items",
          "workflows",
          "user_profile_values",
          "profile_field_roles",
          "profile_field_definitions",
          "audit_affected_units",
          "audit_events",
          "role_grants",
          "individual_grants",
          "hr_scope_units",
          "hr_scopes",
          "user_permission_overrides",
          "role_operation_targets",
          "user_operation_target_overrides",
          "role_delegable_permissions",
          "user_delegable_permission_overrides",
          "user_unit_scope_units",
          "user_unit_scopes",
          "user_workflow_scopes",
          "account_security_impacts",
          "refresh_tokens",
          "refresh_sessions",
          "reason_policy_overrides",
          "development_initializations");

  private void clearOrganization() {
    var expected = new java.util.HashSet<>(ORGANIZATION_TABLES);
    expected.addAll(
        Set.of(
            "users",
            "roles",
            "organizational_units",
            "permissions",
            "organization_settings",
            "acknowledgement_policy",
            "system_reset_operations",
            "system_reset_authorizations",
            "system_reset_events",
            "flyway_schema_history"));
    var actual =
        new java.util.HashSet<>(
            jdbc.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname=current_schema()", String.class));
    if (!actual.equals(expected)) throw new IllegalStateException("RESET_SCHEMA_INVENTORY_CHANGED");
    // Break the two intentional cycles before deleting dependent rows.
    jdbc.update("UPDATE workflows SET current_version_id=NULL");
    jdbc.update(
        """
        UPDATE letters SET current_revision_id=NULL,final_outcome=NULL,finalized_at=NULL,
          source_letter_id=NULL,source_revision_id=NULL,source_relationship=NULL,rejected_source_id=NULL,
          creation_kind=CASE WHEN workflow_id IS NULL THEN NULL ELSE 'HUMAN_DRAFT' END
        """);
    for (String table : ORGANIZATION_TABLES) jdbc.update("DELETE FROM " + table);
    jdbc.update("DELETE FROM users WHERE principal_kind='ORDINARY'");
    jdbc.update("DELETE FROM roles");
    jdbc.update("DELETE FROM organizational_units");
    jdbc.update(
        "UPDATE acknowledgement_policy SET require_rejection_ack=true,require_approval_ack=true,updated_at=now() WHERE id=1");
  }
}
