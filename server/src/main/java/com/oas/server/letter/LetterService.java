package com.oas.server.letter;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.FoundationProperties;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.workflow.WorkflowQueries;
import com.oas.server.workflow.execution.WorkflowExecutionReader;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.EmptyResultDataAccessException;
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
        throw new com.oas.server.common.InvalidInput("Invalid Letter content");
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
      Long draftVersion,
      List<MediaFiles.Attachment> attachments,
      List<String> allowedActions,
      @com.fasterxml.jackson.annotation.JsonProperty("visibleRevisionId") UUID currentRevisionId,
      UUID instanceId,
      @com.fasterxml.jackson.annotation.JsonProperty("taskId") UUID currentStepId,
      UUID rejectedSourceId,
      String revisionsUrl,
      String historyUrl,
      UUID workflowId,
      boolean canEditForDecision) {}

  public record Summary(
      UUID id,
      UUID authorUserId,
      String state,
      String title,
      Instant createdAt,
      Long draftVersion) {}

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

  @io.swagger.v3.oas.annotations.media.Schema(name = "LetterPage")
  public record Page(List<Summary> items, int page, int size, long totalItems, long totalPages) {}

  public record Revision(
      UUID id,
      UUID letterId,
      int revisionNumber,
      Content content,
      UUID createdBy,
      Instant createdAt,
      String actorSnapshot) {}

  public record Access(
      boolean canCreate,
      boolean canSubmit,
      boolean canEditReview,
      boolean history,
      boolean superUser) {}

  private static final String VISIBLE =
      """
      WITH eligible AS (
      """
          + WorkflowQueries.ELIGIBLE_OCCUPANTS
          + """
      ), current_occupants AS (
      """
          + WorkflowQueries.CURRENT_ELIGIBLE_OCCUPANTS
          + """
      ), current_step AS (
      """
          + WorkflowExecutionReader.CURRENT_STEP
          + """
      ), remaining AS (
      """
          + WorkflowExecutionReader.UNCOMPLETED_STEPS
          + """
      ), viewer AS (SELECT ?::uuid AS id, ?::boolean AS history),
      visible AS (
        SELECT l.id,l.author_user_id,l.rejected_source_id,l.created_at,d.version,
          coalesce(d.title,r.title) AS title,coalesce(d.body,r.body) AS body,
          CASE i.state WHEN 'ACTIVE' THEN 'UNDER_APPROVAL' ELSE coalesce(i.state,'DRAFT') END AS state,
          i.id AS instance_id,r.id AS revision_id,c.id AS step_id,
          EXISTS(SELECT 1 FROM workflow_version_nodes n WHERE n.id=c.version_node_id
                 AND n.parent_version_node_id IS NULL) AS root,
          e.user_id IS NOT NULL AS reviewer,
          (e.user_id IS NOT NULL AND w.mode IN ('OPEN','DRAINING')
            AND NOT EXISTS (SELECT 1 FROM workflow_pauses p WHERE p.workflow_id=w.id AND p.lifted_at IS NULL)
            AND NOT EXISTS (
              SELECT 1 FROM remaining rem
              WHERE rem.instance_id=i.id
                AND NOT EXISTS (SELECT 1 FROM eligible occ WHERE occ.version_node_id=rem.version_node_id)
            )) AS actionable,
          (i.state='REJECTED' AND (l.author_user_id=v.id OR origin.user_id IS NOT NULL)) AS correction,
          (v.history AND EXISTS (
            SELECT 1 FROM review_actions a WHERE a.instance_id=i.id AND a.actor_user_id=v.id
          )) AS historical
        FROM letters l CROSS JOIN viewer v
        LEFT JOIN letter_drafts d ON d.letter_id=l.id
        LEFT JOIN workflow_instances i ON i.letter_id=l.id
        LEFT JOIN workflow_versions version ON version.id=i.version_id
        LEFT JOIN workflows w ON w.id=version.workflow_id
        LEFT JOIN current_step c ON c.instance_id=i.id
        LEFT JOIN eligible e ON e.version_node_id=c.version_node_id AND e.user_id=v.id
        LEFT JOIN instance_steps first_step ON first_step.instance_id=i.id AND first_step.sequence_number=0
        LEFT JOIN workflow_version_nodes first_node ON first_node.id=first_step.version_node_id
        LEFT JOIN current_occupants origin ON origin.node_id=first_node.node_id AND origin.user_id=v.id
        LEFT JOIN LATERAL (
          SELECT id,title,body FROM letter_revisions WHERE letter_id=l.id AND i.id IS NOT NULL
          ORDER BY revision_number DESC LIMIT 1
        ) r ON true
        WHERE l.author_user_id=v.id OR e.user_id IS NOT NULL
          OR (i.state='REJECTED' AND origin.user_id IS NOT NULL)
          OR (v.history AND EXISTS (
            SELECT 1 FROM review_actions a WHERE a.instance_id=i.id AND a.actor_user_id=v.id
          ))
          OR EXISTS (
            SELECT 1 FROM instance_steps s JOIN outcome_acknowledgements a
              ON a.step_id=s.id AND a.state='OUTSTANDING'
            JOIN workflow_version_nodes vn ON vn.id=s.version_node_id
            JOIN current_occupants occ ON occ.node_id=vn.node_id AND occ.user_id=v.id
            WHERE s.instance_id=i.id
          )
      )
      """;

  public enum WorkKind {
    DRAFTS,
    REVIEWS,
    ACKNOWLEDGEMENTS
  }

  public record WorkItem(
      UUID id,
      UUID letterId,
      Instant createdAt,
      boolean actionable,
      boolean inherited,
      String restriction) {}

  public record WorkPage(
      List<WorkItem> items, int page, int size, long totalItems, long totalPages) {}

  public record WorkCounts(long drafts, long reviews, long acknowledgements) {}

  private static final String QUEUE =
      VISIBLE
          + """
      , work AS (
        SELECT z.id,z.id AS letter_id,d.updated_at AS created_at,?::boolean AS actionable,
          false AS inherited,'DRAFTS' AS kind,NULL::text AS restriction
        FROM visible z JOIN letter_drafts d ON d.letter_id=z.id CROSS JOIN viewer v
        WHERE z.state='DRAFT' AND z.author_user_id=v.id
        UNION ALL
        SELECT z.step_id,z.id,ready.ready_at,z.actionable,
          (occ.started_at>ready.ready_at AND NOT EXISTS(
            SELECT 1 FROM node_occupancies prior WHERE prior.node_id=vn.node_id AND prior.user_id=v.id
              AND prior.started_at<=ready.ready_at AND (prior.ended_at IS NULL OR prior.ended_at>ready.ready_at)
          )),'REVIEWS',
          CASE WHEN w.mode='CLOSED' THEN 'WORKFLOW_CLOSED'
               WHEN EXISTS(SELECT 1 FROM workflow_pauses p WHERE p.workflow_id=w.id AND p.lifted_at IS NULL) THEN 'WORKFLOW_PAUSED'
               WHEN NOT z.actionable THEN 'ROUTE_UNAVAILABLE' END
        FROM visible z JOIN instance_steps step ON step.id=z.step_id
        JOIN workflow_version_nodes vn ON vn.id=step.version_node_id
        JOIN workflows w ON w.id=vn.workflow_id
        CROSS JOIN viewer v
        JOIN node_occupancies occ ON occ.node_id=vn.node_id AND occ.user_id=v.id AND occ.ended_at IS NULL
        CROSS JOIN LATERAL (
          SELECT max(a.occurred_at) AS ready_at FROM review_actions a
          JOIN instance_steps predecessor ON predecessor.id=a.step_id
          WHERE a.instance_id=step.instance_id AND predecessor.sequence_number=step.sequence_number-1
        ) ready
        WHERE z.reviewer
        UNION ALL
      """
          + com.oas.server.workflow.execution.WorkflowExecution.OUTSTANDING_QUEUE
          + ") ";

  @Transactional
  public WorkCounts workCounts(Actor actor) {
    guard.acquire(false);
    var access = access(actor);
    return jdbc.queryForObject(
        QUEUE
            + """
        SELECT count(*) FILTER(WHERE kind='DRAFTS'),count(*) FILTER(WHERE kind='REVIEWS'),
          count(*) FILTER(WHERE kind='ACKNOWLEDGEMENTS') FROM work
        """,
        (rs, n) -> new WorkCounts(rs.getLong(1), rs.getLong(2), rs.getLong(3)),
        actor.id(),
        false,
        access.canCreate());
  }

  @Transactional
  public WorkPage work(Actor actor, WorkKind kind, int page, int size) {
    guard.acquire(false);
    if (kind == null || page < 0 || size < 1 || size > 100)
      throw new com.oas.server.common.InvalidInput("Invalid work queue filter");
    var access = access(actor);
    var args = new Object[] {actor.id(), false, access.canCreate(), kind.name()};
    long count =
        jdbc.queryForObject(QUEUE + "SELECT count(*) FROM work WHERE kind=?", Long.class, args);
    var items =
        jdbc.query(
            QUEUE
                + """
        SELECT id,letter_id,created_at,actionable,inherited,restriction FROM work
        WHERE kind=? ORDER BY created_at DESC,id LIMIT ? OFFSET ?
        """,
            (rs, n) ->
                new WorkItem(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getTimestamp(3).toInstant(),
                    rs.getBoolean(4),
                    rs.getBoolean(5),
                    rs.getString(6)),
            actor.id(),
            false,
            access.canCreate(),
            kind.name(),
            size,
            (long) page * size);
    return new WorkPage(items, page, size, count, (count + size - 1) / size);
  }

  private record Visible(
      UUID id,
      UUID author,
      UUID source,
      Instant createdAt,
      Long version,
      String title,
      String body,
      String state,
      UUID instance,
      UUID revision,
      UUID step,
      boolean root,
      boolean reviewer,
      boolean actionable,
      boolean correction) {}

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
  private final LetterAccessPolicy graphAccess;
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
    this.graphAccess = new LetterAccessPolicy(jdbc);
    this.transactions = new TransactionTemplate(manager);
  }

  public Detail create(Actor actor, String title, String body) {
    var content = new Content(title == null ? "" : title, body == null ? "" : body, List.of());
    return transactions.execute(
        status -> {
          guard.acquire(false);
          requireCreate(access(actor));
          return createDraft(actor, content, null);
        });
  }

  private Detail createDraft(Actor actor, Content content, UUID source) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO letters(id,author_user_id,rejected_source_id) VALUES(?,?,?)",
        id,
        actor.id(),
        source);
    jdbc.update(
        "INSERT INTO letter_drafts(letter_id,title,body) VALUES(?,?,?)",
        id,
        content.title(),
        content.body());
    attachDraft(id, content.attachmentIds());
    return detail(actor, access(actor), visible(actor, access(actor), id));
  }

  public Page list(Actor actor, View view, State state, String search, int page, int size) {
    if (page < 0 || size < 1 || size > 100 || (search != null && search.length() > 250))
      throw new com.oas.server.common.InvalidInput("Invalid pagination or search");
    return transactions.execute(
        status -> {
          guard.acquire(false);
          var access = access(actor);
          String filter =
              """
          FROM visible
          WHERE (?::text IS NULL OR state=?)
            AND position(lower(?) in lower(title))>0
          """
                  + switch (view) {
                    case mine -> " AND author_user_id=?";
                    case history -> " AND historical";
                    case accessible -> "";
                  };
          String stateName = state == null ? null : state.name();
          String term = search == null ? "" : search.strip();
          var parameters =
              new ArrayList<>(
                  java.util.Arrays.asList(
                      actor.id(), access.history(), stateName, stateName, term));
          if (view == View.mine) parameters.add(actor.id());
          long count =
              jdbc.queryForObject(
                  VISIBLE + "SELECT count(*) " + filter, Long.class, parameters.toArray());
          parameters.add(size);
          parameters.add((long) page * size);
          var items =
              jdbc.query(
                  VISIBLE
                      + "SELECT id,author_user_id,state,title,created_at,version "
                      + filter
                      + " ORDER BY created_at DESC,id LIMIT ? OFFSET ?",
                  (rs, n) ->
                      new Summary(
                          rs.getObject(1, UUID.class),
                          rs.getObject(2, UUID.class),
                          rs.getString(3),
                          rs.getString(4),
                          rs.getTimestamp(5).toInstant(),
                          rs.getObject(6, Long.class)),
                  parameters.toArray());
          return new Page(items, page, size, count, (count + size - 1) / size);
        });
  }

  public Detail get(Actor actor, UUID id) {
    return transactions.execute(
        status -> {
          if (isGraphLetter(id)) return graphDetail(actor, id);
          Access access = lockReadable(actor, id);
          return detail(actor, access, visible(actor, access, id));
        });
  }

  public boolean isGraphLetter(UUID letter) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM letters WHERE id=? AND workflow_id IS NOT NULL)",
            Boolean.class,
            letter));
  }

  private void lockGraphRead(UUID letter) {
    guard.acquire(false);
    lockLetter(letter, false);
  }

  private Detail graphDetail(Actor actor, UUID letter) {
    lockGraphRead(letter);
    var grant = graphAccess.visible(actor, letter, null);
    var metadata =
        jdbc.queryForObject(
            """
        SELECT l.author_user_id,l.created_at,i.id,l.workflow_id FROM letters l
        LEFT JOIN workflow_instances i ON i.letter_id=l.id WHERE l.id=?
        """,
            (rs, n) ->
                new GraphMetadata(
                    rs.getObject(1, UUID.class),
                    rs.getTimestamp(2).toInstant(),
                    rs.getObject(3, UUID.class),
                    rs.getObject(4, UUID.class)),
            letter);
    UUID revision = grant.revisionId();
    if (revision == null) {
      var draft = draft(actor, letter);
      return new Detail(
          letter,
          metadata.author(),
          "DRAFT",
          draft.title(),
          draft.body(),
          metadata.created(),
          draft.version(),
          attachments(letter, false),
          draftActions(actor),
          null,
          null,
          null,
          null,
          null,
          null,
          metadata.workflowId(),
          false);
    }
    var content = readRevision(letter, " AND id=?", revision).content();
    var responsibility = graphAccess.responsibility(actor, letter);
    String path = "/api/v1/letters/" + letter;
    return new Detail(
        letter,
        metadata.author(),
        grant.state(),
        content.title(),
        content.body(),
        metadata.created(),
        null,
        attachments(revision, true),
        responsibility.actions(),
        revision,
        metadata.instance(),
        responsibility.taskId(),
        null,
        path + "/revisions",
        path + "/history",
        metadata.workflowId(),
        responsibility.canEditForDecision());
  }

  private List<String> draftActions(Actor actor) {
    List<String> capabilities =
        jdbc.queryForList(
            "SELECT permission_key FROM effective_capabilities WHERE user_id=?",
            String.class,
            actor.id());
    var actions = new ArrayList<String>();
    if (capabilities.contains("letter.create") && capabilities.contains("letter.submit"))
      actions.add("SUBMIT");
    if (capabilities.contains("letter.edit")) actions.addAll(List.of("SAVE", "UPLOAD"));
    if (capabilities.contains("letter.delete_draft")) actions.add("DELETE");
    return List.copyOf(actions);
  }

  private record GraphMetadata(UUID author, Instant created, UUID instance, UUID workflowId) {}

  public record GraphEvent(
      UUID id, String action, UUID revisionId, UUID actorId, Instant occurredAt) {}

  public List<GraphEvent> graphHistory(Actor actor, UUID letter) {
    return transactions.execute(
        status -> {
          lockGraphRead(letter);
          return graphAccess.history(actor, letter);
        });
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public Revision readableGraphRevision(Actor actor, UUID letter, UUID revision) {
    if (revision == null) throw MediaProblem.missing();
    lockGraphRead(letter);
    graphAccess.visible(actor, letter, revision);
    return readRevision(letter, " AND id=?", revision);
  }

  private Access lockReadable(Actor actor, UUID id) {
    guard.acquire(false);
    var access = access(actor);
    jdbc.queryForObject(
        VISIBLE
            + "SELECT l.id FROM letters l JOIN visible v ON v.id=l.id WHERE l.id=? FOR SHARE OF l",
        UUID.class,
        actor.id(),
        access.history(),
        id);
    return access;
  }

  public Detail copy(Actor actor, UUID id, boolean correct) {
    return transactions.execute(
        status -> {
          var access = lockReadable(actor, id);
          var source = visible(actor, access, id);
          requireCreate(access);
          if (correct && !source.correction())
            throw new com.oas.server.common.ForbiddenOperation(
                "Correction requires responsibility for the rejected Letter");
          var files = source.revision() == null ? draftIds(id) : revisionIds(source.revision());
          checkFiles(actor, id, files, files);
          return createDraft(
              actor, new Content(source.title(), source.body(), files), correct ? id : null);
        });
  }

  private void attachDraft(UUID id, List<UUID> files) {
    for (int position = 0; position < files.size(); position++) {
      UUID file = files.get(position);
      jdbc.update(
          "INSERT INTO draft_files(letter_id,file_id,position) VALUES(?,?,?)", id, file, position);
      media.attached(file);
    }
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
          attachDraft(id, content.attachmentIds());
          var retained = new HashSet<>(content.attachmentIds());
          for (UUID removed : previous) if (!retained.contains(removed)) media.detached(removed);
          return detail(actor, access(actor), visible(actor, access(actor), id));
        });
  }

  /** Called in a short application transaction before any file row locks. */
  public Draft lockEditableDraft(Actor actor, UUID id) {
    guard.acquire(false);
    var access = access(actor);
    lockOwnedLetter(actor, id, true);
    Draft draft = draft(actor, id);
    if (!access.canCreate())
      throw new com.oas.server.common.ForbiddenOperation("Draft editing requires capability");
    return draft;
  }

  public MediaFiles.Download openCurrent(Actor actor, UUID id, UUID fileId) {
    return openAttachment(actor, id, null, fileId);
  }

  public MediaFiles.Download openRevision(Actor actor, UUID id, UUID revisionId, UUID fileId) {
    return openAttachment(actor, id, revisionId, fileId);
  }

  private MediaFiles.Download openAttachment(Actor actor, UUID id, UUID revisionId, UUID fileId) {
    return transactions.execute(
        status -> {
          UUID revision;
          if (isGraphLetter(id)) {
            lockGraphRead(id);
            revision = graphAccess.visible(actor, id, revisionId).revisionId();
          } else {
            var row = visible(actor, lockReadable(actor, id), id);
            if (revisionId != null && row.revision() == null) throw MediaProblem.missing();
            revision = revisionId == null ? row.revision() : revisionId;
          }
          boolean associated =
              revision == null
                  ? draftIds(id).contains(fileId)
                  : Boolean.TRUE.equals(
                      jdbc.queryForObject(
                          """
              SELECT EXISTS(SELECT 1 FROM revision_files f JOIN letter_revisions r ON r.id=f.revision_id
                            WHERE r.letter_id=? AND r.id=? AND f.file_id=?)
              """,
                          Boolean.class,
                          id,
                          revision,
                          fileId));
          if (!associated) throw MediaProblem.missing();
          return media.open(media.lock(fileId), true);
        });
  }

  public record RevisionSummary(UUID id, int revisionNumber, UUID createdBy, Instant createdAt) {}

  public record RevisionPage(
      List<RevisionSummary> items, int page, int size, long totalItems, long totalPages) {}

  public RevisionPage revisions(Actor actor, UUID id, int page, int size) {
    if (page < 0 || size < 1 || size > 100)
      throw new com.oas.server.common.InvalidInput("Invalid pagination");
    return transactions.execute(
        status -> {
          if (isGraphLetter(id)) {
            lockGraphRead(id);
            graphAccess.visible(actor, id, null);
            return graphAccess.revisions(actor, id, page, size);
          }
          var letter = visible(actor, lockReadable(actor, id), id);
          if (letter.revision() == null) return new RevisionPage(List.of(), page, size, 0, 0);
          long count =
              jdbc.queryForObject(
                  "SELECT count(*) FROM letter_revisions WHERE letter_id=?", Long.class, id);
          var rows =
              jdbc.query(
                  """
          SELECT id,revision_number,created_by,created_at FROM letter_revisions
          WHERE letter_id=? ORDER BY revision_number DESC LIMIT ? OFFSET ?
          """,
                  (rs, n) ->
                      new RevisionSummary(
                          rs.getObject(1, UUID.class),
                          rs.getInt(2),
                          rs.getObject(3, UUID.class),
                          rs.getTimestamp(4).toInstant()),
                  id,
                  size,
                  (long) page * size);
          return new RevisionPage(rows, page, size, count, (count + size - 1) / size);
        });
  }

  public record RevisionDetail(
      UUID id,
      int revisionNumber,
      String title,
      String body,
      UUID createdBy,
      Instant createdAt,
      @com.fasterxml.jackson.annotation.JsonRawValue String actorSnapshot,
      List<MediaFiles.Attachment> attachments) {}

  public RevisionDetail revision(Actor actor, UUID id, UUID revision) {
    return transactions.execute(
        status -> {
          if (isGraphLetter(id)) {
            lockGraphRead(id);
            graphAccess.visible(actor, id, revision);
          } else if (visible(actor, lockReadable(actor, id), id).revision() == null)
            throw MediaProblem.missing();
          var row = readRevision(id, " AND id=?", revision);
          if (row == null) throw MediaProblem.missing();
          return new RevisionDetail(
              row.id(),
              row.revisionNumber(),
              row.content().title(),
              row.content().body(),
              row.createdBy(),
              row.createdAt(),
              row.actorSnapshot(),
              attachments(revision, true));
        });
  }

  public void lockLetter(UUID id, boolean write) {
    try {
      jdbc.queryForObject(
          "SELECT id FROM letters WHERE id=? " + (write ? "FOR UPDATE" : "FOR SHARE"),
          UUID.class,
          id);
    } catch (EmptyResultDataAccessException missing) {
      throw MediaProblem.missing();
    }
  }

  public void requireReadable(Actor actor, UUID id) {
    try {
      jdbc.queryForObject(
          VISIBLE + "SELECT id FROM visible WHERE id=?",
          UUID.class,
          actor.id(),
          access(actor).history(),
          id);
    } catch (EmptyResultDataAccessException missing) {
      throw MediaProblem.missing();
    }
  }

  public void removeDraft(UUID id) {
    jdbc.update("DELETE FROM draft_files WHERE letter_id=?", id);
    jdbc.update("DELETE FROM letter_drafts WHERE letter_id=?", id);
  }

  /**
   * Submission coordinates the workflow lock, authorization, instance creation and draft removal.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public Revision snapshotInitial(Actor actor, UUID id, long expectedVersion, Instant time) {
    guard.acquire(false);
    requireCreate(access(actor));
    lockOwnedLetter(actor, id, true);
    if (latest(id) != null)
      throw new MediaProblem(
          HttpStatus.CONFLICT, "ALREADY_SUBMITTED", "The Letter was already submitted.");
    Draft draft = draft(actor, id);
    checkVersion(draft.version(), expectedVersion);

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
    checkFiles(actor, id, previous.content().attachmentIds(), content.attachmentIds());
    if (previous.content().equals(content)) return previous;
    return insertRevision(actor, id, previous.revisionNumber() + 1, content, time);
  }

  public record GraphDraft(UUID id, UUID workflowId, String title, String body, long version) {}

  @Transactional(propagation = Propagation.MANDATORY)
  public GraphDraft createGraphDraft(Actor actor, UUID workflow, Content content) {
    UUID letter = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO letters(id,author_user_id,workflow_id,creation_kind) VALUES (?,?,?,'HUMAN_DRAFT')",
        letter,
        actor.id(),
        workflow);
    jdbc.update(
        "INSERT INTO letter_drafts(letter_id,title,body) VALUES (?,?,?)",
        letter,
        content.title(),
        content.body());
    return new GraphDraft(letter, workflow, content.title(), content.body(), 0);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public GraphDraft createGraphResubmission(
      Actor actor, UUID workflow, UUID sourceLetter, Revision source, String policy) {
    var draft = createGraphDraft(actor, workflow, source.content());
    jdbc.update(
        """
        UPDATE letters SET source_letter_id=?,source_revision_id=?,source_relationship='RESUBMISSION'
        WHERE id=?
        """,
        sourceLetter,
        source.id(),
        draft.id());
    jdbc.update(
        "UPDATE letter_drafts SET resubmission_policy=? WHERE letter_id=?", policy, draft.id());
    attachDraft(draft.id(), source.content().attachmentIds());
    return draft;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void deleteGraphDraft(Actor actor, UUID letter, long expectedVersion) {
    Draft draft = draft(actor, letter);
    checkVersion(draft.version(), expectedVersion);
    var files = draftIds(letter);
    removeDraft(letter);
    for (UUID file : files) media.detached(file);
    jdbc.update(
        """
        UPDATE media_files SET upload_letter_id=NULL WHERE upload_letter_id=?
          AND upload_task_id IS NULL
        """,
        letter);
    jdbc.update("DELETE FROM letters WHERE id=?", letter);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public GraphDraft saveGraphDraft(
      Actor actor, UUID letter, UUID workflow, long expectedVersion, Content content) {
    Draft draft = draft(actor, letter);
    checkVersion(draft.version(), expectedVersion);
    List<UUID> previous = draftIds(letter);
    checkFiles(actor, letter, previous, content.attachmentIds());
    jdbc.update("DELETE FROM draft_files WHERE letter_id=?", letter);
    attachDraft(letter, content.attachmentIds());
    var retained = new HashSet<>(content.attachmentIds());
    for (UUID removed : previous) if (!retained.contains(removed)) media.detached(removed);
    jdbc.update(
        """
        UPDATE letter_drafts SET title=?,body=?,updated_at=clock_timestamp(),version=version+1
        WHERE letter_id=?
        """,
        content.title(),
        content.body(),
        letter);
    return new GraphDraft(letter, workflow, content.title(), content.body(), expectedVersion + 1);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public Revision snapshotGraphDraft(Actor actor, UUID letter, long expectedVersion) {
    Draft draft = draft(actor, letter);
    checkVersion(draft.version(), expectedVersion);
    var files = draftIds(letter);
    var content = new Content(draft.title(), draft.body(), files);
    content.requireReady();
    checkFiles(actor, letter, files, files);
    return insertRevision(actor, letter, 1, content, Instant.now());
  }

  /** The graph action has already verified the actor and locked the task and Letter. */
  @Transactional(propagation = Propagation.MANDATORY)
  public Revision snapshotGraphAction(
      Actor actor, UUID letter, UUID task, UUID expectedRevision, Content content, Instant time) {
    Revision previous = latest(letter);
    if (previous == null || !previous.id().equals(expectedRevision))
      throw new MediaProblem(
          HttpStatus.CONFLICT, "STALE_REVISION", "The Letter revision has changed.");
    if (content == null || previous.content().equals(content)) return previous;
    content.requireReady();
    checkFiles(actor, letter, previous.content().attachmentIds(), content.attachmentIds());
    for (UUID file : content.attachmentIds()) {
      if (previous.content().attachmentIds().contains(file)) continue;
      if (!Boolean.TRUE.equals(
          jdbc.queryForObject(
              """
          SELECT EXISTS(SELECT 1 FROM media_files
            WHERE id=? AND upload_task_id=? AND expected_revision_id=?)
          """,
              Boolean.class,
              file,
              task,
              expectedRevision))) throw MediaProblem.missing();
    }
    return insertRevision(actor, letter, previous.revisionNumber() + 1, content, time);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void commitGraphRevision(UUID letter, UUID revision, String outcome) {
    jdbc.update(
        """
        UPDATE letters SET current_revision_id=?,final_outcome=?,
          finalized_at=CASE WHEN ?::text IS NOT NULL THEN clock_timestamp() END
        WHERE id=? AND final_outcome IS NULL
        """,
        revision,
        outcome,
        outcome,
        letter);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void forkGraphRevision(
      UUID workflow, UUID parent, UUID sourceRevision, UUID actor, UUID letter, UUID revision) {
    jdbc.update(
        """
        INSERT INTO letters(id,author_user_id,workflow_id,creation_kind,source_letter_id,
          source_revision_id,source_relationship)
        VALUES (?,?,?,'SYSTEM_DERIVED',?,?,'DERIVED')
        """,
        letter,
        actor,
        workflow,
        parent,
        sourceRevision);
    jdbc.update(
        """
        INSERT INTO letter_revisions(id,letter_id,revision_number,title,body,created_by,actor_snapshot)
        SELECT ?,?,1,title,body,created_by,actor_snapshot FROM letter_revisions WHERE id=? AND letter_id=?
        """,
        revision,
        letter,
        sourceRevision,
        parent);
    jdbc.update(
        "INSERT INTO revision_files(revision_id,file_id,position) SELECT ?,file_id,position FROM revision_files WHERE revision_id=?",
        revision,
        sourceRevision);
    commitGraphRevision(letter, revision, null);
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
    try {
      jdbc.queryForObject(
          "SELECT id FROM letters WHERE id=? AND author_user_id=? "
              + (write ? "FOR UPDATE" : "FOR SHARE"),
          UUID.class,
          id,
          actor.id());
    } catch (EmptyResultDataAccessException missing) {
      throw MediaProblem.missing();
    }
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

  private Visible visible(Actor actor, Access access, UUID id) {
    try {
      return jdbc.queryForObject(
          VISIBLE + "SELECT * FROM visible WHERE id=?",
          (rs, n) ->
              new Visible(
                  rs.getObject("id", UUID.class),
                  rs.getObject("author_user_id", UUID.class),
                  rs.getObject("rejected_source_id", UUID.class),
                  rs.getTimestamp("created_at").toInstant(),
                  rs.getObject("version", Long.class),
                  rs.getString("title"),
                  rs.getString("body"),
                  rs.getString("state"),
                  rs.getObject("instance_id", UUID.class),
                  rs.getObject("revision_id", UUID.class),
                  rs.getObject("step_id", UUID.class),
                  rs.getBoolean("root"),
                  rs.getBoolean("reviewer"),
                  rs.getBoolean("actionable"),
                  rs.getBoolean("correction")),
          actor.id(),
          access.history(),
          id);
    } catch (EmptyResultDataAccessException missing) {
      throw MediaProblem.missing();
    }
  }

  private List<MediaFiles.Attachment> attachments(UUID id, boolean revision) {
    String association = revision ? "revision_files" : "draft_files";
    String key = revision ? "revision_id" : "letter_id";
    return jdbc.query(
        "SELECT f.* FROM "
            + association
            + " a JOIN media_files f ON f.id=a.file_id WHERE a."
            + key
            + "=? ORDER BY a.position",
        (rs, n) -> MediaFiles.attachment(rs),
        id);
  }

  private Detail detail(Actor actor, Access access, Visible row) {
    var actions = new ArrayList<String>();
    boolean draft = row.revision() == null;
    if (access.canCreate()) {
      actions.add("COPY");
      if (draft) {
        actions.addAll(List.of("EDIT_DRAFT", "UPLOAD"));
        if (access.canSubmit() && !row.title().isBlank() && !row.body().isBlank())
          actions.add("SUBMIT");
      }
      if (row.correction()) actions.add("CORRECT");
    }
    if (row.actionable()) {
      actions.add(row.root() ? "APPROVE" : "VERIFY");
      actions.add("REJECT");
      if (access.canEditReview()) actions.addAll(List.of("EDIT_REVIEW", "UPLOAD"));
    }
    UUID source = row.source();
    if (source != null) {
      try {
        visible(actor, access, source);
      } catch (MediaProblem missing) {
        if (!"RESOURCE_NOT_FOUND".equals(missing.code)) throw missing;
        source = null;
      }
    }
    String path = "/api/v1/letters/" + row.id();
    return new Detail(
        row.id(),
        row.author(),
        row.state(),
        row.title(),
        row.body(),
        row.createdAt(),
        row.version(),
        attachments(draft ? row.id() : row.revision(), !draft),
        List.copyOf(actions),
        row.revision(),
        row.instance(),
        row.reviewer() ? row.step() : null,
        source,
        draft ? null : path + "/revisions",
        draft ? null : path + "/history",
        null,
        !draft && row.reviewer() && access.canEditReview());
  }

  private static void requireCreate(Access access) {
    if (!access.canCreate())
      throw new com.oas.server.common.ForbiddenOperation("Letter creation requires capability");
  }

  public Access access(Actor actor) {
    return jdbc
        .query(
            """
        SELECT r.role_key,
          ARRAY(SELECT p.permission_key FROM permissions p
            WHERE EXISTS(SELECT 1 FROM role_grants rg WHERE rg.role_id=u.role_id AND rg.permission_id=p.id)
               OR EXISTS(SELECT 1 FROM individual_grants ig WHERE ig.user_id=u.id AND ig.permission_id=p.id))
        FROM users u JOIN roles r ON r.id=u.role_id JOIN organizational_units o ON o.id=u.unit_id
        WHERE u.id=? AND u.account_status='ACTIVE' AND NOT u.must_change_password
          AND u.credential_version=? AND r.active AND o.active
        """,
            (rs, n) -> {
              var grants = java.util.Arrays.asList((String[]) rs.getArray(2).getArray());
              return new Access(
                  grants.contains("letter.create"),
                  grants.contains("letter.submit"),
                  grants.contains("letter.edit_review"),
                  grants.contains("letter.read_history"),
                  rs.getString(1).equals("SUPER_USER"));
            },
            actor.id(),
            actor.credentialVersion())
        .stream()
        .findFirst()
        .orElseThrow(() -> new com.oas.server.common.ForbiddenOperation("Inactive actor"));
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

  public Revision latest(UUID letterId) {
    return readRevision(letterId, " ORDER BY revision_number DESC LIMIT 1");
  }

  private Revision readRevision(UUID letterId, String selection, Object... extra) {
    var args = new ArrayList<>();
    args.add(letterId);
    args.addAll(List.of(extra));
    var base =
        jdbc.query(
            """
        SELECT id,revision_number,title,body,created_by,created_at,actor_snapshot::text
        FROM letter_revisions WHERE letter_id=?
        """
                + selection,
            (rs, n) ->
                new Revision(
                    rs.getObject(1, UUID.class),
                    letterId,
                    rs.getInt(2),
                    new Content(rs.getString(3), rs.getString(4), List.of()),
                    rs.getObject(5, UUID.class),
                    rs.getTimestamp(6).toInstant(),
                    rs.getString(7)),
            args.toArray());
    if (base.isEmpty()) return null;
    Revision row = base.getFirst();
    var files = revisionIds(row.id());
    return new Revision(
        row.id(),
        letterId,
        row.revisionNumber(),
        new Content(row.content().title(), row.content().body(), files),
        row.createdBy(),
        row.createdAt(),
        row.actorSnapshot());
  }

  private List<UUID> revisionIds(UUID id) {
    return jdbc.queryForList(
        "SELECT file_id FROM revision_files WHERE revision_id=? ORDER BY position", UUID.class, id);
  }

  private Revision insertRevision(
      Actor actor, UUID letter, int number, Content content, Instant time) {
    UUID id = UUID.randomUUID();
    Revision revision;
    try {
      revision =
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
    } catch (EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Revision actor is unavailable", missing);
    }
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
