package com.oas.server.user;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AdministrativeScope;
import com.oas.server.security.AuthorizationPolicy;
import com.oas.server.security.EffectiveAuthority;
import com.oas.server.security.ProtectedOperation;
import com.oas.server.workflow.WorkflowIntegrityValidator;
import com.oas.server.workflow.validation.AuthorityChangeSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityConfigurationService {
  private static final ErrorDefinition UNIT_CONFLICT =
      conflict("Unit still contains active accounts or assignments.");
  private static final ErrorDefinition ROLE_CONFLICT =
      conflict("Role still contains active accounts.");
  private static final ErrorDefinition MAINTENANCE_CONFLICT =
      conflict("Organization is in maintenance.");

  public record Unit(UUID id, String name, boolean active, long version) {}

  public record Role(UUID id, String key, String displayName, boolean active, long version) {}

  public record RoleChoice(UUID id, String key, String displayName) {}

  public record Permission(String key, boolean ordinarilyDelegable) {}

  public enum Slot {
    CREATE("user.create.destination"),
    ROLE_TARGET("user.role_change.target"),
    ROLE_DESTINATION("user.role_change.destination"),
    READ("user.read"),
    PROFILE_EDIT("user.profile_edit"),
    TRANSFER("user.transfer"),
    OVERRIDE("user.permission_override"),
    RESET("user.credentials_reset"),
    DISABLE("user.disable"),
    ENABLE("user.enable"),
    SUSPEND("user.emergency_suspend");

    final String key;

    Slot(String key) {
      this.key = key;
    }

    String capability() {
      return switch (this) {
        case CREATE -> "user.create";
        case ROLE_TARGET, ROLE_DESTINATION -> "user.role_change";
        default -> key;
      };
    }
  }

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader reader;
  private final ReasonPolicyService reasons;
  private final WorkflowIntegrityValidator integrity;
  private final AuditWriter audit;

  private static final RowMapper<Role> ROLE =
      (rs, n) ->
          new Role(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getBoolean(4),
              rs.getLong(5));
  private static final RowMapper<Unit> UNIT =
      (rs, n) ->
          new Unit(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getLong(4));

  public IdentityConfigurationService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AccountAuthorityReader reader,
      ReasonPolicyService reasons,
      WorkflowIntegrityValidator integrity,
      AuditWriter audit) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.reader = reader;
    this.reasons = reasons;
    this.integrity = integrity;
    this.audit = audit;
  }

  @Transactional
  public PageResult<Unit> units(UUID id, ListQuery query, String sort, Slot operation) {
    var actor = unitActor(id, false, operation == null ? "unit.read" : operation.capability());
    String where = " FROM organizational_units WHERE name ILIKE ? ESCAPE '!'";
    var args = new java.util.ArrayList<Object>();
    args.add(query.literalSubstring());
    if (operation != null) {
      where += " AND active";
      if (!actor.system()
          && actor.targets().stream().noneMatch(t -> t.operation().equals(operation.key)))
        where += " AND FALSE";
    }
    if (!actor.system() && actor.scope().unitMode() != AdministrativeScope.UnitMode.ALL_UNITS) {
      where += " AND id=ANY(?::uuid[])";
      var units = new java.util.HashSet<>(actor.scope().units());
      units.add(actor.unitId());
      args.add(
          units.stream()
              .map(UUID::toString)
              .collect(java.util.stream.Collectors.joining(",", "{", "}")));
    }
    return page(
        query,
        where,
        "id,name,active,version",
        query.orderBy(sort, Map.of("name", "name"), "id"),
        args,
        UNIT);
  }

  @Transactional
  public Unit createUnit(UUID id, String name) {
    var actor = unitActor(id, true, "unit.manage");
    if (!actor.system() && actor.scope().unitMode() != AdministrativeScope.UnitMode.ALL_UNITS)
      throw new com.oas.server.common.ForbiddenOperation();
    UUID unit = UUID.randomUUID();
    try {
      jdbc.update("INSERT INTO organizational_units(id,name) VALUES (?,?)", unit, name.strip());
    } catch (org.springframework.dao.DataAccessException failure) {
      var conflict = com.oas.server.common.UniqueConstraintErrors.translate(failure, "units_name");
      if (conflict != null) throw conflict;
      throw failure;
    }
    var result = unit(unit);
    event(id, "unit.create", "unit", unit, null, null, unitMetadata(result));
    return result;
  }

  @Transactional
  public Unit updateUnit(UUID id, UUID unitId, long version, String name, Boolean active) {
    var actor = unitActor(id, true, "unit.manage");
    if (!actor.system() && !actor.scope().includesUnit(actor.unitId(), unitId))
      throw new IdentityAdminService.MissingIdentity();
    if (name != null && name.isBlank()) throw ContractProblem.invalid("name", "Enter a unit name.");
    var before = selectedUnit(unitId);
    version(before.version(), version);
    if (Boolean.FALSE.equals(active)
        && Boolean.TRUE.equals(
            jdbc.queryForObject(
                """
        SELECT EXISTS(SELECT 1 FROM users WHERE unit_id=? AND account_status='ACTIVE')
          OR EXISTS(SELECT 1 FROM node_occupancies WHERE unit_id_at_start=? AND ended_at IS NULL)
        """,
                Boolean.class,
                unitId,
                unitId))) throw new ContractProblem(UNIT_CONFLICT);
    try {
      jdbc.update(
          """
        UPDATE organizational_units SET name=COALESCE(?,name),active=COALESCE(?,active),
          version=version+1 WHERE id=?
        """,
          name == null ? null : name.strip(),
          active,
          unitId);
    } catch (org.springframework.dao.DataAccessException failure) {
      var conflict = com.oas.server.common.UniqueConstraintErrors.translate(failure, "units_name");
      if (conflict != null) throw conflict;
      throw failure;
    }
    var result = unit(unitId);
    event(id, "unit.update", "unit", unitId, null, unitMetadata(before), unitMetadata(result));
    return result;
  }

  @Transactional
  public PageResult<Role> roles(UUID id, ListQuery query, String sort) {
    protect(id, false, ProtectedOperation.ROLE_CONFIGURATION);
    return page(
        query,
        roleSearch(),
        "id,role_key,display_name,active,version",
        "active DESC, " + roleOrder(query, sort),
        List.of(query.literalSubstring(), query.literalSubstring()),
        ROLE);
  }

  @Transactional
  public PageResult<RoleChoice> choices(UUID id, ListQuery query, String sort, Slot slot) {
    guard.acquire(false);
    var actor = reader.read(id);
    if (actor.system()) requireConfigurable();
    String where = roleSearch() + " AND active";
    var args =
        new java.util.ArrayList<Object>(
            List.of(query.literalSubstring(), query.literalSubstring()));
    if (!actor.system()) {
      AuthorizationPolicy.requireCapability(actor, slot.capability());
      where += " AND id=ANY(?::uuid[])";
      args.add(
          actor.targets().stream()
              .filter(target -> target.operation().equals(slot.key))
              .map(target -> target.roleId().toString())
              .collect(java.util.stream.Collectors.joining(",", "{", "}")));
    }
    return page(
        query,
        where,
        "id,role_key,display_name",
        roleOrder(query, sort),
        args,
        (rs, n) -> new RoleChoice(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)));
  }

  @Transactional
  public Role createRole(UUID id, String key, String displayName) {
    protect(id, true, ProtectedOperation.ROLE_CONFIGURATION);
    if (key == null || !key.matches("[a-z][a-z0-9_]{0,99}") || key.equals("super_user"))
      throw ContractProblem.invalid(
          "key",
          "Use a non-reserved lowercase role key beginning with a letter, followed by lowercase letters, digits or underscores, up to 100 characters.");
    UUID role = UUID.randomUUID();
    try {
      jdbc.update(
          "INSERT INTO roles(id,role_key,display_name) VALUES (?,?,?)",
          role,
          key,
          displayName.strip());
    } catch (org.springframework.dao.DataAccessException failure) {
      var conflict =
          com.oas.server.common.UniqueConstraintErrors.translate(failure, "roles_role_key_key");
      if (conflict != null) throw conflict;
      throw failure;
    }
    var result = role(role);
    event(id, "system.role.create", "role", role, null, null, roleMetadata(result));
    return result;
  }

  @Transactional
  public Role updateRole(
      UUID id, UUID roleId, long version, String name, Boolean active, String rawReason) {
    protect(id, true, ProtectedOperation.ROLE_CONFIGURATION);
    if (name != null && name.isBlank())
      throw ContractProblem.invalid("displayName", "Enter a role name.");
    var before = selectedRole(roleId);
    version(before.version(), version);
    String reason = reasons.check("system.role.update", rawReason);
    if (Boolean.FALSE.equals(active)
        && Boolean.TRUE.equals(
            jdbc.queryForObject(
                """
        SELECT EXISTS(SELECT 1 FROM users WHERE role_id=? AND account_status='ACTIVE')
        """,
                Boolean.class,
                roleId))) throw new ContractProblem(ROLE_CONFLICT);
    jdbc.update(
        """
        UPDATE roles SET display_name=COALESCE(?,display_name),active=COALESCE(?,active),
          version=version+1 WHERE id=?
        """,
        name == null ? null : name.strip(),
        active,
        roleId);
    if (active != null && active != before.active())
      validateRole(roleId, AuthorityChangeSet.Kind.ELIGIBILITY);
    var result = role(roleId);
    event(
        id,
        "system.role.update",
        "role",
        roleId,
        reason,
        roleMetadata(before),
        roleMetadata(result));
    return result;
  }

  @Transactional
  public List<Permission> permissions(UUID id) {
    guard.acquire(false);
    var actor = reader.read(id);
    if (actor.system()) requireConfigurable();
    else AuthorizationPolicy.requireCapability(actor, "user.permission_override");
    return jdbc.query(
        """
        SELECT permission_key FROM permissions WHERE ordinary_capability ORDER BY permission_key
        """,
        (rs, n) -> new Permission(rs.getString(1), rs.getString(1).startsWith("letter.")));
  }

  @Transactional
  public List<String> rolePermissions(UUID id, UUID roleId) {
    protect(id, false, ProtectedOperation.ROLE_CONFIGURATION);
    selectedRole(roleId);
    return roleKeys(roleId);
  }

  @Transactional
  public void changeRolePermissions(
      UUID id, UUID roleId, long version, Set<String> keys, String rawReason) {
    protect(id, true, ProtectedOperation.ROLE_CONFIGURATION);
    version(selectedRole(roleId).version(), version);
    String reason = reasons.check("system.role.permissions", rawReason);
    var before = roleKeys(roleId);
    for (String key : keys) permission(key, false);
    AuthorizationPolicy.validateCapabilities(keys);
    if (!Set.copyOf(before).equals(keys)) {
      jdbc.update(
          """
          DELETE FROM role_grants g USING permissions p WHERE g.permission_id=p.id
            AND g.role_id=? AND p.ordinary_capability
          """,
          roleId);
      for (String key : keys)
        jdbc.update(
            """
            INSERT INTO role_grants(role_id,permission_id) SELECT ?,id FROM permissions
            WHERE permission_key=? AND ordinary_capability
            """,
            roleId,
            key);
      validateRole(roleId, AuthorityChangeSet.Kind.ROLE_GRANTS);
    }
    for (UUID user : jdbc.queryForList("SELECT id FROM users WHERE role_id=?", UUID.class, roleId))
      AuthorizationPolicy.validateCapabilities(reader.read(user).capabilities());
    jdbc.update("UPDATE roles SET version=version+1 WHERE id=?", roleId);
    event(
        id,
        "system.role.permissions",
        "role",
        roleId,
        reason,
        json(Map.of("permissions", before, "version", version)),
        json(Map.of("permissions", keys, "version", version + 1)));
  }

  public record TargetRule(Slot slot, UUID roleId, AccountLifecycleService.Effect effect) {}

  public record PermissionRule(String key, AccountLifecycleService.Effect effect) {}

  @Transactional
  public void delegation(
      UUID actor,
      UUID subject,
      boolean individual,
      long expected,
      List<TargetRule> targets,
      List<PermissionRule> permissions,
      String rawReason) {
    protect(actor, true, ProtectedOperation.DELEGATION_CONFIGURATION);
    if (individual) version(ordinaryVersion(subject, actor), expected);
    else version(selectedRole(subject).version(), expected);
    String reason = reasons.check("system.delegation.update", rawReason);
    var targetKeys = new java.util.HashSet<EffectiveAuthority.Target>();
    var permissionKeys = new java.util.HashSet<String>();
    for (var target : targets) {
      if (target == null
          || target.slot() == null
          || target.roleId() == null
          || !targetKeys.add(new EffectiveAuthority.Target(target.slot().key, target.roleId())))
        throw new com.oas.server.common.InvalidInput(
            IdentityErrorDefinitions.INVALID_DELEGATION_TARGET, "targets");
      effect(target.effect(), individual);
      selectedRole(target.roleId());
    }
    for (var permission : permissions) {
      if (permission == null || permission.key() == null || !permissionKeys.add(permission.key()))
        throw new com.oas.server.common.InvalidInput(
            IdentityErrorDefinitions.INVALID_DELEGATION_PERMISSION, "permissions");
      effect(permission.effect(), individual);
      permission(permission.key(), true);
    }
    String before = delegationMetadata(subject, individual);
    if (individual) {
      jdbc.update("DELETE FROM user_operation_target_overrides WHERE user_id=?", subject);
      jdbc.update("DELETE FROM user_delegable_permission_overrides WHERE user_id=?", subject);
      for (var target : targets)
        jdbc.update(
            """
          INSERT INTO user_operation_target_overrides VALUES (?,?,?,?)
          """,
            subject,
            target.slot().key,
            target.roleId(),
            target.effect().name());
      for (var permission : permissions)
        jdbc.update(
            """
          INSERT INTO user_delegable_permission_overrides VALUES (?,?,?)
          """,
            subject,
            permission(permission.key(), true),
            permission.effect().name());
      bumpUser(subject);
    } else {
      jdbc.update("DELETE FROM role_operation_targets WHERE role_id=?", subject);
      jdbc.update("DELETE FROM role_delegable_permissions WHERE role_id=?", subject);
      for (var target : targets)
        jdbc.update(
            "INSERT INTO role_operation_targets VALUES (?,?,?)",
            subject,
            target.slot().key,
            target.roleId());
      for (var permission : permissions)
        jdbc.update(
            "INSERT INTO role_delegable_permissions VALUES (?,?)",
            subject,
            permission(permission.key(), true));
      jdbc.update("UPDATE roles SET version=version+1 WHERE id=?", subject);
    }
    event(
        actor,
        "system.delegation.update",
        individual ? "user" : "role",
        subject,
        reason,
        before,
        delegationMetadata(subject, individual));
  }

  private String delegationMetadata(UUID subject, boolean individual) {
    String targetTable = individual ? "user_operation_target_overrides" : "role_operation_targets";
    String permissionTable =
        individual ? "user_delegable_permission_overrides" : "role_delegable_permissions";
    String column = individual ? "user_id" : "role_id";
    return jdbc.queryForObject(
        """
        SELECT jsonb_build_object(
          'targets',COALESCE((SELECT jsonb_agg(to_jsonb(t)) FROM %s t WHERE %s=?),'[]'::jsonb),
          'permissions',COALESCE((SELECT jsonb_agg(to_jsonb(p)) FROM %s p WHERE %s=?),'[]'::jsonb)
        )::text
        """
            .formatted(targetTable, column, permissionTable, column),
        String.class,
        subject,
        subject);
  }

  private static void effect(AccountLifecycleService.Effect effect, boolean individual) {
    if (individual && (effect == null || effect == AccountLifecycleService.Effect.INHERIT)
        || !individual && effect != null && effect != AccountLifecycleService.Effect.ALLOW)
      throw new com.oas.server.common.InvalidInput(
          IdentityErrorDefinitions.INVALID_DELEGATION_EFFECT, "effect");
  }

  @Transactional
  public void scope(
      UUID actor, UUID subject, long expected, AdministrativeScope requested, String rawReason) {
    protect(actor, true, ProtectedOperation.SCOPE_CONFIGURATION);
    version(ordinaryVersion(subject, actor), expected);
    String reason = reasons.check("system.scope.update", rawReason);
    var before = reader.read(subject).scope();
    if (requested.unitMode() != AdministrativeScope.UnitMode.OWN_AND_SELECTED
            && !requested.units().isEmpty()
        || requested.workflowMode() != AdministrativeScope.WorkflowMode.SELECTED_WORKFLOWS
            && !requested.workflows().isEmpty())
      throw new ContractProblem(IdentityErrorDefinitions.INVALID_SCOPE_MODE);
    for (UUID unit : requested.units()) selectedUnit(unit);
    for (UUID workflow : requested.workflows()) {
      if (!Boolean.TRUE.equals(
          jdbc.queryForObject(
              "SELECT EXISTS(SELECT 1 FROM workflows WHERE id=?)", Boolean.class, workflow)))
        throw new ContractProblem(IdentityErrorDefinitions.INVALID_SCOPE_WORKFLOW);
    }
    jdbc.update("DELETE FROM user_unit_scopes WHERE user_id=?", subject);
    jdbc.update("DELETE FROM user_workflow_scopes WHERE user_id=?", subject);
    jdbc.update(
        "INSERT INTO user_unit_scopes(user_id,mode) VALUES (?,?)",
        subject,
        requested.unitMode().name());
    for (UUID unit : requested.units())
      jdbc.update("INSERT INTO user_unit_scope_units(user_id,unit_id) VALUES (?,?)", subject, unit);
    jdbc.update(
        "INSERT INTO user_workflow_scopes(user_id,mode) VALUES (?,?)",
        subject,
        requested.workflowMode().name());
    for (UUID workflow : requested.workflows())
      jdbc.update(
          "INSERT INTO user_workflow_scope_items(user_id,workflow_id) VALUES (?,?)",
          subject,
          workflow);
    bumpUser(subject);
    event(actor, "system.scope.update", "user", subject, reason, json(before), json(requested));
  }

  private long ordinaryVersion(UUID subject, UUID actor) {
    if (subject.equals(actor) || reader.read(subject).system())
      throw new ContractProblem(IdentityErrorDefinitions.PROTECTED_TARGET);
    return jdbc.queryForObject("SELECT version FROM users WHERE id=?", Long.class, subject);
  }

  private void bumpUser(UUID subject) {
    jdbc.update("UPDATE users SET version=version+1,updated_at=now() WHERE id=?", subject);
  }

  private EffectiveAuthority unitActor(UUID id, boolean write, String capability) {
    guard.acquire(write);
    var actor = reader.read(id);
    if (!actor.system()) AuthorizationPolicy.requireCapability(actor, capability);
    if (actor.system()) requireConfigurable();
    return actor;
  }

  private void protect(UUID id, boolean write, ProtectedOperation operation) {
    guard.acquire(write);
    AuthorizationPolicy.requireProtected(reader.read(id), operation);
    requireConfigurable();
  }

  private void requireConfigurable() {
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT setup_state IN ('RESETTING','RESET_FAILED') FROM organization_settings WHERE id=1
        """,
            Boolean.class))) throw new ContractProblem(MAINTENANCE_CONFLICT);
  }

  private void validateRole(UUID id, AuthorityChangeSet.Kind kind) {
    integrity.validateProspectiveChange(new AuthorityChangeSet(kind, Map.of(), Set.of(id)));
  }

  private Role selectedRole(UUID id) {
    try {
      return role(id);
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IdentityAdminService.MissingIdentity();
    }
  }

  private Unit selectedUnit(UUID id) {
    try {
      return unit(id);
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IdentityAdminService.MissingIdentity();
    }
  }

  private Role role(UUID id) {
    return jdbc.queryForObject(
        """
        SELECT id,role_key,display_name,active,version FROM roles
          WHERE id=? AND role_key<>'super_user'
        """,
        ROLE,
        id);
  }

  private Unit unit(UUID id) {
    return jdbc.queryForObject(
        """
        SELECT id,name,active,version FROM organizational_units WHERE id=?
        """,
        UNIT,
        id);
  }

  private List<String> roleKeys(UUID id) {
    return jdbc.queryForList(
        """
        SELECT p.permission_key FROM role_grants g JOIN permissions p ON p.id=g.permission_id
        WHERE g.role_id=? AND p.ordinary_capability ORDER BY p.permission_key
        """,
        String.class,
        id);
  }

  private UUID permission(String key, boolean delegable) {
    return jdbc
        .query(
            """
        SELECT id FROM permissions WHERE permission_key=? AND ordinary_capability
          AND (NOT ? OR permission_key LIKE 'letter.%')
        """,
            (rs, n) -> rs.getObject(1, UUID.class), key, delegable)
        .stream()
        .findFirst()
        .orElseThrow(() -> new ContractProblem(IdentityErrorDefinitions.INVALID_CAPABILITY));
  }

  private static String roleSearch() {
    return """
        FROM roles WHERE role_key<>'super_user'
          AND (role_key ILIKE ? ESCAPE '!' OR display_name ILIKE ? ESCAPE '!')
        """;
  }

  private static String roleOrder(ListQuery query, String sort) {
    return query.orderBy(sort, Map.of("key", "role_key", "displayName", "display_name"), "id");
  }

  private <T> PageResult<T> page(
      ListQuery query,
      String where,
      String columns,
      String order,
      List<?> arguments,
      RowMapper<T> mapper) {
    long total = jdbc.queryForObject("SELECT count(*) " + where, Long.class, arguments.toArray());
    var args = new java.util.ArrayList<Object>(arguments);
    args.add(query.size());
    args.add(query.offset());
    var items =
        jdbc.query(
            "SELECT " + columns + " " + where + " ORDER BY " + order + " LIMIT ? OFFSET ?",
            mapper,
            args.toArray());
    return PageResult.of(items, query, total);
  }

  private static void version(long actual, long expected) {
    if (actual != expected) throw new IdentityAdminService.StaleUser();
  }

  private static ErrorDefinition conflict(String detail) {
    return new ErrorDefinition(
        "INVALID_STATE", HttpStatus.CONFLICT, ErrorDefinition.FailureKind.EXPECTED, detail);
  }

  private static String json(Object value) {
    return new tools.jackson.databind.json.JsonMapper().writeValueAsString(value);
  }

  private static String roleMetadata(Role role) {
    return json(Map.of("active", role.active(), "version", role.version()));
  }

  private static String unitMetadata(Unit unit) {
    return json(Map.of("active", unit.active(), "version", unit.version()));
  }

  private void event(
      UUID actor,
      String action,
      String kind,
      UUID target,
      String reason,
      String before,
      String after) {
    String context =
        jdbc.queryForObject(
            """
        SELECT jsonb_build_object('before',?::jsonb,'after',?::jsonb)::text
        """,
            String.class,
            before,
            after);
    audit.append(
        UUID.randomUUID(),
        actor,
        false,
        action,
        kind,
        target,
        reason,
        audit.actorSnapshot(actor),
        context,
        switch (kind) {
          case "unit" -> List.of(new AuditWriter.Unit(target, unit(target).name()));
          case "user" ->
              jdbc.query(
                  """
              SELECT o.id,o.name FROM users u JOIN organizational_units o ON o.id=u.unit_id
              WHERE u.id=?
              """,
                  (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
                  target);
          default -> List.of();
        });
  }
}
