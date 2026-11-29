package com.oas.server.letter;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.FoundationProperties;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LetterService {
  public record Actor(UUID id, int credentialVersion) {}

  public record Content(String title, String body, List<UUID> attachmentIds) {
    public Content {
      if (title == null
          || title.length() > 250
          || body == null
          || body.length() > 100_000
          || title.indexOf(0) >= 0
          || body.indexOf(0) >= 0
          || attachmentIds == null
          || attachmentIds.stream().anyMatch(java.util.Objects::isNull)
          || new HashSet<>(attachmentIds).size() != attachmentIds.size())
        throw new IllegalArgumentException("Invalid Letter content");
      title = title.strip();
      attachmentIds = List.copyOf(attachmentIds);
    }

    void requireReady() {
      if (title.isBlank() || body.isBlank())
        throw new MediaProblem(
            HttpStatus.UNPROCESSABLE_CONTENT, "LETTER_NOT_READY", "A title and body are required.");
    }
  }

  public record Draft(
      UUID id,
      UUID authorUserId,
      UUID rejectedSourceId,
      String title,
      String body,
      Instant createdAt,
      long version) {}

  public record Detail(
      UUID id,
      UUID authorUserId,
      String state,
      String title,
      String body,
      Instant createdAt,
      long draftVersion,
      List<MediaFiles.Attachment> attachments,
      List<String> allowedActions) {}

  public record Summary(
      UUID id,
      UUID authorUserId,
      String state,
      String title,
      Instant createdAt,
      long draftVersion) {}

  public enum View {
    mine,
    accessible,
    history
  }

  public enum State {
    DRAFT,
    UNDER_APPROVAL,
    APPROVED,
    REJECTED,
    TERMINATED
  }

  public record Page(List<Summary> items, int page, int size, long totalItems, long totalPages) {}

  public record Revision(
      UUID id,
      UUID letterId,
      int revisionNumber,
      Content content,
      UUID createdBy,
      Instant createdAt,
      String actorSnapshot) {}

  private record Access(boolean canCreate) {}

  private static final String DRAFT =
      """
      SELECT l.id,l.author_user_id,l.rejected_source_id,l.created_at,d.title,d.body,d.version
      FROM letters l JOIN letter_drafts d ON d.letter_id=l.id
      WHERE NOT EXISTS (SELECT 1 FROM workflow_instances i WHERE i.letter_id=l.id)
      """;
  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final MediaFiles media;
  private final FoundationProperties.Limits limits;
  private final TransactionTemplate transactions;

  public LetterService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      MediaFiles media,
      FoundationProperties properties,
      PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.media = media;
    this.limits = properties.limits();
    this.transactions = new TransactionTemplate(manager);
  }

  public Detail create(Actor actor, String title, String body) {
    var content = new Content(title == null ? "" : title, body == null ? "" : body, List.of());
    return transactions.execute(
        status -> {
          guard.acquire(false);
          if (!access(actor).canCreate())
            throw new SecurityException("Letter creation requires capability");
          UUID id = UUID.randomUUID();
          jdbc.update("INSERT INTO letters(id,author_user_id) VALUES(?,?)", id, actor.id());
          jdbc.update(
              "INSERT INTO letter_drafts(letter_id,title,body) VALUES(?,?,?)",
              id,
              content.title(),
              content.body());
          return detail(draft(actor, id), true);
        });
  }

  public Page list(Actor actor, View view, State state, String search, int page, int size) {
    if (page < 0 || size < 1 || size > 100 || (search != null && search.length() > 250))
      throw new IllegalArgumentException("Invalid pagination or search");
    return transactions.execute(
        status -> {
          guard.acquire(false);
          access(actor);
          if (view == View.history || (state != null && state != State.DRAFT))
            return new Page(List.of(), page, size, 0, 0);
          String filter =
              """
          FROM letters l JOIN letter_drafts d ON d.letter_id=l.id
          WHERE l.author_user_id=?
          AND NOT EXISTS (SELECT 1 FROM workflow_instances i WHERE i.letter_id=l.id)
          AND position(lower(?) in lower(d.title))>0
          """;
          String term = search == null ? "" : search.strip();
          // PostgreSQL position for an empty needle is 1.
          long count =
              jdbc.queryForObject("SELECT count(*) " + filter, Long.class, actor.id(), term);
          var items =
              jdbc.query(
                  "SELECT l.id,l.author_user_id,d.title,l.created_at,d.version "
                      + filter
                      + " ORDER BY l.created_at DESC,l.id LIMIT ? OFFSET ?",
                  (rs, n) ->
                      new Summary(
                          rs.getObject(1, UUID.class),
                          rs.getObject(2, UUID.class),
                          "DRAFT",
                          rs.getString(3),
                          rs.getTimestamp(4).toInstant(),
                          rs.getLong(5)),
                  actor.id(),
                  term,
                  size,
                  (long) page * size);
          return new Page(items, page, size, count, (count + size - 1) / size);
        });
  }

  public Detail get(Actor actor, UUID id) {
    return transactions.execute(
        status -> {
          guard.acquire(false);
          Access access = access(actor);
          lockOwnedLetter(actor, id, false);
          return detail(draft(actor, id), access.canCreate());
        });
  }

  public Detail save(Actor actor, UUID id, long expectedVersion, Content content) {
    return transactions.execute(
        status -> {
          Draft draft = lockEditableDraft(actor, id);
          checkVersion(draft.version(), expectedVersion);
          List<UUID> previous = draftIds(id);
          checkFiles(actor, id, previous, content.attachmentIds());
          if (jdbc.update(
                  """
          UPDATE letter_drafts SET title=?,body=?,version=version+1,updated_at=clock_timestamp()
          WHERE letter_id=? AND version=?
          """,
                  content.title(),
                  content.body(),
                  id,
                  expectedVersion)
              != 1) throw staleVersion();
          jdbc.update("DELETE FROM draft_files WHERE letter_id=?", id);
          for (int position = 0; position < content.attachmentIds().size(); position++) {
            UUID file = content.attachmentIds().get(position);
            jdbc.update(
                "INSERT INTO draft_files(letter_id,file_id,position) VALUES(?,?,?)",
                id,
                file,
                position);
            media.attached(file);
          }
          var retained = new HashSet<>(content.attachmentIds());
          for (UUID removed : previous) if (!retained.contains(removed)) media.detached(removed);
          return detail(draft(actor, id), true);
        });
  }

  /** Called in a short application transaction before any file row locks. */
  public Draft lockEditableDraft(Actor actor, UUID id) {
    guard.acquire(false);
    var access = access(actor);
    lockOwnedLetter(actor, id, true);
    Draft draft = draft(actor, id);
    if (!access.canCreate()) throw new SecurityException("Draft editing requires capability");
    return draft;
  }

  public MediaFiles.Download openCurrent(Actor actor, UUID id, UUID fileId) {
    return transactions.execute(
        status -> {
          guard.acquire(false);
          access(actor);
          lockOwnedLetter(actor, id, false);
          draft(actor, id);
          if (!Boolean.TRUE.equals(
              jdbc.queryForObject(
                  """
          SELECT EXISTS (SELECT 1 FROM draft_files WHERE letter_id=? AND file_id=?)
          """,
                  Boolean.class,
                  id,
                  fileId))) throw MediaProblem.missing();
          return media.open(media.lock(fileId), true);
        });
  }

  public MediaFiles.Download openRevision(Actor actor, UUID id, UUID revisionId, UUID fileId) {
    // Submitted content has no supported reading basis during Phase 04.
    throw MediaProblem.missing();
  }

  /**
   * Submission coordinates the workflow lock, authorization, instance creation and draft removal.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public Revision snapshotInitial(Actor actor, UUID id, long expectedVersion, Instant time) {
    guard.acquire(false);
    access(actor);
    lockOwnedLetter(actor, id, true);
    Draft draft = draft(actor, id);
    checkVersion(draft.version(), expectedVersion);
    if (latest(id) != null) throw staleVersion();
    var files = draftIds(id);
    var content = new Content(draft.title(), draft.body(), files);
    content.requireReady();
    checkFiles(actor, id, files, files);
    return insertRevision(actor, id, 1, content, time);
  }

  /** The caller has locked the workflow and verified the live actionable edit assignment. */
  @Transactional(propagation = Propagation.MANDATORY)
  public Revision snapshotNext(
      Actor actor, UUID id, UUID expectedRevision, Content content, Instant time) {
    guard.acquire(false);
    access(actor);
    jdbc.queryForObject("SELECT id FROM letters WHERE id=? FOR UPDATE", UUID.class, id);
    Revision previous = latest(id);
    if (previous == null || !previous.id().equals(expectedRevision))
      throw new MediaProblem(
          HttpStatus.CONFLICT, "STALE_REVISION", "The Letter revision has changed.");
    content.requireReady();
    if (previous.content().equals(content)) return previous;
    checkFiles(actor, id, previous.content().attachmentIds(), content.attachmentIds());
    return insertRevision(actor, id, previous.revisionNumber() + 1, content, time);
  }

  public static void checkVersion(long current, long expected) {
    if (current != expected) throw staleVersion();
  }

  private static MediaProblem staleVersion() {
    return new MediaProblem(HttpStatus.CONFLICT, "STALE_VERSION", "The draft has changed.");
  }

  private Draft draft(Actor actor, UUID id) {
    return jdbc
        .query(
            DRAFT + " AND l.id=? AND l.author_user_id=?", LetterService::mapDraft, id, actor.id())
        .stream()
        .findFirst()
        .orElseThrow(MediaProblem::missing);
  }

  private void lockOwnedLetter(Actor actor, UUID id, boolean write) {
    jdbc.queryForObject(
        "SELECT id FROM letters WHERE id=? AND author_user_id=? "
            + (write ? "FOR UPDATE" : "FOR SHARE"),
        UUID.class,
        id,
        actor.id());
  }

  private static Draft mapDraft(ResultSet rs, int index) throws SQLException {
    return new Draft(
        rs.getObject("id", UUID.class),
        rs.getObject("author_user_id", UUID.class),
        rs.getObject("rejected_source_id", UUID.class),
        rs.getString("title"),
        rs.getString("body"),
        rs.getTimestamp("created_at").toInstant(),
        rs.getLong("version"));
  }

  private Detail detail(Draft draft, boolean canEdit) {
    var attachments =
        jdbc.query(
            """
        SELECT f.* FROM draft_files d JOIN media_files f ON f.id=d.file_id
        WHERE d.letter_id=? ORDER BY d.position
        """,
            (rs, n) -> MediaFiles.attachment(rs),
            draft.id());
    return new Detail(
        draft.id(),
        draft.authorUserId(),
        "DRAFT",
        draft.title(),
        draft.body(),
        draft.createdAt(),
        draft.version(),
        attachments,
        canEdit ? List.of("EDIT_DRAFT", "UPLOAD") : List.of());
  }

  private Access access(Actor actor) {
    return jdbc
        .query(
            """
        SELECT EXISTS (
          SELECT 1 FROM permissions p WHERE p.permission_key='letter.create'
          AND (EXISTS(SELECT 1 FROM role_grants rg WHERE rg.role_id=u.role_id AND rg.permission_id=p.id)
            OR EXISTS(SELECT 1 FROM individual_grants ig WHERE ig.user_id=u.id AND ig.permission_id=p.id))
        )
        FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units o ON o.id=u.unit_id
        WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password
          AND u.credential_version=? AND r.active AND o.active
        """,
            (rs, n) -> new Access(rs.getBoolean(1)),
            actor.id(),
            actor.credentialVersion())
        .stream()
        .findFirst()
        .orElseThrow(() -> new SecurityException("Inactive actor"));
  }

  private List<UUID> draftIds(UUID id) {
    return jdbc.queryForList(
        "SELECT file_id FROM draft_files WHERE letter_id=? ORDER BY position", UUID.class, id);
  }

  private void checkFiles(Actor actor, UUID id, List<UUID> previous, List<UUID> requested) {
    if (requested.size() > limits.attachments()) throw attachmentLimit();
    var ids = new HashSet<>(previous);
    ids.addAll(requested);
    Set<UUID> retained = new HashSet<>(previous);
    var rows = media.lockForAssociation(actor.id(), id, retained, ids);
    Instant now = media.now();
    long remaining = limits.aggregateBytes();
    for (UUID fileId : requested) {
      var row = rows.get(fileId);
      if (row == null
          || !row.state().equals("READY")
          || (!retained.contains(fileId) && !row.stagedFor(actor.id(), id, now)))
        throw new MediaProblem(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "INVALID_ATTACHMENT",
            "An attachment is unavailable for this Letter.");
      if (row.attachment().sizeBytes() > remaining) throw attachmentLimit();
      remaining -= row.attachment().sizeBytes();
    }
  }

  private static MediaProblem attachmentLimit() {
    return new MediaProblem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        "ATTACHMENT_LIMIT",
        "Attachment count or total size exceeds the limit.");
  }

  private Revision latest(UUID letterId) {
    var base =
        jdbc.query(
            """
        SELECT id,revision_number,title,body,created_by,created_at,actor_snapshot::text
        FROM letter_revisions WHERE letter_id=? ORDER BY revision_number DESC LIMIT 1
        """,
            (rs, n) ->
                new Revision(
                    rs.getObject(1, UUID.class),
                    letterId,
                    rs.getInt(2),
                    new Content(rs.getString(3), rs.getString(4), List.of()),
                    rs.getObject(5, UUID.class),
                    rs.getTimestamp(6).toInstant(),
                    rs.getString(7)),
            letterId);
    if (base.isEmpty()) return null;
    Revision row = base.getFirst();
    var files =
        jdbc.queryForList(
            "SELECT file_id FROM revision_files WHERE revision_id=? ORDER BY position",
            UUID.class,
            row.id());
    return new Revision(
        row.id(),
        letterId,
        row.revisionNumber(),
        new Content(row.content().title(), row.content().body(), files),
        row.createdBy(),
        row.createdAt(),
        row.actorSnapshot());
  }

  private Revision insertRevision(
      Actor actor, UUID letter, int number, Content content, Instant time) {
    UUID id = UUID.randomUUID();
    var revision =
        jdbc.queryForObject(
            """
        INSERT INTO letter_revisions(id,letter_id,revision_number,title,body,created_by,created_at,actor_snapshot)
        SELECT ?,?,?,?,?,u.id,?,jsonb_build_object('username',u.username,'displayName',u.display_name,
          'roleKey',r.role_key,'roleName',r.display_name,'unitId',o.id,'unitName',o.name)
        FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units o ON o.id=u.unit_id
        WHERE u.id=? RETURNING created_at,actor_snapshot::text
        """,
            (rs, n) ->
                new Revision(
                    id,
                    letter,
                    number,
                    content,
                    actor.id(),
                    rs.getTimestamp(1).toInstant(),
                    rs.getString(2)),
            id,
            letter,
            number,
            content.title(),
            content.body(),
            Timestamp.from(time),
            actor.id());
    for (int position = 0; position < content.attachmentIds().size(); position++) {
      UUID file = content.attachmentIds().get(position);
      jdbc.update(
          "INSERT INTO revision_files(revision_id,file_id,position) VALUES(?,?,?)",
          id,
          file,
          position);
      media.attached(file);
    }
    return revision;
  }
}
