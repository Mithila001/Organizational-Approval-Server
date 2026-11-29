package com.oas.server.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.workflow.WorkflowMembershipReader;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class IdentityAdministrationIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");

  @Test
  void bootstrapLastSuperUserAndScopedHrAuthorityAreProtected() {
    var dataSource =
        new DriverManagerDataSource(
            DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    Flyway.configure().dataSource(dataSource).load().migrate();
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    PlatformTransactionManager manager = new DataSourceTransactionManager(dataSource);
    AuditWriter audit = new AuditWriter(jdbc);
    var environment =
        new MockEnvironment()
            .withProperty("OAS_BOOTSTRAP_ENABLED", "true")
            .withProperty("OAS_BOOTSTRAP_USERNAME", "root")
            .withProperty("OAS_BOOTSTRAP_DISPLAY_NAME", "Root Operator")
            .withProperty("OAS_BOOTSTRAP_PASSWORD", "initial-password-123")
            .withProperty("OAS_BOOTSTRAP_HR_UNIT", "Human Resources")
            .withProperty("OAS_BOOTSTRAP_SU_UNIT", "Executive");
    var bootstrap = new IdentityBootstrap(environment, jdbc, audit, manager);
    bootstrap.run(new DefaultApplicationArguments(new String[0]));
    String initialHash =
        jdbc.queryForObject("SELECT password_hash FROM users WHERE username='root'", String.class);
    assertThrows(
        IllegalStateException.class,
        () -> bootstrap.run(new DefaultApplicationArguments(new String[0])));
    assertEquals(
        initialHash,
        jdbc.queryForObject("SELECT password_hash FROM users WHERE username='root'", String.class));

    UUID superUser = jdbc.queryForObject("SELECT id FROM users WHERE username='root'", UUID.class);
    UUID hrUnit =
        jdbc.queryForObject("SELECT id FROM organizational_units WHERE is_hr", UUID.class);
    UUID finance = UUID.randomUUID();
    UUID legal = UUID.randomUUID();
    UUID staffRole = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organizational_units(id,name) VALUES (?,?),(?,?)",
        finance,
        "Finance",
        legal,
        "Legal");
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,?,?)", staffRole, "STAFF", "Staff");
    UUID hr = UUID.randomUUID();
    UUID inScope = UUID.randomUUID();
    UUID outOfScope = UUID.randomUUID();
    var encoded = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode("unused-password");
    insertUser(jdbc, hr, "hr.user", "HR User", hrUnit, staffRole, encoded);
    insertUser(jdbc, inScope, "inside", "Inside", finance, staffRole, encoded);
    insertUser(jdbc, outOfScope, "outside", "Outside", legal, staffRole, encoded);
    UUID manage =
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE permission_key='user.manage'", UUID.class);
    UUID protectedGrant =
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE permission_key='user.transfer'", UUID.class);
    jdbc.update("INSERT INTO role_grants(role_id,permission_id) VALUES (?,?)", staffRole, manage);
    jdbc.update("INSERT INTO hr_scopes(hr_user_id,scope_kind) VALUES (?,'SELECTED_UNITS')", hr);
    jdbc.update("INSERT INTO hr_scope_units(hr_user_id,unit_id) VALUES (?,?)", hr, finance);

    var service =
        new IdentityAdminService(
            jdbc, new AuthorizationGuard(jdbc), new WorkflowMembershipReader(jdbc), audit, manager);
    assertEquals(inScope, service.byId(hr, inScope).id());
    assertThrows(SecurityException.class, () -> service.byId(hr, outOfScope));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.setIndividualPermissions(hr, inScope, List.of(protectedGrant)));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.setEnabled(superUser, superUser, 0, false, "last active account"));
    assertEquals(
        "ACTIVE",
        jdbc.queryForObject(
            "SELECT account_status FROM users WHERE id=?", String.class, superUser));
  }

  private static void insertUser(
      JdbcTemplate jdbc,
      UUID id,
      String username,
      String displayName,
      UUID unit,
      UUID role,
      String passwordHash) {
    jdbc.update(
        "INSERT INTO users(id,username,display_name,unit_id,role_id,password_hash,account_status,must_change_password) VALUES (?,?,?,?,?,?,'ACTIVE',false)",
        id,
        username,
        displayName,
        unit,
        role,
        passwordHash);
  }
}
