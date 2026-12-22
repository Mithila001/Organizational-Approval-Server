package com.oas.server.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.oas.server.workflow.definition.WorkflowEligibility;
import com.oas.server.workflow.definition.WorkflowGraph.Action;
import com.oas.server.workflow.definition.WorkflowGraph.Type;
import com.oas.server.workflow.validation.AuthorityChangeSet.Actor;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkflowEligibilityTest {
  @Test
  void aSharedTaskRequiresEachOccupantToHoldEveryCapabilityAndMatchItsRole() {
    UUID role = UUID.randomUUID();
    var required =
        WorkflowEligibility.requiredCapabilities(
            Type.HUMAN, Set.of(Action.APPROVE, Action.REJECT), true);

    assertThat(
            WorkflowEligibility.eligible(
                role, required, actor(role, Set.of("letter.read", "letter.approve"))))
        .isFalse();
    assertThat(
            WorkflowEligibility.eligible(
                role, required, actor(role, Set.of("letter.read", "letter.reject", "letter.edit"))))
        .isFalse();
    assertThat(WorkflowEligibility.eligible(role, required, actor(UUID.randomUUID(), required)))
        .isFalse();
    assertThat(WorkflowEligibility.eligible(role, required, actor(role, required))).isTrue();
  }

  private static Actor actor(UUID role, Set<String> capabilities) {
    return new Actor(UUID.randomUUID(), true, true, role, UUID.randomUUID(), capabilities);
  }
}
