package com.oas.server.media;

import static com.oas.server.common.FoundationHealth.requirePrivateDirectory;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.FoundationProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MediaFiles {
  public record Attachment(UUID id, String originalName, String mediaType, long sizeBytes) {}

  public record Upload(
      UUID id,
      String originalName,
      String mediaType,
      long sizeBytes,
      String state,
      Instant expiresAt) {}

  public record File(
      Attachment attachment,
      UUID uploader,
      UUID letter,
      UUID profileUser,
      String key,
      String state,
      Instant expiresAt) {
    public boolean stagedFor(UUID actor, UUID target, Instant now) {
      return state.equals("READY")
          && expiresAt != null
          && expiresAt.isAfter(now)
          && uploader.equals(actor)
          && profileUser == null
          && target.equals(letter);
    }
  }

  public record Download(Attachment attachment, InputStream input) implements AutoCloseable {
    @Override
    public void close() throws IOException {
      input.close();
    }
  }

  private static final Logger LOG = LoggerFactory.getLogger(MediaFiles.class);
  private static final String COLUMNS = "SELECT * FROM media_files ";
  private static final String UNREFERENCED =
      """
      NOT EXISTS (SELECT 1 FROM draft_files d WHERE d.file_id=m.id)
      AND NOT EXISTS (SELECT 1 FROM revision_files r WHERE r.file_id=m.id)
      AND NOT EXISTS (SELECT 1 FROM user_profile_photos p WHERE p.file_id=m.id)
      """;
  private final JdbcTemplate jdbc;
  private final NamedParameterJdbcTemplate named;
  private final TransactionTemplate transactions;
  private final Path root;
  private final long minimumFreeBytes;
  private final int stagingSeconds;
  private final int graceSeconds;
  // ponytail: active reservations are local to the single media writer and scheduler.
  private final java.util.Set<UUID> active = ConcurrentHashMap.newKeySet();

  public MediaFiles(
      JdbcTemplate jdbc,
      PlatformTransactionManager manager,
      FoundationProperties properties,
      @Value("${oas.media.staging-seconds:86400}") int stagingSeconds,
      @Value("${oas.media.grace-seconds:3600}") int graceSeconds) {
    if (stagingSeconds < 1 || graceSeconds < 1)
      throw new IllegalArgumentException("Invalid media retention");
    this.jdbc = jdbc;
    this.named = new NamedParameterJdbcTemplate(jdbc);
    this.transactions = new TransactionTemplate(manager);
    this.root = properties.storage().mediaRoot().toAbsolutePath().normalize();
    this.minimumFreeBytes = properties.storage().minimumFreeBytes();
    this.stagingSeconds = stagingSeconds;
    this.graceSeconds = graceSeconds;
  }

  void begin(UUID id) {
    if (!activeOrganization()) throw new MediaProblem(MediaErrorDefinitions.MAINTENANCE_ACTIVE);
    active.add(id);
  }

  /** Reset publishes its fence before waiting; upload registration takes that same guard. */
  public boolean uploadsInProgress() {
    return !active.isEmpty();
  }

  void end(UUID id) {
    active.remove(id);
  }

  void reserve(UUID id, UUID actor, UUID letter, String name, MediaValidation.Kind kind) {
    reserve(id, actor, letter, null, name, kind);
  }

  void reserveProfile(UUID id, UUID actor, UUID user, String name, MediaValidation.Kind kind) {
    if (kind == MediaValidation.Kind.PDF || user == null) throw MediaProblem.invalid();
    reserve(id, actor, null, user, name, kind);
  }

  private void reserve(
      UUID id, UUID actor, UUID letter, UUID profileUser, String name, MediaValidation.Kind kind) {
    jdbc.update(
        """
        INSERT INTO media_files(id,uploaded_by,upload_letter_id,upload_profile_user_id,original_name,storage_key,media_type,state,cleanup_after)
        VALUES(?,?,?,?,?,?,?,'STAGING',clock_timestamp()+? * interval '1 second')
        """,
        id,
        actor,
        letter,
        profileUser,
        name,
        key(id, kind.type),
        kind.type,
        graceSeconds);
  }

  Path temp(UUID id) throws IOException {
    return requirePrivateDirectory(root.resolve("incoming")).resolve(id + ".part");
  }

  void requireSpace(Path directory, long bytes) throws IOException {
    long usable = Files.getFileStore(requirePrivateDirectory(directory)).getUsableSpace();
    if (usable < minimumFreeBytes || bytes > usable - minimumFreeBytes)
      throw MediaProblem.storageUnavailable();
  }

  Path root() {
    return root;
  }

  Upload promote(UUID id, UUID actor, UUID letter, Stored bytes) {
    return promote(id, actor, letter, null, bytes);
  }

  Upload promoteProfile(UUID id, UUID actor, UUID user, Stored bytes) {
    return promote(id, actor, null, user, bytes);
  }

  private Upload promote(UUID id, UUID actor, UUID letter, UUID profileUser, Stored bytes) {
    File row = lock(id);
    if (!row.state().equals("STAGING")
        || !row.uploader().equals(actor)
        || !java.util.Objects.equals(letter, row.letter())
        || !java.util.Objects.equals(profileUser, row.profileUser())) throw MediaProblem.missing();
    try {
      Path target = readyPath(row);
      if (Files.exists(target, LinkOption.NOFOLLOW_LINKS))
        throw new IOException("Ready path occupied");
      Files.move(temp(id), target, StandardCopyOption.ATOMIC_MOVE);
    } catch (IOException e) {
      throw MediaProblem.storageUnavailable(e);
    }
    try {
      return jdbc.queryForObject(
          """
        UPDATE media_files SET size_bytes=?,sha256=?,width=?,height=?,state='READY',
          ready_at=clock_timestamp(),expires_at=clock_timestamp()+? * interval '1 second',cleanup_after=NULL
        WHERE id=? RETURNING expires_at
        """,
          (rs, n) ->
              new Upload(
                  id,
                  row.attachment().originalName(),
                  row.attachment().mediaType(),
                  bytes.size(),
                  "READY",
                  rs.getTimestamp(1).toInstant()),
          bytes.size(),
          bytes.sha256(),
          bytes.dimensions().width(),
          bytes.dimensions().height(),
          stagingSeconds,
          id);
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Media reservation is unavailable", missing);
    }
  }

  record Stored(long size, String sha256, MediaValidation.Dimensions dimensions) {}

  void fail(UUID id, String code, RuntimeException original) {
    if (original instanceof MediaProblem problem) {
      if (problem.status.is4xxClientError()) {
        LOG.debug("Upload rejected [mediaId={}, code={}]", id, code);
      } else if (problem.getCause() == null) {
        LOG.warn("Upload failed [mediaId={}, code={}]", id, code);
      }
    }
    transactions.executeWithoutResult(
        status -> {
          if (!activeOrganization()) return;
          jdbc.update(
              """
        UPDATE media_files SET state='FAILED', cleanup_after=clock_timestamp()+? * interval '1 second'
        WHERE id=? AND state='STAGING'
        """,
              graceSeconds,
              id);
        });
  }

  public Map<UUID, File> lockForAssociation(
      UUID actor, UUID letter, Collection<UUID> current, Collection<UUID> ids) {
    var result = new HashMap<UUID, File>();
    if (ids.isEmpty()) return result;
    var parameters =
        new org.springframework.jdbc.core.namedparam.MapSqlParameterSource()
            .addValue("ids", ids)
            .addValue("actor", actor)
            .addValue("letter", letter);
    String retained = "";
    if (!current.isEmpty()) {
      parameters.addValue("current", current);
      retained = " OR id IN (:current)";
    }
    for (var file :
        named.query(
            COLUMNS
                + "WHERE upload_profile_user_id IS NULL AND id IN (:ids) AND ((uploaded_by=:actor "
                + "AND upload_letter_id=:letter)"
                + retained
                + ") ORDER BY id FOR UPDATE",
            parameters,
            MediaFiles::map)) result.put(file.attachment().id(), file);
    return result;
  }

  public File lockStaged(UUID actor, UUID letter, UUID id) {
    var file =
        jdbc
            .query(
                COLUMNS + "WHERE id=? AND uploaded_by=? AND upload_letter_id=? FOR UPDATE",
                MediaFiles::map,
                id,
                actor,
                letter)
            .stream()
            .findFirst()
            .orElseThrow(MediaProblem::missing);
    if (!file.stagedFor(actor, letter, now())) throw MediaProblem.missing();
    return file;
  }

  public Instant now() {
    return jdbc.queryForObject(
        "SELECT clock_timestamp()", (rs, n) -> rs.getTimestamp(1).toInstant());
  }

  public File lock(UUID id) {
    return jdbc.query(COLUMNS + "WHERE id=? FOR UPDATE", MediaFiles::map, id).stream()
        .findFirst()
        .orElseThrow(MediaProblem::missing);
  }

  public void attached(UUID id) {
    jdbc.update(
        "UPDATE media_files SET expires_at=NULL,cleanup_after=NULL WHERE id=? AND (expires_at IS NOT NULL OR cleanup_after IS NOT NULL)",
        id);
  }

  public void detached(UUID id) {
    jdbc.update(
        """
        UPDATE media_files m SET cleanup_after=clock_timestamp()+? * interval '1 second'
        WHERE id=? AND
        """
            + UNREFERENCED,
        graceSeconds,
        id);
  }

  public void cancel(UUID id) {
    if (jdbc.update(
            "UPDATE media_files m SET state='DELETING',expires_at=NULL,cleanup_after=clock_timestamp() WHERE id=? AND "
                + UNREFERENCED,
            id)
        != 1) throw MediaProblem.missing();
  }

  public Download open(File file, boolean referenced) {
    if (!file.state().equals("READY")) {
      if (referenced) LOG.error("Referenced media {} is not READY", file.attachment().id());
      throw MediaProblem.missing();
    }
    try {
      Path path = readyPath(file);
      if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
          || Files.size(path) != file.attachment().sizeBytes())
        throw new IOException("Invalid ready file");
      return new Download(
          file.attachment(),
          Files.newInputStream(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
    } catch (IOException e) {
      LOG.error(
          "Ready media {} is missing or unreadable, referenced={}",
          file.attachment().id(),
          referenced);
      throw MediaProblem.missing();
    }
  }

  @Scheduled(fixedDelayString = "${oas.media.cleanup-delay:PT5M}")
  public void clean() {
    var candidates =
        jdbc.queryForList(
            """
        SELECT id FROM media_files m
        WHERE COALESCE(cleanup_after,expires_at)<=now() AND
        """
                + UNREFERENCED
                + " ORDER BY COALESCE(cleanup_after,expires_at),id LIMIT 100",
            UUID.class);
    for (UUID id : candidates) {
      if (active.contains(id)) continue;
      try {
        transactions.executeWithoutResult(
            status -> {
              if (!activeOrganization()) return;
              File file = claim(id);
              if (file == null) return;
              // Keep the maintenance fence until the filesystem and metadata changes are complete.
              try {
                Files.deleteIfExists(temp(id));
                Files.deleteIfExists(readyPath(file));
                jdbc.update(
                    "DELETE FROM media_files m WHERE id=? AND state='DELETING' AND " + UNREFERENCED,
                    id);
              } catch (IOException error) {
                LOG.warn("Media cleanup for {} will retry ({})", id, error.getClass().getName());
              }
            });
      } catch (RuntimeException e) {
        var cause = e.getCause();
        LOG.warn(
            "Media cleanup for {} will retry [failure={}, cause={}, SQLSTATE={}]",
            id,
            e.getClass().getName(),
            cause == null ? "none" : cause.getClass().getName(),
            sqlState(e));
      }
    }
  }

  private boolean activeOrganization() {
    new AuthorizationGuard(jdbc).lock(false);
    return "ACTIVE"
        .equals(
            jdbc.queryForObject(
                "SELECT setup_state FROM organization_settings WHERE id=1", String.class));
  }

  private static String sqlState(Throwable failure) {
    // ponytail: inspect at most 8 wrappers; increase this bound if supported persistence wrappers
    // deepen.
    Throwable cause = failure;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
      if (cause instanceof java.sql.SQLException sql) return sql.getSQLState();
    }
    return null;
  }

  private File claim(UUID id) {
    jdbc.execute("SET LOCAL lock_timeout = '3s'");
    var rows = jdbc.query(COLUMNS + "WHERE id=? FOR UPDATE SKIP LOCKED", MediaFiles::map, id);
    if (rows.isEmpty() || active.contains(id)) return null;
    // Check references in a fresh READ COMMITTED statement after obtaining the file lock.
    return jdbc.update(
                """
        UPDATE media_files m SET state='DELETING',expires_at=NULL,
          cleanup_after=clock_timestamp()+interval '5 minutes'
        WHERE id=? AND COALESCE(cleanup_after,expires_at)<=clock_timestamp() AND
        """
                    + UNREFERENCED,
                id)
            == 1
        ? rows.getFirst()
        : null;
  }

  public static Attachment attachment(ResultSet rs) throws SQLException {
    return new Attachment(
        rs.getObject("id", UUID.class),
        rs.getString("original_name"),
        rs.getString("media_type"),
        rs.getLong("size_bytes"));
  }

  private static File map(ResultSet rs, int index) throws SQLException {
    var expires = rs.getTimestamp("expires_at");
    return new File(
        attachment(rs),
        rs.getObject("uploaded_by", UUID.class),
        rs.getObject("upload_letter_id", UUID.class),
        rs.getObject("upload_profile_user_id", UUID.class),
        rs.getString("storage_key"),
        rs.getString("state"),
        expires == null ? null : expires.toInstant());
  }

  private static String key(UUID id, String type) {
    return ("application/pdf".equals(type) ? "ready/documents/" : "ready/images/") + id;
  }

  private Path readyPath(File file) throws IOException {
    String key = key(file.attachment().id(), file.attachment().mediaType());
    if (!key.equals(file.key())) throw new IOException("Unexpected storage key");
    Path path = root.resolve(key);
    return requirePrivateDirectory(path.getParent()).resolve(path.getFileName());
  }
}
