package com.oas.server.security;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class AccountAuthorityReader {
  private record Account(
      UUID role,
      UUID unit,
      EffectiveAuthority.PrincipalKind kind,
      String status,
      boolean roleActive,
      boolean unitActive,
      boolean available,
      int credential,
      boolean mustChange,
      AdministrativeScope.UnitMode unitMode,
      AdministrativeScope.WorkflowMode workflowMode) {}

  private final JdbcTemplate jdbc;

  public AccountAuthorityReader(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public EffectiveAuthority read(UUID id) {
    var account =
        jdbc.queryForObject(
            """
        SELECT u.role_id,u.unit_id,u.principal_kind,u.account_status,r.active,o.active,
          l.id IS NOT NULL,u.credential_version,u.must_change_password,
          COALESCE(us.mode,'OWN_UNIT'),COALESCE(ws.mode,'SELECTED_WORKFLOWS')
        FROM users u LEFT JOIN roles r ON r.id=u.role_id
          LEFT JOIN organizational_units o ON o.id=u.unit_id
          LEFT JOIN live_accounts l ON l.id=u.id
          LEFT JOIN user_unit_scopes us ON us.user_id=u.id
          LEFT JOIN user_workflow_scopes ws ON ws.user_id=u.id
        WHERE u.id=?
        """,
            (rs, n) ->
                new Account(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    EffectiveAuthority.PrincipalKind.valueOf(rs.getString(3)),
                    rs.getString(4),
                    rs.getBoolean(5),
                    rs.getBoolean(6),
                    rs.getBoolean(7),
                    rs.getInt(8),
                    rs.getBoolean(9),
                    AdministrativeScope.UnitMode.valueOf(rs.getString(10)),
                    AdministrativeScope.WorkflowMode.valueOf(rs.getString(11))),
            id);
    var keys =
        jdbc.queryForList(
            """
        SELECT permission_key FROM effective_capabilities WHERE user_id=?
        """,
            String.class,
            id);
    var inherited =
        jdbc.queryForList(
            """
        SELECT p.permission_key FROM role_grants g JOIN permissions p ON p.id=g.permission_id
        WHERE g.role_id=? AND p.ordinary_capability
        """,
            String.class,
            account.role());
    var targets =
        jdbc.query(
            """
        SELECT operation_key,target_role_id FROM role_operation_targets WHERE role_id=?
        UNION SELECT operation_key,target_role_id FROM user_operation_target_overrides
          WHERE user_id=? AND effect='ALLOW'
        EXCEPT SELECT operation_key,target_role_id FROM user_operation_target_overrides
          WHERE user_id=? AND effect='DENY'
        """,
            (rs, n) -> new EffectiveAuthority.Target(rs.getString(1), rs.getObject(2, UUID.class)),
            account.role(),
            id,
            id);
    var delegated =
        jdbc.queryForList(
            """
        SELECT p.permission_key FROM permissions p JOIN (
          SELECT permission_id FROM role_delegable_permissions WHERE role_id=?
          UNION SELECT permission_id FROM user_delegable_permission_overrides
            WHERE user_id=? AND effect='ALLOW'
          EXCEPT SELECT permission_id FROM user_delegable_permission_overrides
            WHERE user_id=? AND effect='DENY'
        ) d ON d.permission_id=p.id WHERE p.ordinary_capability AND p.permission_key LIKE 'letter.%'
        """,
            String.class, account.role(), id, id);
    var scope =
        new AdministrativeScope(
            account.unitMode(),
            ids("SELECT unit_id FROM user_unit_scope_units WHERE user_id=?", id),
            account.workflowMode(),
            ids("SELECT workflow_id FROM user_workflow_scope_items WHERE user_id=?", id));
    return new EffectiveAuthority(
        id,
        account.kind(),
        account.role(),
        account.unit(),
        account.status(),
        account.roleActive(),
        account.unitActive(),
        account.available(),
        account.credential(),
        account.mustChange(),
        Set.copyOf(keys),
        Set.copyOf(inherited),
        Set.copyOf(targets),
        Set.copyOf(delegated),
        scope);
  }

  private Set<UUID> ids(String sql, UUID id) {
    return new HashSet<>(jdbc.queryForList(sql, UUID.class, id));
  }
}
