package com.oas.server.letter;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.FoundationHealth;
import com.oas.server.common.FoundationProperties;
import com.oas.server.common.ScannerConnection;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.letter.LetterService.Content;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.media.MediaStaging;
import com.oas.server.orchestration.LetterUploads;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class LetterMediaIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");

  @Test
  void draftVersionAndLetterContextProtectMediaAndRetainHistoricalBytes(@TempDir Path root)
      throws Exception {
    var fixture = new Fixture(root);
    var draft = fixture.letters.create(fixture.author, "  Subject  ", "\n a  b \n");
    var other = fixture.letters.create(fixture.other, "", "");
    assertEquals("Subject", draft.title());
    assertEquals("\n a  b \n", draft.body());
    assertEquals(
        1,
        fixture
            .letters
            .list(fixture.author, LetterService.View.accessible, null, null, 0, 20)
            .totalItems());
    assertThrows(
        EmptyResultDataAccessException.class, () -> fixture.letters.get(fixture.other, draft.id()));

    var bytes = png();
    var file = fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes));
    assertThrows(
        EmptyResultDataAccessException.class,
        () -> fixture.uploads.preview(fixture.other, draft.id(), file.id()));
    assertThrows(
        MediaProblem.class, () -> fixture.uploads.cancel(fixture.other, other.id(), file.id()));
    var content = new Content("Subject", draft.body(), List.of(file.id()));
    assertEquals(
        "INVALID_ATTACHMENT",
        assertThrows(
                MediaProblem.class,
                () -> fixture.letters.save(fixture.other, other.id(), 0, content))
            .code);
    assertThrows(
        MediaProblem.class,
        () -> fixture.letters.openCurrent(fixture.author, draft.id(), file.id()));
    try (var preview = fixture.uploads.preview(fixture.author, draft.id(), file.id())) {
      assertArrayEquals(bytes, preview.input().readAllBytes());
    }

    assertEquals(1, fixture.letters.save(fixture.author, draft.id(), 0, content).draftVersion());
    assertEquals(
        "STALE_VERSION",
        assertThrows(
                MediaProblem.class,
                () -> fixture.letters.save(fixture.author, draft.id(), 0, content))
            .code);
    assertThrows(
        MediaProblem.class, () -> fixture.uploads.preview(fixture.author, draft.id(), file.id()));
    assertThrows(
        MediaProblem.class, () -> fixture.uploads.cancel(fixture.author, draft.id(), file.id()));

    var response = new MockHttpServletResponse();
    var jwt =
        Jwt.withTokenValue("fixture")
            .header("alg", "RS256")
            .subject(fixture.author.id().toString())
            .claim("credential_version", 0)
            .build();
    new LetterController(fixture.letters, fixture.uploads)
        .attachment(jwt, draft.id(), file.id(), response);
    assertEquals("image/png", response.getContentType());
    assertEquals("private, no-store", response.getHeader("Cache-Control"));
    assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
    assertTrue(response.getHeader("Content-Disposition").startsWith("inline;"));
    assertArrayEquals(bytes, response.getContentAsByteArray());

    Instant time = Instant.parse("2026-11-29T10:00:00Z");
    var revision =
        fixture.transactions.execute(
            status -> fixture.letters.snapshotInitial(fixture.author, draft.id(), 1, time));
    assertEquals(time, revision.createdAt());
    assertEquals(fixture.author.id(), revision.createdBy());
    assertEquals(content, revision.content());
    assertEquals(
        revision.id(),
        fixture
            .transactions
            .execute(
                status ->
                    fixture.letters.snapshotNext(
                        fixture.other, draft.id(), revision.id(), content, time))
            .id());
    var changed = new Content("Reviewed title", draft.body(), List.of());
    var next =
        fixture.transactions.execute(
            status ->
                fixture.letters.snapshotNext(
                    fixture.other, draft.id(), revision.id(), changed, time.plusSeconds(1)));
    assertEquals(2, next.revisionNumber());
    assertEquals(fixture.other.id(), next.createdBy());
    assertEquals(changed, next.content());
    assertThrows(
        MediaProblem.class,
        () -> fixture.letters.openRevision(fixture.author, draft.id(), revision.id(), file.id()));

    fixture.letters.save(
        fixture.author, draft.id(), 1, new Content("Subject", draft.body(), List.of()));
    fixture.jdbc.update("UPDATE media_files SET cleanup_after=now() WHERE id=?", file.id());
    fixture.files.clean();
    assertTrue(Files.isRegularFile(root.resolve("ready/images").resolve(file.id().toString())));
    assertEquals(
        1,
        fixture.jdbc.queryForObject(
            "SELECT count(*) FROM revision_files WHERE revision_id=? AND file_id=?",
            Integer.class,
            revision.id(),
            file.id()));
  }

  @Test
  void scannerErrorsAndPromotionRollbackNeverPublishAndAreReconciled(@TempDir Path root)
      throws Exception {
    var fixture = new Fixture(root);
    var draft = fixture.letters.create(fixture.author, "", "");
    var bytes = png();
    var tooLarge = new byte[1025];
    System.arraycopy(bytes, 0, tooLarge, 0, bytes.length);
    assertEquals(
        "FILE_TOO_LARGE",
        assertThrows(
                MediaProblem.class,
                () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(tooLarge)))
            .code);
    verify(fixture.scanner, never()).scan(any());

    var disabled =
        new ScannerConnection(
            new FoundationProperties(
                new FoundationProperties.Scanner(
                    false, "127.0.0.1", 3310, Duration.ofSeconds(1), Duration.ofSeconds(1)),
                fixture.properties.storage(),
                fixture.properties.limits(),
                null,
                List.of()));
    var dev =
        new LetterUploads(
            fixture.letters,
            fixture.files,
            new MediaStaging(fixture.files, fixture.properties, disabled, fixture.manager),
            fixture.manager);
    assertEquals(
        "SCANNER_UNAVAILABLE",
        assertThrows(
                MediaProblem.class,
                () ->
                    dev.upload(
                        fixture.author, draft.id(), () -> fail("Do not parse when disabled")))
            .code);

    when(fixture.scanner.scan(any())).thenReturn(ScannerConnection.Verdict.UNAVAILABLE);
    assertEquals(
        "SCANNER_UNAVAILABLE",
        assertThrows(
                MediaProblem.class,
                () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes)))
            .code);
    when(fixture.scanner.scan(any())).thenReturn(ScannerConnection.Verdict.INFECTED);
    assertEquals(
        "MALWARE_DETECTED",
        assertThrows(
                MediaProblem.class,
                () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes)))
            .code);

    when(fixture.scanner.scan(any())).thenReturn(ScannerConnection.Verdict.CLEAN);
    fixture.jdbc.execute(
        "ALTER TABLE media_files ADD CONSTRAINT force_ready_rollback CHECK (state<>'READY') NOT VALID");
    try {
      assertThrows(
          DataIntegrityViolationException.class,
          () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes)));
      UUID orphan =
          fixture.jdbc.queryForObject(
              "SELECT id FROM media_files WHERE upload_letter_id=? ORDER BY created_at DESC LIMIT 1",
              UUID.class,
              draft.id());
      assertTrue(Files.isRegularFile(root.resolve("ready/images").resolve(orphan.toString())));
      assertThrows(
          MediaProblem.class, () -> fixture.uploads.preview(fixture.author, draft.id(), orphan));
      fixture.jdbc.update(
          "UPDATE media_files SET cleanup_after=now() WHERE upload_letter_id=?", draft.id());
      fixture.files.clean();
      assertFalse(Files.exists(root.resolve("ready/images").resolve(orphan.toString())));
      assertEquals(
          0,
          fixture.jdbc.queryForObject(
              "SELECT count(*) FROM media_files WHERE upload_letter_id=?",
              Integer.class,
              draft.id()));
    } finally {
      fixture.jdbc.execute("ALTER TABLE media_files DROP CONSTRAINT force_ready_rollback");
    }

    when(fixture.scanner.scan(any()))
        .thenAnswer(
            invocation -> {
              fixture.letters.save(
                  fixture.author, draft.id(), 0, new Content("Changed", "", List.of()));
              return ScannerConnection.Verdict.CLEAN;
            });
    assertEquals(
        "STALE_VERSION",
        assertThrows(
                MediaProblem.class,
                () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes)))
            .code);
    doReturn(ScannerConnection.Verdict.CLEAN).when(fixture.scanner).scan(any());
    var cancelled = fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes));
    fixture.uploads.cancel(fixture.author, draft.id(), cancelled.id());
    assertThrows(
        MediaProblem.class,
        () -> fixture.uploads.preview(fixture.author, draft.id(), cancelled.id()));
  }

  private static byte[] png() throws Exception {
    var png = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", png);
    return png.toByteArray();
  }

  private static MockMultipartFile part(byte[] bytes) {
    return new MockMultipartFile("file", "file.png", "image/png", bytes);
  }

  private static final class Fixture {
    final JdbcTemplate jdbc;
    final DataSourceTransactionManager manager;
    final TransactionTemplate transactions;
    final FoundationProperties properties;
    final ScannerConnection scanner = mock(ScannerConnection.class);
    final MediaFiles files;
    final LetterService letters;
    final LetterUploads uploads;
    final Actor author;
    final Actor other;

    Fixture(Path root) throws Exception {
      var dataSource =
          new DriverManagerDataSource(
              DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
      Flyway.configure().dataSource(dataSource).load().migrate();
      jdbc = new JdbcTemplate(dataSource);
      manager = new DataSourceTransactionManager(dataSource);
      transactions = new TransactionTemplate(manager);
      properties =
          new FoundationProperties(
              new FoundationProperties.Scanner(
                  true, "127.0.0.1", 3310, Duration.ofSeconds(1), Duration.ofSeconds(1)),
              new FoundationProperties.Storage(root, 1),
              new FoundationProperties.Limits(1024, 4096, 10, 52428800),
              null,
              List.of());
      var env = new MockEnvironment();
      env.setActiveProfiles("dev");
      new FoundationHealth(dataSource, env, properties, scanner);
      when(scanner.enabled()).thenReturn(true);
      when(scanner.scan(any())).thenReturn(ScannerConnection.Verdict.CLEAN);
      files = new MediaFiles(jdbc, manager, properties, 86400, 3600);
      letters = new LetterService(jdbc, new AuthorizationGuard(jdbc), files, properties, manager);
      uploads =
          new LetterUploads(
              letters, files, new MediaStaging(files, properties, scanner, manager), manager);
      UUID unit = UUID.randomUUID(), role = UUID.randomUUID();
      jdbc.update("INSERT INTO organizational_units(id,name) VALUES(?,?)", unit, "Unit " + unit);
      jdbc.update(
          "INSERT INTO roles(id,role_key,display_name) VALUES(?,?,?)",
          role,
          "ROLE_" + role,
          "Staff");
      jdbc.update(
          """
          INSERT INTO role_grants(role_id,permission_id)
          SELECT ?,id FROM permissions WHERE permission_key='letter.create'
          """,
          role);
      author = account(unit, role);
      other = account(unit, role);
    }

    private Actor account(UUID unit, UUID role) {
      UUID id = UUID.randomUUID();
      jdbc.update(
          """
          INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
          VALUES(?,?,?,?,?,'fixture','ACTIVE',false)
          """,
          id,
          role,
          unit,
          "u-" + id,
          "Author");
      return new Actor(id, 0);
    }
  }
}
