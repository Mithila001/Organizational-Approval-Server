package com.oas.server.user;

import com.oas.server.audit.AuditWriter;
import java.util.List;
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
@org.springframework.core.annotation.Order(100)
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
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM users WHERE principal_kind='SUPER_USER')",
            Boolean.class))) return;
    String username = required("OAS_BOOTSTRAP_USERNAME");
    String displayName = required("OAS_BOOTSTRAP_DISPLAY_NAME").trim();
    String password = required("OAS_BOOTSTRAP_PASSWORD");
    if (password.length() < 12 || password.length() > 128)
      throw new IllegalStateException("Bootstrap password must have 12 to 128 characters");
    createInitialIdentity(username, displayName, password);
  }

  void createInitialIdentity(String username, String displayName, String password) {
    tx.executeWithoutResult(
        status -> {
          new com.oas.server.common.AuthorizationGuard(jdbc).lock(true);
          if (Boolean.TRUE.equals(
              jdbc.queryForObject(
                  "SELECT EXISTS (SELECT 1 FROM users WHERE principal_kind='SUPER_USER')",
                  Boolean.class))) return;
          String canonicalUsername = UsernameRules.canonical(username);
          UUID id = UUID.randomUUID();
          jdbc.update(
              """
          INSERT INTO users(id,username,display_name,password_hash,account_status,
            must_change_password,principal_kind)
          VALUES(?,?,?,?,'ACTIVE',true,'SUPER_USER')
          """,
              id,
              canonicalUsername,
              displayName,
              passwords.encode(password));
          auditWriter.append(
              UUID.randomUUID(),
              null,
              true,
              "identity.bootstrap",
              "user",
              id,
              null,
              "{}",
              "{}",
              List.of());
        });
  }

  private String required(String key) {
    String value = env.getProperty(key);
    if (value == null || value.isBlank())
      throw new IllegalStateException(key + " is required when bootstrap is enabled");
    return value;
  }
}
