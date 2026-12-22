package com.oas.server.workflow.definition;

import com.oas.server.workflow.validation.AuthorityChangeSet.Actor;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class WorkflowEligibility {
  private WorkflowEligibility() {}

  public static Set<String> requiredCapabilities(
      WorkflowGraph.Type type, Set<WorkflowGraph.Action> actions, boolean editingEnabled) {
    Set<String> required = new HashSet<>();
    required.add("letter.read");
    if (type == WorkflowGraph.Type.ENTRY) required.add("letter.create");
    if (editingEnabled) required.add("letter.edit");
    for (var action : actions) required.add("letter." + action.name().toLowerCase(Locale.ROOT));
    return Set.copyOf(required);
  }

  public static boolean eligible(UUID roleId, Set<String> required, Actor actor) {
    return actor.ordinary()
        && actor.available()
        && roleId != null
        && roleId.equals(actor.roleId())
        && actor.capabilities().containsAll(required);
  }
}
