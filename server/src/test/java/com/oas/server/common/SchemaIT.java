package com.oas.server.common;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class SchemaIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");

  @Test
  void v12RejectsInvalidRoleKeysWithoutChangingTheLegacyValue() {
    var source =
        new DriverManagerDataSource(
            DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    String schema = "invalid_role_" + UUID.randomUUID().toString().replace("-", "");
    Flyway.configure()
        .dataSource(source)
        .schemas(schema)
        .defaultSchema(schema)
        .target("11")
        .load()
        .migrate();
    var jdbc = new JdbcTemplate(source);
    var role = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO " + schema + ".roles(id,role_key,display_name) VALUES (?,?,'Invalid')",
        role,
        "bad-key");

    assertThrows(
        org.flywaydb.core.api.FlywayException.class,
        () ->
            Flyway.configure()
                .dataSource(source)
                .schemas(schema)
                .defaultSchema(schema)
                .load()
                .migrate());
    assertEquals(
        "bad-key",
        jdbc.queryForObject(
            "SELECT role_key FROM " + schema + ".roles WHERE id=?", String.class, role));
  }

  @Test
  void v12RejectsCaseFoldCollisionsWithoutMergingRoleIds() {
    var source =
        new DriverManagerDataSource(
            DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    String schema = "role_collision_" + UUID.randomUUID().toString().replace("-", "");
    Flyway.configure()
        .dataSource(source)
        .schemas(schema)
        .defaultSchema(schema)
        .target("11")
        .load()
        .migrate();
    var jdbc = new JdbcTemplate(source);
    var lowerId = UUID.randomUUID();
    var upperId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO " + schema + ".roles(id,role_key,display_name) VALUES (?,?,'Lower')",
        lowerId,
        "super_user");
    jdbc.update(
        "INSERT INTO " + schema + ".roles(id,role_key,display_name) VALUES (?,?,'Upper')",
        upperId,
        "SUPER_USER");
    jdbc.update(
        "INSERT INTO "
            + schema
            + ".role_grants SELECT ?,id FROM "
            + schema
            + ".permissions WHERE permission_key='letter.read'",
        lowerId);
    jdbc.update(
        "INSERT INTO "
            + schema
            + ".role_grants SELECT ?,id FROM "
            + schema
            + ".permissions WHERE permission_key='letter.read'",
        upperId);

    assertThrows(
        org.flywaydb.core.api.FlywayException.class,
        () ->
            Flyway.configure()
                .dataSource(source)
                .schemas(schema)
                .defaultSchema(schema)
                .load()
                .migrate());
    assertEquals(
        "super_user",
        jdbc.queryForObject(
            "SELECT role_key FROM " + schema + ".roles WHERE id=?", String.class, lowerId));
    assertEquals(
        "SUPER_USER",
        jdbc.queryForObject(
            "SELECT role_key FROM " + schema + ".roles WHERE id=?", String.class, upperId));
    assertEquals(
        2, jdbc.queryForObject("SELECT count(*) FROM " + schema + ".roles", Integer.class));
    assertEquals(
        2, jdbc.queryForObject("SELECT count(*) FROM " + schema + ".role_grants", Integer.class));
  }

  @Test
  void upgradesV3WithoutChangingLegacyCredentialsOrMigrationChecksums() {
    var source =
        new DriverManagerDataSource(
            DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    Flyway.configure().dataSource(source).target("3").load().migrate();
    var jdbc = new JdbcTemplate(source);
    var checksums =
        jdbc.queryForList(
            "SELECT checksum FROM flyway_schema_history WHERE version IN ('1','2','3') ORDER BY version",
            Integer.class);
    var role = UUID.randomUUID();
    var unit = UUID.randomUUID();
    var actor = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,'SUPER_USER','Legacy')", role);
    jdbc.update(
        "INSERT INTO role_grants SELECT ?,id FROM permissions WHERE permission_key='letter.create'",
        role);
    jdbc.update(
        "INSERT INTO organizational_units(id,name,is_hr) VALUES (?,'Legacy HR',true)", unit);
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,
          account_status,must_change_password,credential_version)
        VALUES (?,?,?,'legacy','Legacy','old-hash','ACTIVE',false,7)
        """,
        actor,
        role,
        unit);
    var audit = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO audit_events(id,actor_user_id,action_key,target_kind,actor_snapshot,context)
        VALUES (?,?,'legacy.event','user','{}'::jsonb,'{}'::jsonb)
        """,
        audit,
        actor);
    jdbc.update(
        "INSERT INTO individual_grants SELECT ?,id FROM permissions WHERE permission_key='letter.create'",
        actor);
    jdbc.update("INSERT INTO hr_scopes VALUES (?,'ALL_UNITS')", actor);
    var workflow = UUID.randomUUID();
    var legacyVersion = UUID.randomUUID();
    jdbc.update("INSERT INTO workflows(id,name,mode) VALUES (?,'Legacy','OPEN')", workflow);
    jdbc.update(
        "INSERT INTO workflow_versions(id,workflow_id,version_number) VALUES (?,?,1)",
        legacyVersion,
        workflow);
    var flyway = Flyway.configure().dataSource(source).load();
    flyway.migrate();
    assertEquals(
        "super_user",
        jdbc.queryForObject("SELECT role_key FROM roles WHERE id=?", String.class, role));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM role_grants WHERE role_id=?", Integer.class, role));
    flyway.validate();
    assertEquals(
        "LEGACY",
        jdbc.queryForObject(
            "SELECT definition_format FROM workflow_versions WHERE id=?",
            String.class,
            legacyVersion));
    assertNull(
        jdbc.queryForObject(
            "SELECT current_version_id FROM workflows WHERE id=?", UUID.class, workflow));
    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            jdbc.update(
                "UPDATE workflows SET current_version_id=? WHERE id=?", legacyVersion, workflow));
    for (int version = 2; version <= 3; version++) {
      jdbc.update(
          """
          INSERT INTO workflow_versions(id,workflow_id,version_number,activated_at,definition_format,lifecycle)
          VALUES (gen_random_uuid(),?,?,NULL,'DAG','DRAFT')
          """,
          workflow,
          version);
    }
    assertEquals(
        checksums,
        jdbc.queryForList(
            """
        SELECT checksum FROM flyway_schema_history WHERE version IN ('1','2','3') ORDER BY version
        """,
            Integer.class));
    assertEquals(
        "INITIALIZING",
        jdbc.queryForObject("SELECT setup_state FROM organization_settings", String.class));
    assertEquals(
        "old-hash",
        jdbc.queryForObject(
            """
        SELECT password_hash FROM users WHERE id=? AND principal_kind='SUPER_USER'
          AND role_id IS NULL AND unit_id IS NULL AND credential_version=7
        """,
            String.class,
            actor));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM organizational_units WHERE is_hr", Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            """
        SELECT count(*) FROM permissions WHERE ordinary_capability AND permission_key LIKE 'system.%'
        """,
            Integer.class));
    assertEquals(
        actor,
        jdbc.queryForObject(
            "SELECT actor_user_id FROM audit_events WHERE id=?", UUID.class, audit));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM individual_grants WHERE user_id=?", Integer.class, actor));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM hr_scopes WHERE hr_user_id=?", Integer.class, actor));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM effective_capabilities WHERE user_id=?", Integer.class, actor));
    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            jdbc.update(
                """
        INSERT INTO users(id,username,display_name,password_hash,account_status,
          must_change_password,principal_kind)
        VALUES (gen_random_uuid(),'second','Second','unused','ACTIVE',true,'SUPER_USER')
        """));
    assertThrows(
        DataIntegrityViolationException.class,
        () -> jdbc.update("UPDATE users SET unit_id=? WHERE id=?", unit, actor));
  }
}
