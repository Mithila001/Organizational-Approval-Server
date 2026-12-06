package com.oas.server.user;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AuthorizationPolicy;
import com.oas.server.workflow.WorkflowIntegrityValidator;
import com.oas.server.workflow.validation.AuthorityChangeSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountLifecycleService {
  private static final ErrorDefinition INVALID_STATE =
      expected("INVALID_STATE", 409, "Role and unit must be active.");
  private static final ErrorDefinition SELF_AUTHORITY_CHANGE =
      expected("SELF_AUTHORITY_CHANGE", 403, "Self-administration is denied.");
  private static final ErrorDefinition SETUP_INCOMPLETE =
      expected("SETUP_INCOMPLETE", 409, "Organization setup is incomplete.");
  private static final ErrorDefinition INVALID_DESTINATION =
      expected("INVALID_DESTINATION", 400, "Invalid destination.");
  private static final ErrorDefinition INVALID_OVERRIDE =
      expected("INVALID_OVERRIDE", 400, "Invalid permission override.");

  public enum Action {
    DISABLE("user.disable", "DISABLED"),
    ENABLE("user.enable", "ACTIVE"),
    SUSPEND("user.emergency_suspend", "SUSPENDED"),
    RESET("user.credentials_reset", null);

    final String operation;
    final String status;

    Action(String operation, String status) {
      this.operation = operation;
      this.status = status;
    }
  }

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader authorities;
  private final ReasonPolicyService reasons;
  private final WorkflowIntegrityValidator integrity;
  private final AuditWriter audit;
  private final org.springframework.context.ApplicationEventPublisher events;
  private final Argon2PasswordEncoder passwords =
      Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

  public AccountLifecycleService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AccountAuthorityReader authorities,
      ReasonPolicyService reasons,
      WorkflowIntegrityValidator integrity,
      AuditWriter audit,
      org.springframework.context.ApplicationEventPublisher events) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.authorities = authorities;
    this.reasons = reasons;
    this.integrity = integrity;
    this.audit = audit;
    this.events = events;
  }

  @Transactional
  public void change(
      UUID actorId,
      UUID targetId,
      long version,
      Action action,
      String rawReason,
      String temporaryPassword) {
    guard.acquire(true);
    var target = authorize(actorId, targetId, version, action.operation);
    String reason = reasons.check(action.operation, rawReason);

    if (action == Action.DISABLE || action == Action.ENABLE) {
      boolean enable = action == Action.ENABLE;
      if (enable && (!target.roleActive() || !target.unitActive())) throw error(INVALID_STATE);
      var proposed =
          new AuthorityChangeSet.Actor(
              targetId, true, enable, target.roleId(), target.unitId(), target.capabilities());
      integrity.validateProspectiveChange(
          new AuthorityChangeSet(
              enable ? AuthorityChangeSet.Kind.ENABLE : AuthorityChangeSet.Kind.DISABLE,
              Map.of(targetId, proposed),
              Set.of()));
    }
    if (action == Action.RESET) {
      if (temporaryPassword == null
          || temporaryPassword.length() < 12
          || temporaryPassword.length() > 128)
        throw ContractProblem.invalid(
            "temporaryPassword", "The temporary password must be 12 to 128 characters.");
      jdbc.update(
          """
          UPDATE users SET password_hash=?,must_change_password=true,temporary_credential_used_at=NULL,
            credential_version=credential_version+1,version=version+1,updated_at=now() WHERE id=?
          """,
          passwords.encode(temporaryPassword),
          targetId);
    } else {
      jdbc.update(
          """
          UPDATE users SET account_status=?,version=version+1,updated_at=now(),
            credential_version=credential_version+? WHERE id=?
          """,
          action.status,
          action == Action.ENABLE ? 0 : 1,
          targetId);
    }
    if (action != Action.ENABLE) {
      jdbc.update(
          """
          UPDATE refresh_sessions SET revoked_at=now(),revocation_reason=?
          WHERE user_id=? AND revoked_at IS NULL
          """,
          action.name(),
          targetId);
    }
    if (action == Action.SUSPEND) {
      jdbc.update(
          "INSERT INTO account_security_impacts(user_id,account_version) VALUES (?,?)",
          targetId,
          version + 1);
      events.publishEvent(new WorkflowIntegrityValidator.SuspensionImpact(targetId, version + 1));
    }
    String context =
        auditValue(
            """
        SELECT jsonb_build_object('beforeStatus',?::text,'afterStatus',account_status,
          'beforeVersion',?::bigint,'afterVersion',version)::text FROM users WHERE id=?
        """,
            String.class,
            target.status(),
            version,
            targetId);
    var unit =
        auditValue(
            "SELECT name FROM organizational_units WHERE id=?", String.class, target.unitId());
    audit.append(
        UUID.randomUUID(),
        actorId,
        false,
        action.operation,
        "user",
        targetId,
        reason,
        audit.actorSnapshot(actorId),
        context,
        List.of(new AuditWriter.Unit(target.unitId(), unit)));
  }

  private com.oas.server.security.EffectiveAuthority authorize(
      UUID actorId, UUID targetId, long version, String operation) {
    var actor =
        ordinaryAdmin(
            actorId, operation.equals("user.role_change.target") ? "user.role_change" : operation);
    var target = authorities.read(targetId);
    if (target.system()) throw error(IdentityErrorDefinitions.PROTECTED_TARGET);
    if (!AuthorizationPolicy.permitsTarget(actor, operation, target.roleId(), target.unitId()))
      throw new IdentityAdminService.MissingIdentity();
    if (actorId.equals(targetId)) throw error(SELF_AUTHORITY_CHANGE);
    if (!actor.system() && AuthorizationPolicy.privileged(target))
      throw error(IdentityErrorDefinitions.PROTECTED_TARGET);
    long current =
        jdbc.queryForObject("SELECT version FROM users WHERE id=?", Long.class, targetId);
    if (current != version) throw new IdentityAdminService.StaleUser();
    return target;
  }

  private com.oas.server.security.EffectiveAuthority ordinaryAdmin(
      UUID actorId, String capability) {
    var actor = authorities.read(actorId);
    if (!actor.available() || actor.mustChangePassword())
      throw new com.oas.server.common.ForbiddenOperation();
    if (!actor.system()) AuthorizationPolicy.requireCapability(actor, capability);
    if (!"ACTIVE"
        .equals(
            java.util.Objects.requireNonNull(
                jdbc.queryForObject(
                    "SELECT (SELECT setup_state FROM organization_settings WHERE id=1)",
                    String.class),
                "Organization settings are unavailable"))) {
      throw error(SETUP_INCOMPLETE);
    }
    return actor;
  }

  @Transactional
  public void reassign(
      UUID actorId,
      UUID targetId,
      long version,
      UUID destination,
      String rawReason,
      boolean roleChange) {
    guard.acquire(true);
    String operation = roleChange ? "user.role_change" : "user.transfer";
    var target =
        authorize(actorId, targetId, version, roleChange ? "user.role_change.target" : operation);
    var actor = authorities.read(actorId);
    UUID role = roleChange ? destination : target.roleId();
    UUID unit = roleChange ? target.unitId() : destination;
    String slot = roleChange ? "user.role_change.destination" : operation;
    if (!AuthorizationPolicy.permitsTarget(actor, slot, role, unit))
      throw new IdentityAdminService.MissingIdentity();
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS(SELECT 1 FROM roles r,organizational_units o
          WHERE r.id=? AND o.id=? AND r.active AND r.role_key<>'SUPER_USER' AND o.active)
        """,
            Boolean.class,
            role,
            unit))) throw error(INVALID_DESTINATION);
    String reason = reasons.check(operation, rawReason);
    if (role.equals(target.roleId()) && unit.equals(target.unitId())) return;
    Set<String> keys =
        roleChange
            ? Set.copyOf(
                jdbc.queryForList(
                    """
        SELECT p.permission_key FROM role_grants g JOIN permissions p ON p.id=g.permission_id
        WHERE g.role_id=? AND p.ordinary_capability
        """,
                    String.class,
                    role))
            : target.capabilities();
    var proposed =
        new AuthorityChangeSet.Actor(
            targetId, true, "ACTIVE".equals(target.status()), role, unit, keys);
    integrity.validateProspectiveChange(
        new AuthorityChangeSet(
            roleChange ? AuthorityChangeSet.Kind.ROLE_CHANGE : AuthorityChangeSet.Kind.TRANSFER,
            Map.of(targetId, proposed),
            Set.of()));
    if (roleChange) {
      jdbc.update("DELETE FROM user_permission_overrides WHERE user_id=?", targetId);
      jdbc.update("DELETE FROM user_operation_target_overrides WHERE user_id=?", targetId);
      jdbc.update("DELETE FROM user_delegable_permission_overrides WHERE user_id=?", targetId);
      jdbc.update("DELETE FROM user_workflow_scopes WHERE user_id=?", targetId);
    }
    jdbc.update("DELETE FROM user_unit_scopes WHERE user_id=?", targetId);
    jdbc.update(
        """
        UPDATE users SET role_id=?,unit_id=?,version=version+1,updated_at=now() WHERE id=?
        """,
        role,
        unit,
        targetId);
    String context =
        auditValue(
            """
        SELECT jsonb_build_object('beforeRole',?::uuid,'beforeUnit',?::uuid,
          'afterRole',role_id,'afterUnit',unit_id,'afterVersion',version)::text
        FROM users WHERE id=?
        """,
            String.class,
            target.roleId(),
            target.unitId(),
            targetId);
    var units =
        jdbc.query(
            """
        SELECT id,name FROM organizational_units WHERE id IN (?,?) ORDER BY id
        """,
            (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
            target.unitId(),
            unit);
    audit.append(
        UUID.randomUUID(),
        actorId,
        false,
        operation,
        "user",
        targetId,
        reason,
        audit.actorSnapshot(actorId),
        context,
        units);
  }

  public record User(
      UUID id,
      String username,
      String displayName,
      String status,
      UUID roleId,
      String roleName,
      UUID unitId,
      String unitName,
      boolean mustChangePassword,
      long version) {}

  private static final String USERS =
      """
      FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units o ON o.id=u.unit_id
      WHERE u.principal_kind='ORDINARY' AND r.role_key<>'SUPER_USER'
      """;
  private static final String USER_COLUMNS =
      """
      SELECT u.id,u.username,u.display_name,u.account_status,r.id,r.display_name,
        o.id,o.name,u.must_change_password,u.version
      """;
  private static final org.springframework.jdbc.core.RowMapper<User> USER_MAPPER =
      (rs, n) ->
          new User(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              rs.getObject(5, UUID.class),
              rs.getString(6),
              rs.getObject(7, UUID.class),
              rs.getString(8),
              rs.getBoolean(9),
              rs.getLong(10));

  @Transactional
  public User user(UUID actorId, UUID targetId) {
    guard.acquire(false);
    var actor = ordinaryAdmin(actorId, "user.read");
    var user = loadUser(targetId);
    if (!AuthorizationPolicy.permitsTarget(actor, "user.read", user.roleId(), user.unitId()))
      throw new IdentityAdminService.MissingIdentity();
    return user;
  }

  @Transactional
  public PageResult<User> users(
      UUID actorId, ListQuery query, String sort, UUID roleId, UUID unitId, String status) {
    return users(actorId, query, sort, roleId, unitId, status, null);
  }

  @Transactional
  public PageResult<User> users(
      UUID actorId,
      ListQuery query,
      String sort,
      UUID roleId,
      UUID unitId,
      String status,
      Boolean profileIncomplete) {
    guard.acquire(false);
    var actor = ordinaryAdmin(actorId, "user.read");
    if (status != null && !Set.of("ACTIVE", "DISABLED", "SUSPENDED").contains(status))
      throw ContractProblem.invalid("status", "Choose a supported account status.");
    String predicate =
        USERS
            + """
        AND (?::uuid IS NULL OR r.id=?) AND (?::uuid IS NULL OR o.id=?)
        AND (?::text IS NULL OR u.account_status=?)
        AND (u.username ILIKE ? ESCAPE '!' OR u.display_name ILIKE ? ESCAPE '!')
        """;
    var args =
        new java.util.ArrayList<Object>(
            java.util.Arrays.asList(
                roleId,
                roleId,
                unitId,
                unitId,
                status,
                status,
                query.literalSubstring(),
                query.literalSubstring()));
    if (!actor.system()) {
      predicate += " AND r.id=ANY(?::uuid[]) AND (? OR o.id=ANY(?::uuid[]))";
      var roles =
          actor.targets().stream()
              .filter(t -> t.operation().equals("user.read"))
              .map(com.oas.server.security.EffectiveAuthority.Target::roleId)
              .toList();
      var units = new java.util.HashSet<>(actor.scope().units());
      units.add(actor.unitId());
      args.add(pgArray(roles));
      args.add(
          actor.scope().unitMode()
              == com.oas.server.security.AdministrativeScope.UnitMode.ALL_UNITS);
      args.add(pgArray(units));
    }
    if (profileIncomplete != null) {
      predicate +=
          """
          AND EXISTS(SELECT 1 FROM profile_field_definitions f WHERE f.lifecycle='ACTIVE'
            AND f.required AND (f.all_roles OR EXISTS(SELECT 1 FROM profile_field_roles a
              WHERE a.field_id=f.id AND a.role_id=u.role_id))
            AND NOT EXISTS(SELECT 1 FROM user_profile_values v WHERE v.user_id=u.id AND v.field_id=f.id))=?
          """;
      args.add(profileIncomplete);
    }
    long total = jdbc.queryForObject("SELECT count(*) " + predicate, Long.class, args.toArray());
    args.add(query.size());
    args.add(query.offset());
    String order =
        query.orderBy(
            sort,
            Map.of(
                "displayName",
                "u.display_name",
                "username",
                "u.username",
                "createdAt",
                "u.created_at"),
            "u.id");
    var items =
        jdbc.query(
            USER_COLUMNS + predicate + " ORDER BY " + order + " LIMIT ? OFFSET ?",
            USER_MAPPER,
            args.toArray());
    return PageResult.of(items, query, total);
  }

  @Transactional
  public User provision(
      UUID actorId,
      String username,
      String displayName,
      UUID role,
      UUID unit,
      String temporaryPassword) {
    return provision(actorId, username, displayName, role, unit, temporaryPassword, Map.of());
  }

  @Transactional
  public User provision(
      UUID actorId,
      String username,
      String displayName,
      UUID role,
      UUID unit,
      String temporaryPassword,
      Map<UUID, Object> profileValues) {
    guard.acquire(true);
    var actor = ordinaryAdmin(actorId, "user.create");
    if (!AuthorizationPolicy.permitsTarget(actor, "user.create.destination", role, unit))
      throw new IdentityAdminService.MissingIdentity();
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS(SELECT 1 FROM roles r,organizational_units o
          WHERE r.id=? AND o.id=? AND r.active AND r.role_key<>'SUPER_USER' AND o.active)
        """,
            Boolean.class,
            role,
            unit))) throw error(INVALID_DESTINATION);
    if (temporaryPassword == null
        || temporaryPassword.length() < 12
        || temporaryPassword.length() > 128)
      throw ContractProblem.invalid(
          "temporaryPassword", "The temporary password must be 12 to 128 characters.");
    if (username == null || username.isBlank() || username.length() > 128)
      throw ContractProblem.invalid("username", "Enter a username of up to 128 characters.");
    if (displayName == null || displayName.isBlank() || displayName.length() > 250)
      throw ContractProblem.invalid("displayName", "Enter a display name of up to 250 characters.");
    UUID id = UUID.randomUUID();
    try {
      jdbc.update(
          """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,
          must_change_password) VALUES (?,?,?,?,?,?,'ACTIVE',true)
        """,
          id,
          role,
          unit,
          username.strip().toLowerCase(java.util.Locale.ROOT),
          displayName.strip(),
          passwords.encode(temporaryPassword));
    } catch (org.springframework.dao.DataAccessException failure) {
      var conflict =
          com.oas.server.common.UniqueConstraintErrors.translate(failure, "users_username");
      if (conflict != null) throw conflict;
      throw failure;
    }
    new com.oas.server.profile.ProfileValues(jdbc).initialize(id, role, actorId, profileValues);
    var user = loadInsertedUser(id);
    String context =
        auditValue(
            """
        SELECT jsonb_build_object('roleId',role_id,'unitId',unit_id,'version',version)::text
        FROM users WHERE id=?
        """,
            String.class,
            id);
    audit.append(
        UUID.randomUUID(),
        actorId,
        false,
        "user.create",
        "user",
        id,
        null,
        audit.actorSnapshot(actorId),
        context,
        List.of(new AuditWriter.Unit(unit, user.unitName())));
    return user;
  }

  private User loadUser(UUID id) {
    return jdbc.queryForObject(USER_COLUMNS + USERS + " AND u.id=?", USER_MAPPER, id);
  }

  private <T> T auditValue(String sql, Class<T> type, Object... arguments) {
    try {
      return jdbc.queryForObject(sql, type, arguments);
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Account audit state is unavailable", missing);
    }
  }

  private User loadInsertedUser(UUID id) {
    try {
      return loadUser(id);
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Inserted account is unavailable", missing);
    }
  }

  private static String pgArray(java.util.Collection<UUID> ids) {
    return ids.stream()
        .map(UUID::toString)
        .collect(java.util.stream.Collectors.joining(",", "{", "}"));
  }

  public enum Effect {
    ALLOW,
    DENY,
    INHERIT
  }

  public record Override(String permissionKey, Effect effect) {}

  @Transactional
  public void override(
      UUID actorId, UUID targetId, long version, List<Override> changes, String rawReason) {
    guard.acquire(true);
    String operation = "user.permission_override";
    var target = authorize(actorId, targetId, version, operation);
    var actor = authorities.read(actorId);
    String reason = reasons.check(operation, rawReason);
    var keys = new java.util.HashSet<String>();
    var before = authorityMetadata(targetId);
    for (var change : changes) {
      if (change == null
          || change.permissionKey() == null
          || change.effect() == null
          || !keys.add(change.permissionKey())) throw error(INVALID_OVERRIDE);
      UUID permission =
          jdbc
              .query(
                  """
          SELECT id FROM permissions WHERE permission_key=? AND ordinary_capability
          """,
                  (rs, n) -> rs.getObject(1, UUID.class),
                  change.permissionKey())
              .stream()
              .findFirst()
              .orElseThrow(() -> error(IdentityErrorDefinitions.INVALID_CAPABILITY));
      AuthorizationPolicy.requireOverride(actor, change.permissionKey());
      if (change.effect() == Effect.INHERIT) {
        jdbc.update(
            "DELETE FROM user_permission_overrides WHERE user_id=? AND permission_id=?",
            targetId,
            permission);
      } else {
        jdbc.update(
            """
            INSERT INTO user_permission_overrides(user_id,permission_id,effect) VALUES (?,?,?)
            ON CONFLICT (user_id,permission_id) DO UPDATE SET effect=EXCLUDED.effect
            """,
            targetId,
            permission,
            change.effect().name());
      }
    }
    var proposed =
        new AuthorityChangeSet.Actor(
            targetId,
            true,
            target.available(),
            target.roleId(),
            target.unitId(),
            authorities.read(targetId).capabilities());
    AuthorizationPolicy.validateCapabilities(proposed.capabilities());
    integrity.validateProspectiveChange(
        new AuthorityChangeSet(
            AuthorityChangeSet.Kind.OVERRIDE, Map.of(targetId, proposed), Set.of()));
    jdbc.update("UPDATE users SET version=version+1,updated_at=now() WHERE id=?", targetId);
    var unit =
        auditValue(
            "SELECT name FROM organizational_units WHERE id=?", String.class, target.unitId());
    String context =
        auditValue(
            """
        SELECT jsonb_build_object('before',?::jsonb,'after',?::jsonb)::text
        """,
            String.class,
            before,
            authorityMetadata(targetId));
    audit.append(
        UUID.randomUUID(),
        actorId,
        false,
        operation,
        "user",
        targetId,
        reason,
        audit.actorSnapshot(actorId),
        context,
        List.of(new AuditWriter.Unit(target.unitId(), unit)));
  }

  private String authorityMetadata(UUID user) {
    return jdbc.queryForObject(
        """
        SELECT jsonb_build_object('version',u.version,'overrides',COALESCE((
          SELECT jsonb_object_agg(p.permission_key,x.effect)
          FROM user_permission_overrides x JOIN permissions p ON p.id=x.permission_id
          WHERE x.user_id=u.id),'{}'::jsonb))::text FROM users u WHERE u.id=?
        """,
        String.class,
        user);
  }

  private static ContractProblem error(ErrorDefinition definition) {
    return new ContractProblem(definition);
  }

  private static ErrorDefinition expected(String code, int status, String detail) {
    return new ErrorDefinition(
        code,
        org.springframework.http.HttpStatus.valueOf(status),
        ErrorDefinition.FailureKind.EXPECTED,
        detail);
  }
}
