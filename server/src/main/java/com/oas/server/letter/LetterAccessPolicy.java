package com.oas.server.letter;

import com.oas.server.media.MediaProblem;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Shared committed-revision grants for graph Letters. Call under the authorization guard. */
public final class LetterAccessPolicy {
  public record Grant(UUID revisionId, String state) {}

  /** Shared SQL projection. The first two bind parameters are user ID and credential version. */
  private static final String GRANTS =
      """
      WITH RECURSIVE principal AS (
        SELECT u.id,u.role_id,u.unit_id FROM users u JOIN live_accounts a ON a.id=u.id
        WHERE u.id=? AND a.credential_version=? AND NOT a.must_change_password
          AND u.principal_kind='ORDINARY'
      ), subject AS (
        SELECT s.* FROM principal s WHERE EXISTS(SELECT 1 FROM effective_capabilities p
          WHERE p.user_id=s.id AND p.permission_key='letter.read')
      ), resource AS (
        SELECT l.*,i.id AS instance_id,i.state AS instance_state,v.history_policy
        FROM letters l LEFT JOIN workflow_instances i ON i.letter_id=l.id
        LEFT JOIN workflow_versions v ON v.id=i.version_id
        WHERE l.workflow_id IS NOT NULL /* resource scope */
      ), context AS (
        SELECT r.*,s.id AS viewer,
          r.creation_kind='HUMAN_DRAFT' AND r.author_user_id=s.id AS creator,
          EXISTS(
            SELECT 1 FROM workflow_tasks t JOIN workflow_checkpoints c ON c.id=t.checkpoint_id
            JOIN workflow_staffing st ON st.checkpoint_id=c.id AND st.user_id=s.id AND st.ended_at IS NULL
            WHERE t.instance_id=r.instance_id AND t.state='PENDING' AND c.required_role_id=s.role_id
              AND (NOT c.editing_enabled OR EXISTS(
                  SELECT 1 FROM effective_capabilities p WHERE p.user_id=s.id AND p.permission_key='letter.edit'))
              AND NOT EXISTS(SELECT 1 FROM workflow_checkpoint_actions a WHERE a.checkpoint_id=c.id
                AND NOT EXISTS(SELECT 1 FROM effective_capabilities p WHERE p.user_id=s.id
                  AND p.permission_key='letter.'||lower(a.action_kind)))) AS reviewer,
          COALESCE(r.final_outcome,CASE WHEN r.instance_state='TERMINATED' THEN 'TERMINATED'
            WHEN r.instance_id IS NOT NULL THEN 'ACTIVE' ELSE 'DRAFT' END) AS visible_state
        FROM resource r CROSS JOIN subject s
      ), participant AS (
        SELECT p.letter_id,p.received_revision_id,p.committed_revision_id
        FROM context c JOIN letter_participation p ON p.letter_id=c.id AND p.user_id=c.viewer
      ), deliveries AS (
        SELECT d.letter_id,d.source_revision_id,d.source_status,w.reference_mode,w.delivered_at,d.id
        FROM context c JOIN workflow_dispatches d ON d.letter_id=c.id
        JOIN workflow_deliveries w ON w.dispatch_id=d.id AND w.reference_mode IS NOT NULL
        JOIN workflow_delivery_recipients p ON p.dispatch_id=d.id
          AND p.user_id=c.viewer AND p.outcome='DELIVERED'
        WHERE d.state='COMPLETED'
      ), grants AS (
        SELECT c.id AS letter_id,r.id AS revision_id,c.visible_state,2 AS priority,
          NULL::timestamptz AS delivered_at
        FROM context c JOIN letter_revisions r ON r.letter_id=c.id
        WHERE c.creator
          OR (c.reviewer AND r.id=c.current_revision_id)
          OR (c.history_policy='FULL_COMMITTED_HISTORY' AND (c.reviewer OR EXISTS(
            SELECT 1 FROM participant p WHERE p.letter_id=c.id)))
          OR EXISTS(SELECT 1 FROM participant p WHERE p.letter_id=c.id
            AND r.id IN (p.received_revision_id,p.committed_revision_id))
        UNION ALL
        SELECT c.id,c.current_revision_id,c.visible_state,1,'infinity'::timestamptz FROM context c
        WHERE c.current_revision_id IS NOT NULL AND EXISTS(
          SELECT 1 FROM deliveries d WHERE d.letter_id=c.id AND d.reference_mode='LIVE')
        UNION ALL
        SELECT d.letter_id,d.source_revision_id,d.source_status,1,d.delivered_at FROM deliveries d
        UNION ALL
        SELECT c.id,NULL::uuid,c.visible_state,2,NULL::timestamptz FROM context c
        WHERE c.creator AND c.current_revision_id IS NULL
          AND EXISTS(SELECT 1 FROM letter_drafts d WHERE d.letter_id=c.id)
      ), visible AS (
        SELECT DISTINCT ON (g.letter_id,g.revision_id) g.letter_id,g.revision_id,g.visible_state
        FROM grants g ORDER BY g.letter_id,g.revision_id,g.priority DESC,
          g.delivered_at DESC NULLS LAST,g.visible_state
      ), visible_letters AS (
        SELECT DISTINCT ON (c.id) c.id,c.workflow_id,c.author_user_id,c.creation_kind,c.created_at,
          c.instance_id,c.creator,c.reviewer,v.revision_id,v.visible_state,
          COALESCE(r.title,d.title) AS title,
          COALESCE(r.created_at,d.updated_at,c.created_at) AS updated_at,d.version AS draft_version,
          EXISTS(SELECT 1 FROM participant p WHERE p.letter_id=c.id) AS reviewed,
          EXISTS(SELECT 1 FROM deliveries x WHERE x.letter_id=c.id) AS received
        FROM context c JOIN visible v ON v.letter_id=c.id
        LEFT JOIN letter_revisions r ON r.id=v.revision_id
        LEFT JOIN letter_drafts d ON d.letter_id=c.id AND v.revision_id IS NULL
        ORDER BY c.id,r.revision_number DESC NULLS LAST
      )
      """;

