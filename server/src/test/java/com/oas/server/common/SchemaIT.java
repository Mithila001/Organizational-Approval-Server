package com.oas.server.common;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class SchemaIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");

  @Test
  void baselineMigratesAndRejectsSecondHrUnit() throws Exception {
    Flyway.configure()
        .dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
        .target("1")
        .load()
        .migrate();
    Flyway.configure()
        .dataSource(DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword())
        .load()
        .migrate();
    try (var connection =
            DriverManager.getConnection(
                DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
        var statement = connection.createStatement()) {
      try (var rows =
          statement.executeQuery(
              "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_name <> 'flyway_schema_history'")) {
        assertTrue(rows.next());
        assertEquals(32, rows.getInt(1));
      }
      statement.execute(
          "INSERT INTO organizational_units(id,name,is_hr) VALUES ('00000000-0000-0000-0000-000000000001','HR',true)");
      assertThrows(
          SQLException.class,
          () ->
              statement.execute(
                  "INSERT INTO organizational_units(id,name,is_hr) VALUES ('00000000-0000-0000-0000-000000000002','Other',true)"));
    }
  }
}
