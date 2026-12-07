package com.oas.server.user;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.workflow.WorkflowMembershipReader;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

public class IdentityAdminService {
  private static final ObjectMapper JSON = new ObjectMapper();

  public record Page<T>(List<T> items, int page, int size, long totalItems, int totalPages) {}

  public record Unit(UUID id, String name, boolean isHr, boolean active) {}

  public record Role(UUID id, String key, String displayName, boolean active) {}

  public record User(
      UUID id,
      String username,
      String displayName,
      String status,
      UUID roleId,
      String roleKey,
      String roleName,
      UUID unitId,
      String unitName,
      boolean mustChange,
      long version) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final TransactionTemplate tx;
  private final WorkflowMembershipReader memberships;
  private final AuditWriter auditWriter;
  private final Argon2PasswordEncoder passwords =
      Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

  public IdentityAdminService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      WorkflowMembershipReader memberships,
      AuditWriter auditWriter,
      org.springframework.transaction.PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.memberships = memberships;
    this.auditWriter = auditWriter;
    this.tx = new TransactionTemplate(manager);
  }

  public Page<Unit> units(UUID actor, int page, int size) {
    boolean su = isSuperUser(actor);
    String where =
        su
            ? ""
            : " WHERE o.active=true AND o.is_hr=false AND EXISTS (SELECT 1 FROM users a JOIN hr_scopes hs ON hs.hr_user_id=a.id WHERE a.id=? AND a.account_status='ACTIVE' AND (EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=a.role_id AND p.permission_key IN ('user.manage','user.transfer')) OR EXISTS(SELECT 1 FROM individual_grants ig JOIN permissions p ON p.id=ig.permission_id WHERE ig.user_id=a.id AND p.permission_key IN ('user.manage','user.transfer'))) AND (hs.scope_kind='ALL_UNITS' OR (hs.scope_kind='SELECTED_UNITS' AND EXISTS(SELECT 1 FROM hr_scope_units hu WHERE hu.hr_user_id=a.id AND hu.unit_id=o.id))))";
    Object[] args = su ? new Object[0] : new Object[] {actor};
    long total =
        jdbc.queryForObject(
            "SELECT count(*) FROM organizational_units o" + where, Long.class, args);
    var items =
        jdbc.query(
            "SELECT o.id,o.name,o.is_hr,o.active FROM organizational_units o"
                + where
                + " ORDER BY lower(o.name),o.id LIMIT ? OFFSET ?",
            (rs, n) ->
                new Unit(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getBoolean(3),
                    rs.getBoolean(4)),
            withLastTwo(args, size, (long) page * size));
    return new Page<>(items, page, size, total, (int) ((total + size - 1) / size));
  }

  public Unit createUnit(UUID actor, String name) {
    return tx.execute(
        s -> {
          guard.acquire(true);
          requireSuperUser(actor);
          requireNonBlank(name);
          UUID id = UUID.randomUUID();
          jdbc.update("INSERT INTO organizational_units(id,name) VALUES (?,?)", id, name.trim());
          audit(actor, "unit.create", "organizational_unit", id, "{}");
          return new Unit(id, name.trim(), false, true);
        });
  }

  public Unit updateUnit(UUID actor, UUID id, String name, Boolean active) {
    return tx.execute(
        s -> {
          guard.acquire(true);
          requireSuperUser(actor);
          requireNonBlank(name);
          Unit before =
              jdbc.queryForObject(
                  "SELECT id,name,is_hr,active FROM organizational_units WHERE id=?",
                  (rs, n) ->
                      new Unit(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getBoolean(3),
                          rs.getBoolean(4)),
                  id);
          if (Boolean.FALSE.equals(active)
              && jdbc.queryForObject(
                  "SELECT is_hr FROM organizational_units WHERE id=?", Boolean.class, id))
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.HR_UNIT_PROTECTED);
          if (Boolean.FALSE.equals(active)
              && jdbc.queryForObject(
                      "SELECT count(*) FROM users WHERE unit_id=? AND account_status='ACTIVE'",
                      Integer.class,
                      id)
                  > 0)
            throw new com.oas.server.common.InvalidInput(IdentityAdminErrorDefinitions.UNIT_IN_USE);
          jdbc.update(
              "UPDATE organizational_units SET name=COALESCE(?,name),active=COALESCE(?,active) WHERE id=?",
              name == null ? null : name.trim(),
              active,
              id);
          Unit after =
              jdbc.queryForObject(
                  "SELECT id,name,is_hr,active FROM organizational_units WHERE id=?",
                  (rs, n) ->
                      new Unit(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getBoolean(3),
                          rs.getBoolean(4)),
                  id);
          audit(
              actor,
              "unit.update",
              "organizational_unit",
              id,
              json(Map.of("before", before, "after", after)));
          return after;
        });
  }

  public Page<Role> roles(UUID actor, int page, int size) {
    boolean su = isSuperUser(actor);
    String where =
        su
            ? ""
            : " WHERE active=true AND role_key<>'super_user' AND EXISTS(SELECT 1 FROM users a JOIN organizational_units au ON au.id=a.unit_id JOIN hr_scopes hs ON hs.hr_user_id=a.id WHERE a.id=? AND a.account_status='ACTIVE' AND au.is_hr=true AND (EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=a.role_id AND p.permission_key='user.manage') OR EXISTS(SELECT 1 FROM individual_grants ig JOIN permissions p ON p.id=ig.permission_id WHERE ig.user_id=a.id AND p.permission_key='user.manage')))";
    Object[] params = su ? new Object[0] : new Object[] {actor};
    long total = jdbc.queryForObject("SELECT count(*) FROM roles" + where, Long.class, params);
    var items =
        jdbc.query(
            "SELECT id,role_key,display_name,active FROM roles"
                + where
                + " ORDER BY role_key,id LIMIT ? OFFSET ?",
            (rs, n) ->
                new Role(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getBoolean(4)),
            withLastTwo(params, size, (long) page * size));
    return new Page<>(items, page, size, total, (int) ((total + size - 1) / size));
  }

  public Role createRole(UUID actor, String key, String label) {
    return tx.execute(
        s -> {
          guard.acquire(true);
          requireSuperUser(actor);
          requireNonBlank(label);
          String canonical = key;
          if (canonical == null
              || !canonical.matches("[a-z][a-z0-9_]{0,99}")
              || canonical.equals("super_user"))
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.PROTECTED_ROLE_KEY);
          UUID id = UUID.randomUUID();
          jdbc.update(
              "INSERT INTO roles(id,role_key,display_name) VALUES (?,?,?)",
              id,
              canonical,
              label.trim());
          audit(actor, "role.create", "role", id, "{}");
          return new Role(id, canonical, label.trim(), true);
        });
  }

  public Role updateRole(UUID actor, UUID id, String label, Boolean active) {
    return tx.execute(
        s -> {
          guard.acquire(true);
          requireSuperUser(actor);
          requireNonBlank(label);
          String key =
              jdbc.queryForObject("SELECT role_key FROM roles WHERE id=?", String.class, id);
          Role before =
              jdbc.queryForObject(
                  "SELECT id,role_key,display_name,active FROM roles WHERE id=?",
                  (rs, n) ->
                      new Role(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getString(3),
                          rs.getBoolean(4)),
                  id);
          if ("super_user".equals(key) && Boolean.FALSE.equals(active))
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.PROTECTED_ROLE);
          memberships.lockCurrentWorkflowsForRole(id);
          if (Boolean.FALSE.equals(active)
              && jdbc.queryForObject(
                      "SELECT count(*) FROM users WHERE role_id=? AND account_status='ACTIVE'",
                      Integer.class,
                      id)
                  > 0)
            throw new com.oas.server.common.InvalidInput(IdentityAdminErrorDefinitions.ROLE_IN_USE);
          jdbc.update(
              "UPDATE roles SET display_name=COALESCE(?,display_name),active=COALESCE(?,active) WHERE id=?",
              label == null ? null : label.trim(),
              active,
              id);
          Role after =
              jdbc.queryForObject(
                  "SELECT id,role_key,display_name,active FROM roles WHERE id=?",
                  (rs, n) ->
                      new Role(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getString(3),
                          rs.getBoolean(4)),
                  id);
          audit(actor, "role.update", "role", id, json(Map.of("before", before, "after", after)));
          return after;
        });
  }

  public List<Map<String, Object>> permissions(UUID actor) {
    requireSuperUser(actor);
    return jdbc.query(
        "SELECT id,permission_key,individual_grantable FROM permissions ORDER BY permission_key",
        (rs, n) ->
            Map.of(
                "id",
                rs.getObject(1, UUID.class),
                "key",
                rs.getString(2),
                "individualGrantable",
                rs.getBoolean(3)));
  }

  public List<UUID> rolePermissions(UUID actor, UUID role) {
    requireSuperUser(actor);
    return jdbc.query(
        "SELECT permission_id FROM role_grants WHERE role_id=? ORDER BY permission_id",
        (rs, n) -> rs.getObject(1, UUID.class),
        role);
  }

  public void setRoleHistoricalReading(UUID actor, UUID role, boolean enabled) {
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          requireHistoryGrantAuthority(actor, null, true);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM roles WHERE id=? AND role_key<>'super_user' AND active=true",
                  Integer.class,
                  role)
              == 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.ROLE_UNAVAILABLE);
          memberships.lockCurrentWorkflowsForRole(role);
          UUID permission = permissionId("letter.read_history");
          boolean before =
              jdbc.queryForObject(
                      "SELECT count(*) FROM role_grants WHERE role_id=? AND permission_id=?",
                      Integer.class,
                      role,
                      permission)
                  > 0;
          jdbc.update(
              enabled
                  ? "INSERT INTO role_grants(role_id,permission_id) VALUES (?,?) ON CONFLICT DO NOTHING"
                  : "DELETE FROM role_grants WHERE role_id=? AND permission_id=?",
              role,
              permission);
          audit(
              actor,
              "role.historical_reading",
              "role",
              role,
              json(Map.of("before", before, "after", enabled)));
        });
  }

  public void setUserHistoricalReading(UUID actor, UUID user, boolean enabled) {
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN organizational_units o ON o.id=u.unit_id JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND o.is_hr=false AND r.role_key<>'super_user'",
                  Integer.class,
                  user)
              == 0) throw new MissingIdentity();
          requireHistoryGrantAuthority(actor, user, false);
          UUID permission = permissionId("letter.read_history");
          boolean before =
              jdbc.queryForObject(
                      "SELECT count(*) FROM individual_grants WHERE user_id=? AND permission_id=?",
                      Integer.class,
                      user,
                      permission)
                  > 0;
          if (enabled)
            jdbc.update(
                "INSERT INTO individual_grants(user_id,permission_id) VALUES (?,?) ON CONFLICT DO NOTHING",
                user,
                permission);
          else
            jdbc.update(
                "DELETE FROM individual_grants WHERE user_id=? AND permission_id=?",
                user,
                permission);
          audit(
              actor,
              "user.historical_reading",
              "user",
              user,
              json(Map.of("before", before, "after", enabled)));
        });
  }

  private UUID permissionId(String key) {
    return jdbc.queryForObject(
        "SELECT id FROM permissions WHERE permission_key=?", UUID.class, key);
  }

  private void requireHistoryGrantAuthority(UUID actor, UUID target, boolean roleLevel) {
    try {
      requireSuperUser(actor);
      return;
    } catch (com.oas.server.common.ForbiddenOperation ignored) {
    }
    Integer delegated =
        jdbc.queryForObject(
            "SELECT count(*) FROM users u JOIN organizational_units o ON o.id=u.unit_id LEFT JOIN role_grants rg ON rg.role_id=u.role_id JOIN permissions p ON p.permission_key='access.historical_read_manage' LEFT JOIN individual_grants ig ON ig.user_id=u.id AND ig.permission_id=p.id WHERE u.id=? AND u.account_status='ACTIVE' AND o.is_hr=true AND (rg.permission_id=p.id OR ig.permission_id=p.id)",
            Integer.class,
            actor);
    if (delegated == null || delegated == 0) throw new com.oas.server.common.ForbiddenOperation();
    String kind =
        jdbc
            .query(
                "SELECT scope_kind FROM hr_scopes WHERE hr_user_id=?",
                (rs, n) -> rs.getString(1),
                actor)
            .stream()
            .findFirst()
            .orElse("");
    if (roleLevel) {
      if (!kind.equals("ALL_UNITS")) throw new com.oas.server.common.ForbiddenOperation();
    } else {
      if (jdbc.queryForObject(
              "SELECT count(*) FROM users u JOIN organizational_units o ON o.id=u.unit_id JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND o.is_hr=false AND r.role_key<>'super_user'",
              Integer.class,
              target)
          == 0) throw new com.oas.server.common.ForbiddenOperation();
      UUID unit = jdbc.queryForObject("SELECT unit_id FROM users WHERE id=?", UUID.class, target);
      if (!kind.equals("ALL_UNITS")
          && (kind.isEmpty()
              || jdbc.queryForObject(
                      "SELECT count(*) FROM hr_scope_units WHERE hr_user_id=? AND unit_id=?",
                      Integer.class,
                      actor,
                      unit)
                  == 0)) throw new com.oas.server.common.ForbiddenOperation();
    }
  }

  public void setRolePermissions(UUID actor, UUID role, List<UUID> permissions) {
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          requireSuperUser(actor);
          String key =
              jdbc.queryForObject("SELECT role_key FROM roles WHERE id=?", String.class, role);
          if ("super_user".equals(key))
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.PROTECTED_GRANTS);
          if (permissions.stream().distinct().count() != permissions.size())
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.DUPLICATE_PERMISSION);
          int count =
              permissions.isEmpty()
                  ? 0
                  : jdbc.queryForObject(
                      "SELECT count(*) FROM permissions WHERE id IN ("
                          + String.join(",", java.util.Collections.nCopies(permissions.size(), "?"))
                          + ") AND permission_key NOT IN ('user.manage','user.transfer','access.grant_individual','access.historical_read_manage','workflow.occupant_manage','workflow.leaf_manage','workflow.pause','audit.read')",
                      Integer.class,
                      permissions.toArray());
          if (count != permissions.size())
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.PERMISSION_UNAVAILABLE);
          memberships.lockCurrentWorkflowsForRole(role);
          List<UUID> before =
              jdbc.query(
                  "SELECT permission_id FROM role_grants WHERE role_id=? ORDER BY permission_id",
                  (rs, n) -> rs.getObject(1, UUID.class),
                  role);
          UUID review = permissionId("letter.review");
          if (!permissions.contains(review)
              && jdbc.queryForObject(
                      "SELECT count(*) FROM node_occupancies no JOIN users u ON u.id=no.user_id WHERE u.role_id=? AND no.ended_at IS NULL",
                      Integer.class,
                      role)
                  > 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.REVIEW_CAPABILITY_REQUIRED);
          UUID acknowledge = permissionId("letter.acknowledge");
          if (!permissions.contains(acknowledge)
              && jdbc.queryForObject(
                      "SELECT count(*) FROM node_occupancies no JOIN users u ON u.id=no.user_id WHERE no.ended_at IS NULL AND u.role_id=?",
                      Integer.class,
                      role)
                  > 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.ACKNOWLEDGEMENT_CAPABILITY_REQUIRED);
          jdbc.update("DELETE FROM role_grants WHERE role_id=?", role);
          for (UUID permission : permissions)
            jdbc.update(
                "INSERT INTO role_grants(role_id,permission_id) VALUES (?,?)", role, permission);
          audit(
              actor,
              "role.grants_replace",
              "role",
              role,
              json(Map.of("beforePermissionIds", before, "afterPermissionIds", permissions)));
        });
  }

  public List<UUID> individualPermissions(UUID actor, UUID user) {
    return tx.execute(
        status -> {
          guard.acquire(false);
          requireGrantEditAuthority(actor, user);
          return jdbc.query(
              "SELECT permission_id FROM individual_grants WHERE user_id=? AND permission_id IN (SELECT id FROM permissions WHERE individual_grantable OR (permission_key IN ('user.manage','user.transfer','access.grant_individual','access.historical_read_manage','workflow.occupant_manage','workflow.leaf_manage','workflow.pause','audit.read') AND EXISTS(SELECT 1 FROM users u JOIN organizational_units o ON o.id=u.unit_id WHERE u.id=? AND o.is_hr=true)))",
              (rs, n) -> rs.getObject(1, UUID.class),
              user,
              user);
        });
  }

  public void setIndividualPermissions(UUID actor, UUID user, List<UUID> permissions) {
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          requireGrantEditAuthority(actor, user);
          boolean targetHr =
              jdbc.queryForObject(
                  "SELECT o.is_hr FROM users u JOIN organizational_units o ON o.id=u.unit_id WHERE u.id=?",
                  Boolean.class,
                  user);
          if (permissions.stream().distinct().count() != permissions.size())
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.DUPLICATE_PERMISSION);
          int count =
              permissions.isEmpty()
                  ? 0
                  : jdbc.queryForObject(
                      "SELECT count(*) FROM permissions WHERE id IN ("
                          + String.join(",", java.util.Collections.nCopies(permissions.size(), "?"))
                          + ") AND (individual_grantable=true OR (? AND permission_key IN ('user.manage','user.transfer','access.grant_individual','access.historical_read_manage','workflow.occupant_manage','workflow.leaf_manage','workflow.pause','audit.read')))",
                      Integer.class,
                      withLast(permissions.toArray(), targetHr));
          if (count != permissions.size())
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.PERMISSION_NOT_GRANTABLE);
          List<UUID> before = auditIndividualGrants(user);
          jdbc.update(
              "DELETE FROM individual_grants WHERE user_id=? AND permission_id IN (SELECT id FROM permissions WHERE individual_grantable OR (? AND permission_key IN ('user.manage','user.transfer','access.grant_individual','access.historical_read_manage','workflow.occupant_manage','workflow.leaf_manage','workflow.pause','audit.read')))",
              user,
              targetHr);
          for (UUID permission : permissions)
            jdbc.update(
                "INSERT INTO individual_grants(user_id,permission_id) VALUES (?,?)",
                user,
                permission);
          audit(
              actor,
              "user.individual_grants_replace",
              "user",
              user,
              json(
                  Map.of(
                      "beforePermissionIds",
                      before,
                      "afterPermissionIds",
                      auditIndividualGrants(user))));
        });
  }

  private List<UUID> auditIndividualGrants(UUID user) {
    return jdbc.queryForList(
        "SELECT permission_id FROM individual_grants WHERE user_id=? ORDER BY permission_id",
        UUID.class,
        user);
  }

  public Map<String, Object> hrScope(UUID actor, UUID user) {
    requireSuperUser(actor);
    var rows =
        jdbc.query(
            "SELECT scope_kind FROM hr_scopes WHERE hr_user_id=?",
            (rs, n) -> rs.getString(1),
            user);
    if (rows.isEmpty()) throw new MissingIdentity();
    return Map.of(
        "kind",
        rows.getFirst(),
        "unitIds",
        jdbc.query(
            "SELECT unit_id FROM hr_scope_units WHERE hr_user_id=? ORDER BY unit_id",
            (rs, n) -> rs.getObject(1, UUID.class),
            user));
  }

  public void setHrScope(UUID actor, UUID user, String kind, List<UUID> units) {
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          requireSuperUser(actor);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN organizational_units o ON o.id=u.unit_id WHERE u.id=? AND o.is_hr=true",
                  Integer.class,
                  user)
              == 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.TARGET_NOT_HR);
          if (!kind.equals("ALL_UNITS") && !kind.equals("SELECTED_UNITS"))
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.INVALID_SCOPE);
          if (kind.equals("SELECTED_UNITS") && units.isEmpty())
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.SELECTED_SCOPE_REQUIRES_UNITS);
          if (kind.equals("ALL_UNITS") && !units.isEmpty())
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.ALL_UNITS_SCOPE_HAS_NO_UNITS);
          if (units.stream().distinct().count() != units.size())
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.DUPLICATE_SCOPE_UNIT);
          if (!units.isEmpty()
              && jdbc.queryForObject(
                      "SELECT count(*) FROM organizational_units WHERE id IN ("
                          + String.join(",", java.util.Collections.nCopies(units.size(), "?"))
                          + ") AND active=true AND is_hr=false",
                      Integer.class,
                      units.toArray())
                  != units.size())
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.SCOPE_UNIT_UNAVAILABLE);
          var previousUnits =
              jdbc.query(
                  "SELECT unit_id FROM hr_scope_units WHERE hr_user_id=?",
                  (rs, n) -> rs.getObject(1, UUID.class),
                  user);
          String previousKind =
              jdbc
                  .query(
                      "SELECT scope_kind FROM hr_scopes WHERE hr_user_id=?",
                      (rs, n) -> rs.getString(1),
                      user)
                  .stream()
                  .findFirst()
                  .orElse("NONE");
          jdbc.update(
              "INSERT INTO hr_scopes(hr_user_id,scope_kind) VALUES (?,?) ON CONFLICT(hr_user_id) DO UPDATE SET scope_kind=EXCLUDED.scope_kind",
              user,
              kind);
          jdbc.update("DELETE FROM hr_scope_units WHERE hr_user_id=?", user);
          for (UUID unit : units)
            jdbc.update("INSERT INTO hr_scope_units(hr_user_id,unit_id) VALUES (?,?)", user, unit);
          audit(
              actor,
              "hr.scope_change",
              "user",
              user,
              json(
                  Map.of(
                      "beforeKind",
                      previousKind,
                      "beforeUnitIds",
                      previousUnits,
                      "afterKind",
                      kind,
                      "afterUnitIds",
                      units)),
              auditScopeUnits(previousKind, kind, previousUnits));
        });
  }

  public void deleteHrScope(UUID actor, UUID user) {
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          requireSuperUser(actor);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM users u JOIN organizational_units o ON o.id=u.unit_id WHERE u.id=? AND o.is_hr=true",
                  Integer.class,
                  user)
              == 0) throw new MissingIdentity();
          var previousUnits =
              jdbc.query(
                  "SELECT unit_id FROM hr_scope_units WHERE hr_user_id=?",
                  (rs, n) -> rs.getObject(1, UUID.class),
                  user);
          String previousKind =
              jdbc
                  .query(
                      "SELECT scope_kind FROM hr_scopes WHERE hr_user_id=?",
                      (rs, n) -> rs.getString(1),
                      user)
                  .stream()
                  .findFirst()
                  .orElse("NONE");
          jdbc.update("DELETE FROM hr_scopes WHERE hr_user_id=?", user);
          audit(
              actor,
              "hr.scope_remove",
              "user",
              user,
              json(
                  Map.of(
                      "beforeKind",
                      previousKind,
                      "beforeUnitIds",
                      previousUnits,
                      "afterKind",
                      "NONE",
                      "afterUnitIds",
                      List.of())),
              auditScopeUnits(previousKind, "NONE", previousUnits));
        });
  }

  private List<UUID> auditScopeUnits(String before, String after, List<UUID> previous) {
    if (!before.equals("ALL_UNITS") && !after.equals("ALL_UNITS")) return previous;
    return jdbc.queryForList(
        "SELECT id FROM organizational_units WHERE active AND NOT is_hr ORDER BY id", UUID.class);
  }

  public Page<User> users(
      UUID actor, int page, int size, UUID unit, UUID role, String status, String search) {
    boolean su = isSuperUser(actor);
    String where =
        su
            ? " WHERE 1=1"
            : " WHERE ou.is_hr=false AND r.role_key<>'super_user' AND EXISTS (SELECT 1 FROM users a JOIN organizational_units au ON au.id=a.unit_id WHERE a.id=? AND a.account_status='ACTIVE' AND au.is_hr=true AND (EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=a.role_id AND p.permission_key='user.manage') OR EXISTS(SELECT 1 FROM individual_grants ig JOIN permissions p ON p.id=ig.permission_id WHERE ig.user_id=a.id AND p.permission_key='user.manage')) AND (EXISTS(SELECT 1 FROM hr_scopes hs WHERE hs.hr_user_id=a.id AND hs.scope_kind='ALL_UNITS') OR EXISTS(SELECT 1 FROM hr_scopes hs JOIN hr_scope_units hu ON hu.hr_user_id=hs.hr_user_id WHERE hs.hr_user_id=a.id AND hs.scope_kind='SELECTED_UNITS' AND hu.unit_id=u.unit_id)))";
    var params = new java.util.ArrayList<Object>();
    if (!su) params.add(actor);
    if (unit != null) {
      where += " AND u.unit_id=?";
      params.add(unit);
    }
    if (role != null) {
      where += " AND u.role_id=?";
      params.add(role);
    }
    if (status != null) {
      where += " AND u.account_status=?";
      params.add(status);
    }
    if (search != null && !search.isBlank()) {
      where += " AND (u.username LIKE ? OR lower(u.display_name) LIKE ?)";
      String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
      params.add(pattern);
      params.add(pattern);
    }
    String from =
        " FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units ou ON ou.id=u.unit_id";
    long total =
        jdbc.queryForObject("SELECT count(*)" + from + where, Long.class, params.toArray());
    var listParams = withLastTwo(params.toArray(), size, (long) page * size);
    var items =
        jdbc.query(
            userSelect() + where + " ORDER BY u.username,u.id LIMIT ? OFFSET ?",
            (rs, n) -> user(rs),
            listParams);
    return new Page<>(items, page, size, total, (int) ((total + size - 1) / size));
  }

  public User createUser(
      UUID actor, String username, String displayName, UUID unit, UUID role, String tempPassword) {
    String canonicalUsername = UsernameRules.canonical(username);
    return tx.execute(
        s -> {
          guard.acquire(true);
          validateAssignableTarget(unit, role);
          requireManageUnit(actor, unit, "user.manage", role);
          if (tempPassword.length() < 12 || tempPassword.length() > 128)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.PASSWORD_LENGTH);
          UUID id = UUID.randomUUID();
          try {
            jdbc.update(
                "INSERT INTO users(id,username,display_name,unit_id,role_id,password_hash,account_status,must_change_password) VALUES (?,?,?,?,?,?,'ACTIVE',true)",
                id,
                canonicalUsername,
                displayName.trim(),
                unit,
                role,
                passwords.encode(tempPassword));
          } catch (org.springframework.dao.DataAccessException failure) {
            var conflict =
                com.oas.server.common.UniqueConstraintErrors.translate(failure, "users_username");
            if (conflict != null) throw conflict;
            throw failure;
          }
          audit(actor, "user.create", "user", id, "{}");
          return byId(actor, id);
        });
  }

  public User byId(UUID actor, UUID id) {
    return tx.execute(
        status -> {
          guard.acquire(false);
          requireManageUser(actor, id, "user.manage", null);
          var rows = jdbc.query(userSelect() + " WHERE u.id=?", (rs, n) -> user(rs), id);
          if (rows.isEmpty()) throw new MissingIdentity();
          return rows.getFirst();
        });
  }

  public User updateUser(UUID actor, UUID id, String displayName, long expectedVersion) {
    return tx.execute(
        s -> {
          guard.acquire(true);
          requireManageUser(actor, id, "user.manage", null);
          memberships.lockCurrentWorkflows(id);
          String before =
              jdbc.queryForObject("SELECT display_name FROM users WHERE id=?", String.class, id);
          if (jdbc.update(
                  "UPDATE users SET display_name=?,version=version+1,updated_at=now() WHERE id=? AND version=?",
                  displayName.trim(),
                  id,
                  expectedVersion)
              != 1) throw new StaleUser();
          String after =
              jdbc.queryForObject("SELECT display_name FROM users WHERE id=?", String.class, id);
          audit(actor, "user.update", "user", id, json(Map.of("before", before, "after", after)));
          return byId(actor, id);
        });
  }

  public User changeRole(UUID actor, UUID id, UUID roleId, long expectedVersion, String reason) {
    return tx.execute(
        s -> {
          guard.acquire(true);
          requireManageUser(actor, id, "user.manage", null);
          memberships.lockCurrentWorkflows(id);
          UUID previousRole =
              jdbc.queryForObject("SELECT role_id FROM users WHERE id=?", UUID.class, id);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM roles WHERE id=? AND active=true AND role_key<>'super_user'",
                  Integer.class,
                  roleId)
              == 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.ROLE_UNAVAILABLE);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM node_occupancies no JOIN workflow_version_nodes vn ON vn.node_id=no.node_id AND vn.workflow_id=no.workflow_id JOIN workflow_versions v ON v.id=vn.version_id WHERE no.user_id=? AND no.ended_at IS NULL AND vn.required_role_id<>? AND (v.ended_at IS NULL OR EXISTS(SELECT 1 FROM instance_steps st JOIN workflow_instances wi ON wi.id=st.instance_id WHERE st.version_node_id=vn.id AND wi.state='ACTIVE'))",
                  Integer.class,
                  id,
                  roleId)
              > 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.ROLE_MEMBERSHIP_CONFLICT);
          if (jdbc.queryForObject(
                      "SELECT count(*) FROM node_occupancies no WHERE no.user_id=? AND no.ended_at IS NULL",
                      Integer.class,
                      id)
                  > 0
              && jdbc.queryForObject(
                      "SELECT count(*) FROM permissions p WHERE p.permission_key='letter.review' AND NOT EXISTS(SELECT 1 FROM role_grants rg WHERE rg.role_id=? AND rg.permission_id=p.id) AND NOT EXISTS(SELECT 1 FROM individual_grants ig WHERE ig.user_id=? AND ig.permission_id=p.id)",
                      Integer.class,
                      roleId,
                      id)
                  > 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.REVIEW_CAPABILITY_REQUIRED);
          if (jdbc.queryForObject(
                      "SELECT count(*) FROM node_occupancies no WHERE no.ended_at IS NULL AND no.user_id=?",
                      Integer.class,
                      id)
                  > 0
              && jdbc.queryForObject(
                      "SELECT count(*) FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=? AND p.permission_key='letter.acknowledge'",
                      Integer.class,
                      roleId)
                  == 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.ACKNOWLEDGEMENT_CAPABILITY_REQUIRED);
          if (jdbc.update(
                  "UPDATE users SET role_id=?,version=version+1,updated_at=now() WHERE id=? AND version=? AND role_id<>(SELECT id FROM roles WHERE role_key='super_user')",
                  roleId,
                  id,
                  expectedVersion)
              != 1) throw new StaleUser();
          audit(
              actor,
              "user.role_change",
              "user",
              id,
              json(Map.of("beforeRoleId", previousRole, "afterRoleId", roleId)),
              reason,
              List.of());
          return byId(actor, id);
        });
  }

  public User transfer(UUID actor, UUID id, UUID unitId, long expectedVersion, String reason) {
    return tx.execute(
        s -> {
          guard.acquire(true);
          requireManageUser(actor, id, "user.transfer", unitId);
          if (jdbc.queryForObject(
                  "SELECT count(*) FROM organizational_units WHERE id=? AND active=true AND is_hr=false",
                  Integer.class,
                  unitId)
              == 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.UNIT_UNAVAILABLE);
          UUID sourceUnit = userUnit(id);
          if (jdbc.update(
                  "UPDATE users SET unit_id=?,version=version+1,updated_at=now() WHERE id=? AND version=?",
                  unitId,
                  id,
                  expectedVersion)
              != 1) throw new StaleUser();
          audit(
              actor,
              "user.unit_transfer",
              "user",
              id,
              json(Map.of("beforeUnitId", sourceUnit, "afterUnitId", unitId)),
              reason,
              List.of(sourceUnit));
          return jdbc.queryForObject(userSelect() + " WHERE u.id=?", (rs, n) -> user(rs), id);
        });
  }

  public void setEnabled(
      UUID actor, UUID id, long expectedVersion, boolean enabled, String reason) {
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          requireManageUser(actor, id, "user.manage", null);
          memberships.lockCurrentWorkflows(id);
          String before =
              jdbc.queryForObject("SELECT account_status FROM users WHERE id=?", String.class, id);
          if (!enabled
              && jdbc.queryForObject(
                      "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND r.role_key='super_user'",
                      Integer.class,
                      id)
                  > 0
              && jdbc.queryForObject(
                      "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.account_status='ACTIVE' AND r.role_key='super_user'",
                      Integer.class)
                  <= 1)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.LAST_SUPER_USER);
          if (enabled
              && jdbc.queryForObject(
                      "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units o ON o.id=u.unit_id WHERE u.id=? AND r.active=true AND o.active=true",
                      Integer.class,
                      id)
                  == 0)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.ACCOUNT_ASSIGNMENT_UNAVAILABLE);
          if (jdbc.update(
                  "UPDATE users SET account_status=?,credential_version=credential_version+1,version=version+1,updated_at=now() WHERE id=? AND version=?",
                  enabled ? "ACTIVE" : "DISABLED",
                  id,
                  expectedVersion)
              != 1) throw new StaleUser();
          jdbc.update(
              "UPDATE refresh_sessions SET revoked_at=now(),revocation_reason=? WHERE user_id=? AND revoked_at IS NULL",
              enabled ? "ACCOUNT_ENABLED" : "ACCOUNT_DISABLED",
              id);
          audit(
              actor,
              enabled ? "user.enable" : "user.disable",
              "user",
              id,
              json(Map.of("beforeStatus", before, "afterStatus", enabled ? "ACTIVE" : "DISABLED")),
              reason,
              List.of());
        });
  }

  public void resetPassword(UUID actor, UUID id, String password, String reason) {
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          requireManageUser(actor, id, "user.manage", null);
          memberships.lockCurrentWorkflows(id);
          long beforeVersion =
              jdbc.queryForObject("SELECT version FROM users WHERE id=?", Long.class, id);
          if (password.length() < 12 || password.length() > 128)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.PASSWORD_LENGTH);
          if (jdbc.update(
                  "UPDATE users SET password_hash=?,must_change_password=true,credential_version=credential_version+1,version=version+1,updated_at=now() WHERE id=? AND role_id<>(SELECT id FROM roles WHERE role_key='super_user')",
                  passwords.encode(password),
                  id)
              != 1)
            throw new com.oas.server.common.InvalidInput(
                IdentityAdminErrorDefinitions.ACCOUNT_CANNOT_RESET);
          jdbc.update(
              "UPDATE refresh_sessions SET revoked_at=now(),revocation_reason='PASSWORD_RESET' WHERE user_id=? AND revoked_at IS NULL",
              id);
          audit(
              actor,
              "user.password_reset",
              "user",
              id,
              json(Map.of("beforeVersion", beforeVersion, "afterVersion", beforeVersion + 1)),
              reason,
              List.of());
        });
  }

  private void requireManageUnit(UUID actor, UUID unit, String capability, UUID role) {
    if (isSuperUser(actor)) return;
    Integer allowed =
        jdbc.queryForObject(
            "SELECT count(*) FROM users a JOIN organizational_units au ON au.id=a.unit_id JOIN organizational_units tu ON tu.id=? JOIN roles tr ON tr.id=? WHERE a.id=? AND a.account_status='ACTIVE' AND au.is_hr=true AND tu.is_hr=false AND tr.active=true AND tr.role_key<>'super_user' AND (EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=a.role_id AND p.permission_key=?) OR EXISTS(SELECT 1 FROM individual_grants ig JOIN permissions p ON p.id=ig.permission_id WHERE ig.user_id=a.id AND p.permission_key=?)) AND (EXISTS(SELECT 1 FROM hr_scopes hs WHERE hs.hr_user_id=a.id AND hs.scope_kind='ALL_UNITS') OR EXISTS(SELECT 1 FROM hr_scopes hs JOIN hr_scope_units hu ON hu.hr_user_id=hs.hr_user_id WHERE hs.hr_user_id=a.id AND hs.scope_kind='SELECTED_UNITS' AND hu.unit_id=tu.id))",
            Integer.class,
            unit,
            role,
            actor,
            capability,
            capability);
    if (allowed == null || allowed == 0) throw new com.oas.server.common.ForbiddenOperation();
  }

  private void validateAssignableTarget(UUID unit, UUID role) {
    if (jdbc.queryForObject(
            "SELECT count(*) FROM organizational_units WHERE id=? AND active=true",
            Integer.class,
            unit)
        == 0)
      throw new com.oas.server.common.InvalidInput(IdentityAdminErrorDefinitions.UNIT_UNAVAILABLE);
    if (jdbc.queryForObject(
            "SELECT count(*) FROM roles WHERE id=? AND active=true AND role_key<>'super_user'",
            Integer.class,
            role)
        == 0)
      throw new com.oas.server.common.InvalidInput(IdentityAdminErrorDefinitions.ROLE_UNAVAILABLE);
  }

  private static void requireNonBlank(String value) {
    if (value != null && value.isBlank())
      throw new com.oas.server.common.InvalidInput(IdentityAdminErrorDefinitions.VALUE_REQUIRED);
  }

  private static String json(Map<String, ?> value) {
    try {
      return JSON.writeValueAsString(value);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static Object[] withLast(Object[] values, Object last) {
    Object[] result = java.util.Arrays.copyOf(values, values.length + 1);
    result[values.length] = last;
    return result;
  }

  private static Object[] withLastTwo(Object[] values, Object first, Object second) {
    Object[] result = java.util.Arrays.copyOf(values, values.length + 2);
    result[values.length] = first;
    result[values.length + 1] = second;
    return result;
  }

  private void requireGrantEditAuthority(UUID actor, UUID target) {
    if (isSuperUser(actor)) {
      if (Boolean.TRUE.equals(
          jdbc.queryForObject(
              "SELECT EXISTS(SELECT 1 FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND r.role_key='super_user')",
              Boolean.class,
              target))) throw new com.oas.server.common.ForbiddenOperation();
      return;
    }
    Integer allowed =
        jdbc.queryForObject(
            "SELECT count(*) FROM users a JOIN organizational_units au ON au.id=a.unit_id JOIN users t ON t.id=? JOIN organizational_units tu ON tu.id=t.unit_id JOIN roles tr ON tr.id=t.role_id WHERE a.id=? AND a.account_status='ACTIVE' AND au.is_hr=true AND tu.is_hr=false AND tr.role_key<>'super_user' AND (EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=a.role_id AND p.permission_key='access.grant_individual') OR EXISTS(SELECT 1 FROM individual_grants ig JOIN permissions p ON p.id=ig.permission_id WHERE ig.user_id=a.id AND p.permission_key='access.grant_individual')) AND (EXISTS(SELECT 1 FROM hr_scopes hs WHERE hs.hr_user_id=a.id AND hs.scope_kind='ALL_UNITS') OR EXISTS(SELECT 1 FROM hr_scopes hs JOIN hr_scope_units hu ON hu.hr_user_id=hs.hr_user_id WHERE hs.hr_user_id=a.id AND hs.scope_kind='SELECTED_UNITS' AND hu.unit_id=t.unit_id))",
            Integer.class,
            target,
            actor);
    if (allowed == null || allowed == 0) throw new com.oas.server.common.ForbiddenOperation();
  }

  private void requireManageUser(UUID actor, UUID target, String capability, UUID destination) {
    if (isSuperUser(actor)) return;
    Integer allowed =
        jdbc.queryForObject(
            "SELECT count(*) FROM users a JOIN organizational_units au ON au.id=a.unit_id JOIN users t ON t.id=? JOIN organizational_units tu ON tu.id=t.unit_id JOIN roles tr ON tr.id=t.role_id WHERE a.id=? AND a.account_status='ACTIVE' AND au.is_hr=true AND tr.role_key<>'super_user' AND tu.is_hr=false AND (EXISTS(SELECT 1 FROM role_grants rg JOIN permissions p ON p.id=rg.permission_id WHERE rg.role_id=a.role_id AND p.permission_key=?) OR EXISTS(SELECT 1 FROM individual_grants ig JOIN permissions p ON p.id=ig.permission_id WHERE ig.user_id=a.id AND p.permission_key=?)) AND (EXISTS(SELECT 1 FROM hr_scopes hs WHERE hs.hr_user_id=a.id AND hs.scope_kind='ALL_UNITS') OR EXISTS(SELECT 1 FROM hr_scopes hs JOIN hr_scope_units hu ON hu.hr_user_id=hs.hr_user_id WHERE hs.hr_user_id=a.id AND hs.scope_kind='SELECTED_UNITS' AND hu.unit_id=tu.id))",
            Integer.class,
            target,
            actor,
            capability,
            capability);
    if (allowed == null || allowed == 0) throw new com.oas.server.common.ForbiddenOperation();
    if (destination != null
        && jdbc.queryForObject(
                "SELECT count(*) FROM hr_scopes hs JOIN organizational_units d ON d.id=? AND d.active=true AND d.is_hr=false WHERE hs.hr_user_id=? AND ((hs.scope_kind='ALL_UNITS') OR (hs.scope_kind='SELECTED_UNITS' AND EXISTS(SELECT 1 FROM hr_scope_units hu WHERE hu.hr_user_id=hs.hr_user_id AND hu.unit_id=d.id)))",
                Integer.class,
                destination,
                actor)
            == 0) throw new com.oas.server.common.ForbiddenOperation();
  }

  private boolean isSuperUser(UUID actor) {
    return jdbc.queryForObject(
            "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND r.role_key='super_user'",
            Integer.class,
            actor)
        > 0;
  }

  private void requireSuperUser(UUID actor) {
    Integer n =
        jdbc.queryForObject(
            "SELECT count(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? AND u.account_status='ACTIVE' AND r.role_key='super_user'",
            Integer.class,
            actor);
    if (n == null || n == 0) throw new com.oas.server.common.ForbiddenOperation();
  }

  private void audit(UUID actor, String action, String target, UUID id, String context) {
    audit(actor, action, target, id, context, null, List.of());
  }

  private void audit(
      UUID actor, String action, String target, UUID id, String context, List<UUID> extraUnits) {
    audit(actor, action, target, id, context, null, extraUnits);
  }

  private void audit(
      UUID actor,
      String action,
      String target,
      UUID id,
      String context,
      String reason,
      List<UUID> extraUnits) {
    UUID eventId = UUID.randomUUID();
    var affected = new java.util.LinkedHashMap<UUID, String>();
    addAffectedUnit(affected, actorUnit(actor));
    if (id != null && "organizational_unit".equals(target)) addAffectedUnit(affected, id);
    if (id != null && "user".equals(target)) addAffectedUnit(affected, userUnit(id));
    if (id != null && "user".equals(target))
      jdbc.query(
              "SELECT unit_id FROM hr_scope_units WHERE hr_user_id=?",
              (rs, n) -> rs.getObject(1, UUID.class),
              id)
          .forEach(unit -> addAffectedUnit(affected, unit));
    if (id != null && "role".equals(target))
      jdbc.query(
              "SELECT DISTINCT unit_id FROM users WHERE role_id=?",
              (rs, n) -> rs.getObject(1, UUID.class),
              id)
          .forEach(unit -> addAffectedUnit(affected, unit));
    extraUnits.forEach(unit -> addAffectedUnit(affected, unit));
    String snapshot =
        jdbc.queryForObject(
            "SELECT jsonb_build_object('username',u.username,'displayName',u.display_name,'roleKey',r.role_key,'roleName',r.display_name,'unitId',ou.id,'unitName',ou.name)::text FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units ou ON ou.id=u.unit_id WHERE u.id=?",
            String.class,
            actor);
    auditWriter.append(
        eventId,
        actor,
        false,
        action,
        target,
        id,
        reason,
        snapshot,
        context,
        affected.entrySet().stream()
            .map(entry -> new AuditWriter.Unit(entry.getKey(), entry.getValue()))
            .toList());
  }

  private UUID actorUnit(UUID actor) {
    return jdbc.queryForObject("SELECT unit_id FROM users WHERE id=?", UUID.class, actor);
  }

  private UUID userUnit(UUID user) {
    return jdbc.queryForObject("SELECT unit_id FROM users WHERE id=?", UUID.class, user);
  }

  private void addAffectedUnit(Map<UUID, String> affected, UUID unit) {
    if (unit == null) return;
    affected.putIfAbsent(
        unit,
        jdbc.queryForObject(
            "SELECT name FROM organizational_units WHERE id=?", String.class, unit));
  }

  private String userSelect() {
    return "SELECT u.id,u.username,u.display_name,u.account_status,r.id,r.role_key,r.display_name,ou.id,ou.name,u.must_change_password,u.version FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units ou ON ou.id=u.unit_id";
  }

  private User user(java.sql.ResultSet rs) throws java.sql.SQLException {
    return new User(
        rs.getObject(1, UUID.class),
        rs.getString(2),
        rs.getString(3),
        rs.getString(4),
        rs.getObject(5, UUID.class),
        rs.getString(6),
        rs.getString(7),
        rs.getObject(8, UUID.class),
        rs.getString(9),
        rs.getBoolean(10),
        rs.getLong(11));
  }

  public static class MissingIdentity extends RuntimeException {}

  public static class StaleUser extends RuntimeException {}
}
