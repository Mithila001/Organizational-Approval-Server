package com.oas.server.security;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.FoundationProperties;
import com.oas.server.workflow.WorkflowMembershipReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AuthenticationService {
  public record AccessToken(
      String accessToken, String tokenType, long expiresIn, boolean mustChangePassword) {}

  public record Profile(
      UUID id,
      String principalKind,
      String username,
      String displayName,
      String roleKey,
      String roleName,
      UUID unitId,
      String unitName,
      boolean mustChangePassword,
      String setupState,
      AdministrativeScope administrativeScope,
      java.util.List<String> capabilities,
      java.util.List<WorkflowMembershipReader.Membership> memberships) {}

  private record User(
      UUID id, String hash, int credentialVersion, boolean mustChange, String status) {}

  private record PasswordState(String hash, int credentialVersion) {}

  private record Rotation(AccessToken token, String refresh, boolean failed) {}

  private final JdbcTemplate jdbc;
  private final JwtEncoder encoder;
  private final FoundationProperties properties;
  private final Argon2PasswordEncoder passwords =
      Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
  private final SecureRandom random = new SecureRandom();
  private final TransactionTemplate transactions;
  private final com.oas.server.common.AuthorizationGuard guard;
  private final WorkflowMembershipReader memberships;
  private final AuditWriter auditWriter;
  private final String dummyPasswordHash;

  public AuthenticationService(
      JdbcTemplate jdbc,
      JwtEncoder encoder,
      FoundationProperties properties,
      WorkflowMembershipReader memberships,
      AuditWriter auditWriter,
      org.springframework.transaction.PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.encoder = encoder;
    this.properties = properties;
    this.memberships = memberships;
    this.auditWriter = auditWriter;
    this.transactions = new TransactionTemplate(manager);
    this.guard = new com.oas.server.common.AuthorizationGuard(jdbc);
    this.dummyPasswordHash = passwords.encode(UUID.randomUUID().toString());
  }

  public record LoginResult(AccessToken access, String refresh) {}

  public LoginResult login(String username, String password) {
    var found =
        jdbc.query(
            "SELECT id,password_hash,credential_version,must_change_password,account_status FROM users WHERE username=?",
            (rs, n) ->
                new User(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getInt(3),
                    rs.getBoolean(4),
                    rs.getString(5)),
            username.trim().toLowerCase(java.util.Locale.ROOT));
    String hash = found.isEmpty() ? dummyPasswordHash : found.getFirst().hash();
    boolean matches = passwords.matches(password, hash);
    if (found.isEmpty() || !matches || !"ACTIVE".equals(found.getFirst().status()))
      throw new AuthenticationFailure();
    return transactions.execute(
        status -> {
          guard.lock(false);
          var current =
              jdbc.query(
                  "SELECT id,password_hash,credential_version,must_change_password,account_status FROM users WHERE id=? AND id IN (SELECT id FROM live_accounts) FOR UPDATE",
                  (rs, n) ->
                      new User(
                          rs.getObject(1, UUID.class),
                          rs.getString(2),
                          rs.getInt(3),
                          rs.getBoolean(4),
                          rs.getString(5)),
                  found.getFirst().id());
          if (current.isEmpty()
              || !"ACTIVE".equals(current.getFirst().status())
              || !passwords.matches(password, current.getFirst().hash()))
            throw new AuthenticationFailure();
          var user = current.getFirst();
          if (user.mustChange()
              && jdbc.update(
                      """
              UPDATE users SET temporary_credential_used_at=now()
              WHERE id=? AND temporary_credential_used_at IS NULL
              """,
                      user.id())
                  != 1) throw new AuthenticationFailure();
          UUID session = UUID.randomUUID();
          Instant now = Instant.now();
          jdbc.update(
              "INSERT INTO refresh_sessions(id,user_id,absolute_expires_at,credential_version) VALUES (?,?,?,?)",
              session,
              user.id(),
              java.sql.Timestamp.from(now.plus(properties.jwt().refreshAbsolute())),
              user.credentialVersion());
          String refresh = newRefresh();
          insertRefresh(session, refresh, now);
          return new LoginResult(access(user), refresh);
        });
  }

  public LoginResult refresh(String raw) {
    if (raw == null || raw.isBlank()) throw new AuthenticationFailure();
    Rotation result =
        transactions.execute(
            status -> {
              guard.lock(false);
              String hash = hash(raw);
              var ids =
                  jdbc.query(
                      "SELECT session_id FROM refresh_tokens WHERE token_hash=?",
                      (rs, n) -> rs.getObject(1, UUID.class),
                      hash);
              if (ids.isEmpty()) return new Rotation(null, null, true);
              UUID sessionId = ids.getFirst();
              var sessions =
                  jdbc.query(
                      "SELECT user_id,absolute_expires_at,revoked_at,credential_version FROM refresh_sessions WHERE id=? FOR UPDATE",
                      (rs, n) ->
                          Map.of(
                              "user",
                              rs.getObject(1, UUID.class),
                              "version",
                              rs.getInt(4),
                              "expires",
                              rs.getTimestamp(2).toInstant(),
                              "revoked",
                              rs.getTimestamp(3) == null
                                  ? Instant.EPOCH
                                  : rs.getTimestamp(3).toInstant()),
                      sessionId);
              var tokens =
                  jdbc.query(
                      "SELECT id,expires_at,used_at FROM refresh_tokens WHERE token_hash=? FOR UPDATE",
                      (rs, n) ->
                          new Object[] {
                            rs.getObject(1, UUID.class),
                            rs.getTimestamp(2).toInstant(),
                            rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant()
                          },
                      hash);
              if (sessions.isEmpty() || tokens.isEmpty()) return new Rotation(null, null, true);
              var session = sessions.getFirst();
              var token = tokens.getFirst();
              Instant now = Instant.now();
              if (token[2] != null) {
                jdbc.update(
                    "UPDATE refresh_sessions SET revoked_at=?,revocation_reason='REPLAY' WHERE id=? AND revoked_at IS NULL",
                    java.sql.Timestamp.from(now),
                    sessionId);
                return new Rotation(null, null, true);
              }
              if (!Instant.EPOCH.equals(session.get("revoked"))
                  || now.isAfter((Instant) session.get("expires"))
                  || now.isAfter((Instant) token[1])) return new Rotation(null, null, true);
              jdbc.update(
                  "UPDATE refresh_tokens SET used_at=? WHERE id=?",
                  java.sql.Timestamp.from(now),
                  token[0]);
              var users =
                  jdbc.query(
                      "SELECT id,password_hash,credential_version,must_change_password,account_status FROM users WHERE id=? AND id IN (SELECT id FROM live_accounts)",
                      (rs, n) ->
                          new User(
                              rs.getObject(1, UUID.class),
                              rs.getString(2),
                              rs.getInt(3),
                              rs.getBoolean(4),
                              rs.getString(5)),
                      session.get("user"));
              if (users.isEmpty()
                  || users.getFirst().credentialVersion() != (int) session.get("version")) {
                jdbc.update(
                    "UPDATE refresh_sessions SET revoked_at=?,revocation_reason='ACCOUNT_UNAVAILABLE' WHERE id=?",
                    java.sql.Timestamp.from(now),
                    sessionId);
                return new Rotation(null, null, true);
              }
              String next = newRefresh();
              insertRefresh(sessionId, next, now);
              return new Rotation(access(users.getFirst()), next, false);
            });
    if (result == null || result.failed()) throw new AuthenticationFailure();
    return new LoginResult(result.token(), result.refresh());
  }

  @Transactional
  public void logout(String raw) {
    if (raw == null || raw.isBlank()) return;
    guard.lock(false);
    jdbc.update(
        "UPDATE refresh_sessions SET revoked_at=now(),revocation_reason='LOGOUT' WHERE id=(SELECT session_id FROM refresh_tokens WHERE token_hash=?) AND revoked_at IS NULL",
        hash(raw));
  }

  @Transactional
  public Profile profile(UUID userId) {
    guard.acquireForProfile();
    var rows =
        jdbc.query(
            "SELECT u.username,u.display_name,u.must_change_password,r.role_key,r.display_name,ou.id,ou.name,u.principal_kind FROM users u LEFT JOIN roles r ON r.id=u.role_id LEFT JOIN organizational_units ou ON ou.id=u.unit_id WHERE u.id=? AND u.id IN (SELECT id FROM live_accounts)",
            (rs, n) ->
                new Object[] {
                  rs.getString(1),
                  rs.getString(2),
                  rs.getBoolean(3),
                  rs.getString(4),
                  rs.getString(5),
                  rs.getObject(6, UUID.class),
                  rs.getString(7),
                  rs.getString(8)
                },
            userId);
    if (rows.isEmpty()) throw new AuthenticationFailure();
    var row = rows.getFirst();
    var authority = new AccountAuthorityReader(jdbc).read(userId);
    return new Profile(
        userId,
        (String) row[7],
        (String) row[0],
        (String) row[1],
        (String) row[3],
        (String) row[4],
        (UUID) row[5],
        (String) row[6],
        (boolean) row[2],
        java.util.Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT (SELECT setup_state FROM organization_settings WHERE id=1)", String.class),
            "Organization settings are unavailable"),
        authority.system() ? null : authority.scope(),
        authority.capabilities().stream().sorted().toList(),
        java.util.List.of());
  }

  public void changePassword(UUID userId, String current, String next) {
    if (next.length() < 12 || next.length() > 128)
      throw com.oas.server.common.ContractProblem.invalid(
          "newPassword", "The password must be 12 to 128 characters.");
    transactions.executeWithoutResult(
        status -> {
          guard.acquireForPasswordChange();
          memberships.lockCurrentWorkflows(userId);
          var users =
              jdbc.query(
                  "SELECT password_hash,credential_version FROM users WHERE id=? AND id IN (SELECT id FROM live_accounts) FOR UPDATE",
                  (rs, n) -> new PasswordState(rs.getString(1), rs.getInt(2)),
                  userId);
          if (users.isEmpty() || !passwords.matches(current, users.getFirst().hash()))
            throw new AuthenticationFailure();
          jdbc.update(
              "UPDATE users SET password_hash=?,must_change_password=false,temporary_credential_used_at=NULL,credential_version=credential_version+1,updated_at=now(),version=version+1 WHERE id=?",
              passwords.encode(next),
              userId);
          jdbc.update(
              "UPDATE refresh_sessions SET revoked_at=now(),revocation_reason='PASSWORD_CHANGED' WHERE user_id=? AND revoked_at IS NULL",
              userId);
          String snapshot = auditWriter.actorSnapshot(userId);
          var units =
              jdbc.query(
                  "SELECT o.id,o.name FROM users u JOIN organizational_units o ON o.id=u.unit_id WHERE u.id=?",
                  (rs, n) -> new AuditWriter.Unit(rs.getObject(1, UUID.class), rs.getString(2)),
                  userId);
          auditWriter.append(
              UUID.randomUUID(),
              userId,
              false,
              "auth.password_change",
              "user",
              userId,
              null,
              snapshot,
              jsonVersions(users.getFirst().credentialVersion()),
              units);
        });
  }

  private AccessToken access(User user) {
    Instant now = Instant.now(), end = now.plus(properties.jwt().accessLifetime());
    var claims =
        JwtClaimsSet.builder()
            .issuer(properties.jwt().issuer())
            .audience(java.util.List.of(properties.jwt().audience()))
            .subject(user.id().toString())
            .issuedAt(now)
            .expiresAt(end)
            .id(UUID.randomUUID().toString())
            .claim("credential_version", user.credentialVersion())
            .build();
    String jwt =
        encoder
            .encode(
                JwtEncoderParameters.from(
                    org.springframework.security.oauth2.jwt.JwsHeader.with(SignatureAlgorithm.RS256)
                        .build(),
                    claims))
            .getTokenValue();
    return new AccessToken(
        jwt, "Bearer", properties.jwt().accessLifetime().toSeconds(), user.mustChange());
  }

  private void insertRefresh(UUID session, String raw, Instant now) {
    jdbc.update(
        "INSERT INTO refresh_tokens(id,session_id,token_hash,expires_at) VALUES (?,?,?,?)",
        UUID.randomUUID(),
        session,
        hash(raw),
        java.sql.Timestamp.from(now.plus(properties.jwt().refreshIdle())));
  }

  private String newRefresh() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private static String hash(String input) {
    try {
      return java.util.HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static String jsonVersions(int before) {
    return "{\"beforeCredentialVersion\":"
        + before
        + ",\"afterCredentialVersion\":"
        + (before + 1)
        + "}";
  }

  public static class AuthenticationFailure extends RuntimeException {}
}
