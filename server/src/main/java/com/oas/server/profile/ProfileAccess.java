package com.oas.server.profile;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AuthorizationPolicy;
import com.oas.server.user.IdentityAdminService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** All private profile and photograph routes use the same live, scoped authorization. */
@Component
public class ProfileAccess {
  record Target(
      UUID id,
      UUID role,
      UUID unit,
      String displayName,
      long version,
      boolean self,
      boolean editable) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader accounts;
  private final AuditWriter audit;

  public ProfileAccess(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AccountAuthorityReader accounts,
      AuditWriter audit) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.accounts = accounts;
    this.audit = audit;
  }

  Target authorize(UUID actorId, int credentials, UUID targetId, boolean write) {
    guard.acquire(false);
    var actor = accounts.read(actorId);
    if (!actor.available()
        || actor.mustChangePassword()
        || actor.credentialVersion() != credentials)
      throw new com.oas.server.common.ForbiddenOperation("Inactive actor");
    if (!"ACTIVE"
        .equals(
            java.util.Objects.requireNonNull(
                jdbc.queryForObject(
                    "SELECT (SELECT setup_state FROM organization_settings WHERE id=1)",
                    String.class),
                "Organization settings are unavailable")))
      throw ProfileFieldService.problem("SETUP_INCOMPLETE", "Organization setup is incomplete.");
    boolean self = actorId.equals(targetId) && !actor.system();
    String operation = write ? "user.profile_edit" : "user.read";
    if (!self && !actor.system()) AuthorizationPolicy.requireCapability(actor, operation);
    var target =
        jdbc
            .query(
                """
        SELECT id,role_id,unit_id,display_name,version FROM users
        WHERE id=? AND principal_kind='ORDINARY'
        """
                    + (write ? " FOR UPDATE" : " FOR SHARE"),
                (rs, n) ->
                    new Target(
                        rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class),
                        rs.getString(4),
                        rs.getLong(5),
                        self,
                        false),
                targetId)
            .stream()
            .findFirst()
            .orElseThrow(IdentityAdminService.MissingIdentity::new);
    if (!self && !AuthorizationPolicy.permitsTarget(actor, operation, target.role(), target.unit()))
      throw new IdentityAdminService.MissingIdentity();
    boolean editable =
        self
            || actor.system()
            || (actor.capabilities().contains("user.profile_edit")
                && AuthorizationPolicy.permitsTarget(
                    actor, "user.profile_edit", target.role(), target.unit()));
    return new Target(
        target.id(),
        target.role(),
        target.unit(),
        target.displayName(),
        target.version(),
        self,
        editable);
  }

  void creation(UUID actorId, int credentials, UUID role, UUID unit) {
    guard.acquire(false);
    var actor = accounts.read(actorId);
    if (!actor.available()
        || actor.mustChangePassword()
        || actor.credentialVersion() != credentials)
      throw new com.oas.server.common.ForbiddenOperation("Inactive actor");
    if (!"ACTIVE"
        .equals(
            java.util.Objects.requireNonNull(
                jdbc.queryForObject(
                    "SELECT (SELECT setup_state FROM organization_settings WHERE id=1)",
                    String.class),
                "Organization settings are unavailable")))
      throw ProfileFieldService.problem("SETUP_INCOMPLETE", "Organization setup is incomplete.");
    if (!actor.system()) AuthorizationPolicy.requireCapability(actor, "user.create");
    if (!AuthorizationPolicy.permitsTarget(actor, "user.create.destination", role, unit)
        || !Boolean.TRUE.equals(
            jdbc.queryForObject(
                """
            SELECT EXISTS(SELECT 1 FROM roles r,organizational_units o
            WHERE r.id=? AND o.id=? AND r.active AND r.role_key<>'SUPER_USER' AND o.active)
            """,
                Boolean.class,
                role,
                unit))) throw new IdentityAdminService.MissingIdentity();
  }

  void version(Target target, long expected) {
    if (expected < 0 || target.version() != expected)
      throw ProfileFieldService.problem("STALE_VERSION", "The account profile changed.");
  }

  void changed(UUID actor, Target target, Map<String, Object> metadata) {
    jdbc.update("UPDATE users SET version=version+1,updated_at=now() WHERE id=?", target.id());
    String unitName =
        jdbc.queryForObject(
            "SELECT name FROM organizational_units WHERE id=?", String.class, target.unit());
    audit.append(
        UUID.randomUUID(),
        actor,
        false,
        "user.profile_edit",
        "user",
        target.id(),
        null,
        audit.actorSnapshot(actor),
        ProfileFieldService.JSON.writeValueAsString(metadata),
        List.of(new AuditWriter.Unit(target.unit(), unitName)));
  }
}
