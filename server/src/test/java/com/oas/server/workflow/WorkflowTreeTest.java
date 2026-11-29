package com.oas.server.workflow;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkflowTreeTest {
  @Test
  void validatesRootCycleAndDistinctOccupants() {
    UUID role = UUID.randomUUID();
    UUID rootUser = UUID.randomUUID();
    UUID leafUser = UUID.randomUUID();
    var root = new WorkflowTree.Node("root", null, role, rootUser);
    var leaf = new WorkflowTree.Node("leaf", "root", role, leafUser);
    assertDoesNotThrow(() -> WorkflowTree.validate(List.of(root, leaf)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            WorkflowTree.validate(
                List.of(root, new WorkflowTree.Node("leaf", "leaf", role, leafUser))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            WorkflowTree.validate(
                List.of(root, new WorkflowTree.Node("leaf", "root", role, rootUser))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            WorkflowTree.validate(
                List.of(root, new WorkflowTree.Node("leaf", "missing", role, leafUser))));
  }
}
