package com.oas.server.workflow;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class WorkflowMembershipReader {
  public record RouteNode(
      UUID versionNodeId, UUID nodeId, UUID requiredRoleId, UUID occupantUserId) {}

  private final JdbcTemplate jdbc;

  public WorkflowMembershipReader(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public List<Map<String, Object>> activeMemberships(UUID user) {
    return jdbc.query(
        "SELECT membership.workflow_id,membership.node_id,membership.role_key FROM (SELECT no.workflow_id,no.node_id,r.role_key FROM node_occupancies no JOIN workflow_version_nodes vn ON vn.node_id=no.node_id AND vn.workflow_id=no.workflow_id JOIN workflow_versions v ON v.id=vn.version_id AND v.ended_at IS NULL JOIN roles r ON r.id=vn.required_role_id WHERE no.user_id=? AND no.ended_at IS NULL UNION SELECT no.workflow_id,no.node_id,r.role_key FROM node_occupancies no JOIN workflow_version_nodes vn ON vn.node_id=no.node_id AND vn.workflow_id=no.workflow_id JOIN instance_steps st ON st.version_node_id=vn.id JOIN workflow_instances wi ON wi.id=st.instance_id AND wi.version_id=vn.version_id AND wi.state='ACTIVE' JOIN roles r ON r.id=vn.required_role_id WHERE no.user_id=? AND no.ended_at IS NULL) membership ORDER BY membership.workflow_id,membership.node_id,membership.role_key",
        (rs, n) ->
            Map.<String, Object>of(
                "workflowId",
                rs.getObject("workflow_id", UUID.class),
                "nodeId",
                rs.getObject("node_id", UUID.class),
                "requiredRole",
                rs.getString("role_key")),
        user,
        user);
  }

  public void lockCurrentWorkflows(UUID user) {
    jdbc.query(
        "SELECT id FROM workflows WHERE id IN (SELECT workflow_id FROM node_occupancies WHERE user_id=? AND ended_at IS NULL) ORDER BY id FOR UPDATE",
        (rs, n) -> rs.getObject(1, UUID.class),
        user);
  }

  public void lockCurrentWorkflowsForRole(UUID role) {
    jdbc.query(
        "SELECT id FROM workflows WHERE id IN (SELECT no.workflow_id FROM node_occupancies no JOIN users u ON u.id=no.user_id WHERE u.role_id=? AND no.ended_at IS NULL) ORDER BY id FOR UPDATE",
        (rs, n) -> rs.getObject(1, UUID.class),
        role);
  }

  public List<RouteNode> routeToRoot(UUID versionId, UUID nodeId) {
    return jdbc.query(
        "WITH RECURSIVE route AS (SELECT id,node_id,parent_version_node_id,required_role_id,workflow_id,version_id,0 AS depth FROM workflow_version_nodes WHERE version_id=? AND node_id=? UNION ALL SELECT p.id,p.node_id,p.parent_version_node_id,p.required_role_id,p.workflow_id,p.version_id,r.depth+1 FROM route r JOIN workflow_version_nodes p ON p.id=r.parent_version_node_id AND p.version_id=r.version_id) SELECT r.id,r.node_id,r.required_role_id,o.user_id FROM route r LEFT JOIN node_occupancies o ON o.node_id=r.node_id AND o.workflow_id=r.workflow_id AND o.ended_at IS NULL ORDER BY r.depth",
        (rs, n) ->
            new RouteNode(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class)),
        versionId,
        nodeId);
  }
}