  public static String visibleCtes() {
    return GRANTS.replace("/* resource scope */", "");
  }

  private static String singleLetterCtes() {
    return GRANTS.replace("/* resource scope */", "AND l.id=?");
  }

  private final JdbcTemplate jdbc;

  public LetterAccessPolicy(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public Grant visible(LetterService.Actor actor, UUID letter, UUID revision) {
    String filter = revision == null ? "" : "WHERE v.revision_id=?";
    Object[] args =
        revision == null
            ? new Object[] {actor.id(), actor.credentialVersion(), letter}
            : new Object[] {actor.id(), actor.credentialVersion(), letter, revision};
    return jdbc
        .query(
            singleLetterCtes()
                + """
        SELECT v.revision_id,v.visible_state FROM visible v LEFT JOIN letter_revisions r ON r.id=v.revision_id
        """
                + filter
                + " ORDER BY r.revision_number DESC NULLS LAST LIMIT 1",
            (rs, n) -> new Grant(rs.getObject(1, UUID.class), rs.getString(2)),
            args)
        .stream()
        .findFirst()
        .orElseThrow(MediaProblem::missing);
  }

  public record Responsibility(UUID taskId, List<String> actions, boolean canEditForDecision) {}

  public Responsibility responsibility(LetterService.Actor actor, UUID letter) {
    return jdbc
        .query(
            singleLetterCtes()
                + """
        SELECT t.id,ck.editing_enabled,ARRAY(SELECT a.action_kind FROM workflow_checkpoint_actions a
          WHERE a.checkpoint_id=t.checkpoint_id ORDER BY a.action_kind)
        FROM context c JOIN workflow_tasks t ON t.instance_id=c.instance_id AND t.state='PENDING'
        JOIN workflow_checkpoints ck ON ck.id=t.checkpoint_id
        JOIN workflows w ON w.id=c.workflow_id
        JOIN workflow_versions v ON v.id=t.version_id
        WHERE c.reviewer AND EXISTS (
          SELECT 1 FROM principal p JOIN workflow_staffing st
            ON st.user_id=p.id AND st.checkpoint_id=ck.id AND st.ended_at IS NULL
          WHERE ck.required_role_id=p.role_id
            AND (NOT ck.editing_enabled OR EXISTS (SELECT 1 FROM effective_capabilities cap
              WHERE cap.user_id=p.id AND cap.permission_key='letter.edit'))
            AND NOT EXISTS (SELECT 1 FROM workflow_checkpoint_actions a WHERE a.checkpoint_id=ck.id
              AND NOT EXISTS (SELECT 1 FROM effective_capabilities cap WHERE cap.user_id=p.id
                AND cap.permission_key='letter.'||lower(a.action_kind))))
          AND w.suspended_at IS NULL AND w.terminated_at IS NULL
          AND v.lifecycle='PUBLISHED' AND v.suspended_at IS NULL
        """,
            (rs, n) ->
                new Responsibility(
                    rs.getObject(1, UUID.class),
                    List.of((String[]) rs.getArray(3).getArray()),
                    rs.getBoolean(2)),
            actor.id(),
            actor.credentialVersion(),
            letter)
        .stream()
        .findFirst()
        .orElse(new Responsibility(null, List.of(), false));
  }

  public List<LetterService.GraphEvent> history(LetterService.Actor actor, UUID letter) {
    visible(actor, letter, null);
    return jdbc.query(
        singleLetterCtes()
            + """
        SELECT a.id,a.action_kind,a.revision_id,a.actor_user_id,a.occurred_at
        FROM visible v JOIN review_actions a ON a.revision_id=v.revision_id AND a.letter_id=v.letter_id
        WHERE a.letter_id=? AND a.task_id IS NOT NULL
          AND EXISTS(SELECT 1 FROM context c WHERE c.creator OR c.reviewer
            OR a.actor_user_id=c.viewer
            OR (c.history_policy='FULL_COMMITTED_HISTORY' AND EXISTS(SELECT 1 FROM participant)))
        ORDER BY a.occurred_at,a.id
        """,
        (rs, n) ->
            new LetterService.GraphEvent(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class),
                rs.getTimestamp(5).toInstant()),
        actor.id(),
        actor.credentialVersion(),
        letter,
        letter);
  }

  public LetterService.RevisionPage revisions(
      LetterService.Actor actor, UUID letter, int page, int size) {
    long count =
        jdbc.queryForObject(
            singleLetterCtes() + "SELECT count(revision_id) FROM visible",
            Long.class,
            actor.id(),
            actor.credentialVersion(),
            letter);
    List<LetterService.RevisionSummary> rows =
        jdbc.query(
            singleLetterCtes()
                + """
        SELECT r.id,r.revision_number,r.created_by,r.created_at
        FROM visible v JOIN letter_revisions r ON r.id=v.revision_id
        ORDER BY r.revision_number DESC LIMIT ? OFFSET ?
        """,
            (rs, n) ->
                new LetterService.RevisionSummary(
                    rs.getObject(1, UUID.class),
                    rs.getInt(2),
                    rs.getObject(3, UUID.class),
                    rs.getTimestamp(4).toInstant()),
            actor.id(),
            actor.credentialVersion(),
            letter,
            size,
            (long) page * size);
    return new LetterService.RevisionPage(rows, page, size, count, (count + size - 1) / size);
  }
}
