package com.oas.server.workflow;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Administrative identity metadata; this catalogue never creates a personal Letter grant. */
@Service
public class WorkflowCatalogue {
  @io.swagger.v3.oas.annotations.media.Schema(name = "WorkflowCatalogueItem")
  public record Item(
      UUID id,
      String name,
      UUID currentVersionId,
      String mode,
      boolean suspended,
      boolean terminated,
      long version) {}

  private static final String ACTOR =
      """
      WITH actor AS (
        SELECT u.id,u.principal_kind,COALESCE(s.mode,'SELECTED_WORKFLOWS') AS workflow_mode
        FROM users u JOIN live_accounts a ON a.id=u.id
        LEFT JOIN user_workflow_scopes s ON s.user_id=u.id
        WHERE u.id=? AND a.credential_version=? AND NOT a.must_change_password
          AND (u.principal_kind='SUPER_USER' OR EXISTS(SELECT 1 FROM effective_capabilities p
            WHERE p.user_id=u.id AND p.permission_key='workflow.read_config'))
      )
      """;

  private static final String SCOPE =
      """
      FROM workflows w CROSS JOIN actor a
      WHERE (a.principal_kind='SUPER_USER' OR a.workflow_mode='ALL_WORKFLOWS'
        OR EXISTS(SELECT 1 FROM user_workflow_scope_items s WHERE s.user_id=a.id AND s.workflow_id=w.id))
        AND w.name ILIKE ? ESCAPE '!'
      """;

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;

  public WorkflowCatalogue(JdbcTemplate jdbc, AuthorizationGuard guard) {
    this.jdbc = jdbc;
    this.guard = guard;
  }

  @Transactional
  public PageResult<Item> list(UUID actor, int credentialVersion, ListQuery query, String sort) {
    guard.acquire(false);
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            ACTOR + "SELECT EXISTS(SELECT 1 FROM actor)", Boolean.class, actor, credentialVersion)))
      throw new com.oas.server.common.ForbiddenOperation("Workflow configuration read required");
    var args = new ArrayList<Object>(List.of(actor, credentialVersion, query.literalSubstring()));
    long total =
        jdbc.queryForObject(ACTOR + "SELECT count(*) " + SCOPE, Long.class, args.toArray());
    String order =
        query.orderBy(sort, Map.of("name", "w.name", "createdAt", "w.created_at"), "w.id");
    args.add(query.size());
    args.add(query.offset());
    var items =
        jdbc.query(
            ACTOR
                + """
        SELECT w.id,w.name,w.current_version_id,w.mode,
          w.suspended_at IS NOT NULL AS suspended,w.terminated_at IS NOT NULL AS terminated,w.version
        """
                + SCOPE
                + " ORDER BY "
                + order
                + " LIMIT ? OFFSET ?",
            (rs, n) ->
                new Item(
                    rs.getObject("id", UUID.class),
                    rs.getString("name"),
                    rs.getObject("current_version_id", UUID.class),
                    rs.getString("mode"),
                    rs.getBoolean("suspended"),
                    rs.getBoolean("terminated"),
                    rs.getLong("version")),
            args.toArray());
    return PageResult.of(items, query, total);
  }
}
