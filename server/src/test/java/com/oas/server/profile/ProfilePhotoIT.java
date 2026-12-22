package com.oas.server.profile;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.FoundationHealth;
import com.oas.server.common.FoundationProperties;
import com.oas.server.common.ScannerConnection;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.media.MediaStaging;
import com.oas.server.security.AccountAuthorityReader;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class ProfilePhotoIT {
  @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18.4");

  @Test
  void replacementIsPrivateAtomicScannedAndReferenceAware(@TempDir Path root) throws Exception {
    var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    var jdbc = new JdbcTemplate(source);
    var manager = new DataSourceTransactionManager(source);
    var tx = new TransactionTemplate(manager);
    var scanner = mock(ScannerConnection.class);
    when(scanner.enabled()).thenReturn(true);
    when(scanner.scan(any()))
        .thenReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.CLEAN, null));
    var properties =
        new FoundationProperties(
            new FoundationProperties.Scanner(
                true, "127.0.0.1", 3310, Duration.ofSeconds(1), Duration.ofSeconds(1)),
            new FoundationProperties.Storage(root, 1),
            new FoundationProperties.Limits(1024, 4096, 10, 65536),
            null,
            List.of());
    var environment = new MockEnvironment();
    environment.setActiveProfiles("dev");
    new FoundationHealth(source, environment, properties, scanner);
    var files = new MediaFiles(jdbc, manager, properties, 86400, 3600);
    var access =
        new ProfileAccess(
            jdbc,
            new AuthorizationGuard(jdbc),
            new AccountAuthorityReader(jdbc),
            new AuditWriter(jdbc));
    var photos =
        new ProfilePhotoService(
            jdbc, access, files, new MediaStaging(files, properties, scanner, manager), manager);
    UUID user = UUID.randomUUID(),
        stranger = UUID.randomUUID(),
        role = UUID.randomUUID(),
        unit = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES(?,'employee','Employee')", role);
    jdbc.update("INSERT INTO organizational_units(id,name) VALUES(?,'Office')", unit);
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
        VALUES(?,?,?,'employee','Employee','unused','ACTIVE',false),(?,?,?,'stranger','Stranger','unused','ACTIVE',false)
        """,
        user,
        role,
        unit,
        stranger,
        role,
        unit);
    jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");
    var bytes = png();
    assertEquals(1, photos.replace(user, 0, user, 0, () -> part(bytes)).version());
    UUID first = current(jdbc, user);
    assertFalse(files.uploadsInProgress());
    try (var download = tx.execute(s -> photos.open(user, 0, user))) {
      assertArrayEquals(bytes, download.input().readAllBytes());
    }
    assertThrows(SecurityException.class, () -> tx.execute(s -> photos.open(stranger, 0, user)));
    assertThrows(
        MediaProblem.class,
        () -> tx.execute(s -> files.lockStaged(user, UUID.randomUUID(), first)));
    assertTrue(
        tx.execute(
                s -> files.lockForAssociation(user, UUID.randomUUID(), List.of(), List.of(first)))
            .isEmpty());
    assertEquals(
        "STALE_VERSION",
        assertThrows(
                ContractProblem.class, () -> photos.replace(user, 0, user, 0, () -> part(bytes)))
            .code());
    assertEquals(
        "UNSUPPORTED_MEDIA_TYPE",
        assertThrows(
                MediaProblem.class,
                () ->
                    photos.replace(
                        user,
                        0,
                        user,
                        1,
                        () ->
                            new MockMultipartFile(
                                "file",
                                "document.pdf",
                                "application/pdf",
                                "%PDF-1.7".getBytes(java.nio.charset.StandardCharsets.US_ASCII))))
            .code);
    assertEquals(first, current(jdbc, user));
    when(scanner.scan(any()))
        .thenReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.INFECTED, null));
    assertEquals(
        "MALWARE_DETECTED",
        assertThrows(MediaProblem.class, () -> photos.replace(user, 0, user, 1, () -> part(bytes)))
            .code);
    assertEquals(first, current(jdbc, user));
    when(scanner.scan(any()))
        .thenReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.UNAVAILABLE, null));
    assertEquals(
        "SCANNER_UNAVAILABLE",
        assertThrows(MediaProblem.class, () -> photos.replace(user, 0, user, 1, () -> part(bytes)))
            .code);
    // Credentials revoked during scanning are rechecked before publication.
    when(scanner.scan(any()))
        .thenAnswer(
            invocation -> {
              jdbc.update(
                  "UPDATE users SET credential_version=credential_version+1 WHERE id=?", user);
              return new ScannerConnection.ScanResult(ScannerConnection.Verdict.CLEAN, null);
            });
    assertThrows(
        SecurityException.class, () -> photos.replace(user, 0, user, 1, () -> part(bytes)));
    assertEquals(first, current(jdbc, user));
    jdbc.update("UPDATE users SET credential_version=0 WHERE id=?", user);
    doReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.CLEAN, null))
        .when(scanner)
        .scan(any());
    // Force a failure after the new image has been moved; old association and version survive.
    jdbc.execute(
        "ALTER TABLE user_profile_photos ADD CONSTRAINT reject_replacement CHECK(file_id='"
            + first
            + "'::uuid) NOT VALID");
    try {
      assertThrows(
          DataIntegrityViolationException.class,
          () -> photos.replace(user, 0, user, 1, () -> part(bytes)));
      assertEquals(first, current(jdbc, user));
      assertEquals(
          1L, jdbc.queryForObject("SELECT version FROM users WHERE id=?", Long.class, user));
    } finally {
      jdbc.execute("ALTER TABLE user_profile_photos DROP CONSTRAINT reject_replacement");
    }
    // A fresh admission window avoids depending on how long the preceding six uploads took.
    var photosAfterWindow =
        new ProfilePhotoService(
            jdbc, access, files, new MediaStaging(files, properties, scanner, manager), manager);
    assertEquals(2, photosAfterWindow.replace(user, 0, user, 1, () -> part(bytes)).version());
    UUID replacement = current(jdbc, user);
    assertNotEquals(first, replacement);
    jdbc.update("UPDATE media_files SET cleanup_after=now()");
    int before = jdbc.queryForObject("SELECT count(*) FROM media_files", Integer.class);
    jdbc.update("UPDATE organization_settings SET setup_state='RESETTING' WHERE id=1");
    files.clean();
    assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM media_files", Integer.class));
    assertTrue(Files.isRegularFile(root.resolve("ready/images").resolve(first.toString())));
    jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");
    files.clean();
    assertFalse(Files.exists(root.resolve("ready/images").resolve(first.toString())));
    assertTrue(Files.isRegularFile(root.resolve("ready/images").resolve(replacement.toString())));
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM media_files", Integer.class));
    assertEquals(3, tx.execute(s -> photos.remove(user, 0, user, 2)).version());
    jdbc.update("UPDATE media_files SET cleanup_after=now()");
    files.clean();
    assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM media_files", Integer.class));
    assertThrows(MediaProblem.class, () -> tx.execute(s -> photos.open(user, 0, user)));
    assertFalse(files.uploadsInProgress());
  }

  private static UUID current(JdbcTemplate jdbc, UUID user) {
    return jdbc.queryForObject(
        "SELECT file_id FROM user_profile_photos WHERE user_id=?", UUID.class, user);
  }

  private static MockMultipartFile part(byte[] bytes) {
    return new MockMultipartFile("file", "photo.png", "image/png", bytes);
  }

  private static byte[] png() throws Exception {
    var bytes = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
    return bytes.toByteArray();
  }
}
