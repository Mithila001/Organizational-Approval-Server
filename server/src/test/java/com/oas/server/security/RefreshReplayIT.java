package com.oas.server.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import com.oas.server.audit.AuditWriter;
import com.oas.server.common.FoundationProperties;
import com.oas.server.workflow.WorkflowMembershipReader;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class RefreshReplayIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");

  @Test
  void replayRevokesTheFamilyAndCommitsBeforeFailure() throws Exception {
    var dataSource =
        new DriverManagerDataSource(
            DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    Flyway.configure().dataSource(dataSource).load().migrate();
    var jdbc = new JdbcTemplate(dataSource);
    UUID unit = UUID.randomUUID();
    UUID role = UUID.randomUUID();
    UUID user = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organizational_units(id,name,is_hr) VALUES (?,? ,false)", unit, "Unit");
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,?,?)", role, "CLERK", "Clerk");
    jdbc.update(
        "INSERT INTO users(id,username,display_name,unit_id,role_id,password_hash,account_status,must_change_password) VALUES (?,?,?,?,?,?,'ACTIVE',false)",
        user,
        "clerk",
        "Clerk",
        unit,
        role,
        Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode("test-password-123"));

    var pairGenerator = KeyPairGenerator.getInstance("RSA");
    pairGenerator.initialize(2048);
    var pair = pairGenerator.generateKeyPair();
    var key =
        new RSAKey.Builder((RSAPublicKey) pair.getPublic())
            .privateKey((RSAPrivateKey) pair.getPrivate())
            .keyID("test")
            .build();
    var encoder = new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(key)));
    var properties =
        new FoundationProperties(
            new FoundationProperties.Scanner(
                false, "127.0.0.1", 3310, Duration.ofSeconds(1), Duration.ofSeconds(20)),
            new FoundationProperties.Storage(Path.of("."), 1),
            new FoundationProperties.Limits(1, 1, 1, 1),
            new FoundationProperties.Jwt(
                true,
                "test-issuer",
                "test-audience",
                null,
                null,
                Duration.ofMinutes(10),
                Duration.ofDays(7),
                Duration.ofDays(30)),
            List.of());
    var service =
        new AuthenticationService(
            jdbc,
            encoder,
            properties,
            new WorkflowMembershipReader(jdbc),
            new AuditWriter(jdbc),
            new DataSourceTransactionManager(dataSource));

    assertThrows(
        AuthenticationService.AuthenticationFailure.class,
        () -> service.login("clerk", "test-password-123"));
    jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");

    var stale = service.login("clerk", "test-password-123");
    jdbc.update("UPDATE users SET credential_version=credential_version+1 WHERE id=?", user);
    assertThrows(
        AuthenticationService.AuthenticationFailure.class, () -> service.refresh(stale.refresh()));

    var unavailable = service.login("clerk", "test-password-123");
    jdbc.update("UPDATE roles SET active=false WHERE id=?", role);
    assertThrows(
        AuthenticationService.AuthenticationFailure.class,
        () -> service.refresh(unavailable.refresh()));
    jdbc.update("UPDATE roles SET active=true WHERE id=?", role);

    jdbc.update("UPDATE users SET must_change_password=true WHERE id=?", user);
    var temporary = service.login("clerk", "test-password-123");
    assertThrows(
        AuthenticationService.AuthenticationFailure.class,
        () -> service.login("clerk", "test-password-123"));
    service.refresh(temporary.refresh());
    service.changePassword(user, "test-password-123", "replacement-password-123");

    var first = service.login("clerk", "replacement-password-123");
    service.refresh(first.refresh());
    assertThrows(
        AuthenticationService.AuthenticationFailure.class, () -> service.refresh(first.refresh()));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM refresh_sessions WHERE user_id=? AND revocation_reason='REPLAY'",
            Integer.class,
            user));
  }
}
