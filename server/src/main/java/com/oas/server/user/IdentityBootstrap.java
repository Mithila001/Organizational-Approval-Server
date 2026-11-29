package com.oas.server.user;

import com.oas.server.audit.AuditWriter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class IdentityBootstrap implements ApplicationRunner {
  private final Environment env;
  private final JdbcTemplate jdbc;
  private final TransactionTemplate tx;
  private final AuditWriter auditWriter;
  private final Argon2PasswordEncoder passwords =
      Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

  public IdentityBootstrap(
      Environment env,
      JdbcTemplate jdbc,
      AuditWriter auditWriter,
      PlatformTransactionManager manager) {
    this.env = env;
    this.jdbc = jdbc;
    this.auditWriter = auditWriter;
    this.tx = new TransactionTemplate(manager);
  }

  @Override
  public void run(ApplicationArguments args) {
    if (!Boolean.parseBoolean(env.getProperty("OAS_BOOTSTRAP_ENABLED", "false"))) return;
    String username = required("OAS_BOOTSTRAP_USERNAME").trim().toLowerCase(Locale.ROOT);
    String displayName = required("OAS_BOOTSTRAP_DISPLAY_NAME").trim();
    String password = required("OAS_BOOTSTRAP_PASSWORD");
    if (password.length() < 12 || password.length() > 128)
      throw new IllegalStateException("Bootstrap password must have 12 to 128 characters");
    String hrName = env.getProperty("OAS_BOOTSTRAP_HR_UNIT", "Human Resources").trim();
    String suUnitName = env.getProperty("OAS_BOOTSTRAP_SU_UNIT", "Executive").trim();
    createInitialIdentity(username, displayName, password, hrName, suUnitName);
  }

  void createInitialIdentity(
      String username, String displayName, String password, String hrName, String suUnitName) {
    tx.executeWithoutResult(
        status -> {
          new com.oas.server.common.AuthorizationGuard(jdbc).lock(true);
          if (jdbc.queryForObject("SELECT count(*) FROM users", Integer.class) != 0)
            throw new IllegalStateException("Bootstrap refused: users already exist");
          UUID hr = unit(hrName, true);
          UUID suUnit = unit(suUnitName, false);
          UUID role = UUID.randomUUID();
          jdbc.update(
              "INSERT INTO roles(id,role_key,display_name) VALUES(?,?,?)",
              role,
              "SUPER_USER",
              "Super User");
          jdbc.update(
              "INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password) VALUES(?,?,?,?,?,?,'ACTIVE',true)",
              UUID.randomUUID(),
              role,
              suUnit,
              username,
              displayName,
              passwords.encode(password));
          auditWriter.append(
              UUID.randomUUID(),
              null,
              true,
              "identity.bootstrap",
              "SYSTEM",
              null,
              null,
              "{}",
              "{\"hrUnitId\":\"" + hr + "\",\"superUserUnitId\":\"" + suUnit + "\"}",
              List.of(new AuditWriter.Unit(hr, hrName), new AuditWriter.Unit(suUnit, suUnitName)));
        });
  }

  private UUID unit(String name, boolean isHr) {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO organizational_units(id,name,is_hr) VALUES (?,?,?)", id, name, isHr);
    return id;
  }

  private String required(String key) {
    String value = env.getProperty(key);
    if (value == null || value.isBlank())
      throw new IllegalStateException(key + " is required when bootstrap is enabled");
    return value;
  }
}
