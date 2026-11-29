package com.oas.server.workflow.execution;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class WorkflowExecutionReader {
  public static final String UNCOMPLETED_STEPS =
      """
      SELECT s.id,s.instance_id,s.version_node_id,s.sequence_number
      FROM instance_steps s JOIN workflow_instances i ON i.id=s.instance_id AND i.state='ACTIVE'
      WHERE s.sequence_number>0 AND NOT EXISTS (SELECT 1 FROM review_actions a WHERE a.step_id=s.id)
      """;

  public static final String CURRENT_STEP =
      """
      SELECT DISTINCT ON (instance_id) id,instance_id,version_node_id FROM (
      """
          + UNCOMPLETED_STEPS
          + """
      ) remaining ORDER BY instance_id,sequence_number
      """;
  private final JdbcTemplate jdbc;

  public WorkflowExecutionReader(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public long unfinishedInstances(UUID workflowId) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM workflow_instances i JOIN workflow_versions v ON v.id=i.version_id WHERE v.workflow_id=? AND i.state='ACTIVE'",
        Long.class,
        workflowId);
  }

  public boolean hasUnfinishedDependency(UUID workflowId, UUID nodeId) {
    return jdbc.queryForObject(
            "SELECT count(*) FROM workflow_instances i JOIN instance_steps s ON s.instance_id=i.id JOIN workflow_version_nodes n ON n.id=s.version_node_id WHERE n.workflow_id=? AND n.node_id=? AND i.state='ACTIVE' AND NOT EXISTS (SELECT 1 FROM review_actions a WHERE a.step_id=s.id AND a.action_kind IN ('SUBMIT','VERIFY','APPROVE','REJECT','AUTO_APPROVE'))",
            Long.class,
            workflowId,
            nodeId)
        > 0;
  }

  public java.util.List<UUID> remainingVersionNodes(UUID instanceId) {
    return jdbc.query(
        "SELECT version_node_id FROM ("
            + UNCOMPLETED_STEPS
            + ") remaining WHERE instance_id=? ORDER BY sequence_number",
        (rs, n) -> rs.getObject(1, UUID.class),
        instanceId);
  }
}
