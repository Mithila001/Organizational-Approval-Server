package com.oas.server.workflow;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class WorkflowTree {
  public record Node(
      String clientKey,
      String parentClientKey,
      UUID requiredRoleId,
      UUID occupantUserId,
      UUID nodeId) {
    public Node(
        String clientKey, String parentClientKey, UUID requiredRoleId, UUID occupantUserId) {
      this(clientKey, parentClientKey, requiredRoleId, occupantUserId, null);
    }
  }

  private WorkflowTree() {}

  public static void validate(List<Node> nodes) {
    if (nodes == null || nodes.isEmpty())
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.TREE_EMPTY);
    Map<String, Node> byKey = new HashMap<>();
    Set<UUID> occupants = new HashSet<>();
    int roots = 0;
    for (Node node : nodes) {
      if (node == null
          || node.clientKey() == null
          || node.clientKey().isBlank()
          || node.requiredRoleId() == null
          || node.occupantUserId() == null
          || byKey.putIfAbsent(node.clientKey(), node) != null
          || !occupants.add(node.occupantUserId()))
        throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.TREE_INVALID);
      if (node.parentClientKey() == null) roots++;
    }
    if (roots != 1)
      throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.TREE_ROOT_COUNT);
    for (Node node : nodes) {
      Set<String> path = new HashSet<>();
      Node cursor = node;
      while (cursor != null) {
        if (!path.add(cursor.clientKey()))
          throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.TREE_CYCLE);
        String parent = cursor.parentClientKey();
        if (parent == null) break;
        cursor = byKey.get(parent);
        if (cursor == null)
          throw new com.oas.server.common.InvalidInput(WorkflowInputErrors.TREE_PARENT_UNKNOWN);
      }
    }
  }
}
