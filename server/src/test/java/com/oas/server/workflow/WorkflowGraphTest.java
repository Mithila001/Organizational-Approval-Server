package com.oas.server.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oas.server.workflow.definition.WorkflowGraph;
import com.oas.server.workflow.definition.WorkflowGraph.Action;
import com.oas.server.workflow.definition.WorkflowGraph.Checkpoint;
import com.oas.server.workflow.definition.WorkflowGraph.Edge;
import com.oas.server.workflow.definition.WorkflowGraph.RouteKey;
import com.oas.server.workflow.definition.WorkflowGraph.Signal;
import com.oas.server.workflow.definition.WorkflowGraph.Type;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorkflowGraphTest {
  @Test
  void workflowDiagnosticsHaveSpecificTitlesAndConfigurationTargets() {
    var diagnostic =
        new com.oas.server.workflow.definition.WorkflowDefinitions.Diagnostic(
            "INVALID_CHECKPOINT_SETTINGS",
            "ERROR",
            "Check this checkpoint setting.",
            Map.of("checkpoint", "review", "field", "nodes[1].editingEnabled"));
    assertThat(diagnostic.title()).isEqualTo("Checkpoint settings are incompatible");
    assertThat(diagnostic.targets())
        .containsExactly(
            new com.oas.server.workflow.definition.WorkflowDefinitions.DiagnosticTarget(
                "CHECKPOINT", "review", null, null),
            new com.oas.server.workflow.definition.WorkflowDefinitions.DiagnosticTarget(
                "CONFIGURATION", "nodes[1].editingEnabled", null, null));
  }

  @Test
  void edgeDiagnosticsNameTheKnownFailureAndTargetConnection() {
    var diagnostic =
        new com.oas.server.workflow.definition.WorkflowDefinitions.Diagnostic(
            "UNKNOWN_EDGE_ENDPOINT",
            "ERROR",
            "Choose source and destination checkpoints in this definition.",
            Map.of("field", "edges[2]", "edge", "handoff"));

    assertThat(diagnostic.title()).isEqualTo("Connection endpoint is unavailable");
    assertThat(diagnostic.targets())
        .containsExactly(
            new com.oas.server.workflow.definition.WorkflowDefinitions.DiagnosticTarget(
                "EDGE", "handoff", null, null),
            new com.oas.server.workflow.definition.WorkflowDefinitions.DiagnosticTarget(
                "CONFIGURATION", "edges[2]", null, null));
  }

  @Test
  void duplicateCheckpointDiagnosticsTargetBothSubmittedKeys() {
    var diagnostic =
        new com.oas.server.workflow.definition.WorkflowDefinitions.Diagnostic(
            "DUPLICATE_CHECKPOINT",
            "ERROR",
            "Check checkpoint names, types and unique identities.",
            Map.of(
                "checkpoint",
                "review",
                "fields",
                List.of("nodes[1].checkpoint.key", "nodes[3].checkpoint.key")));

    assertThat(diagnostic.targets())
        .containsExactly(
            new com.oas.server.workflow.definition.WorkflowDefinitions.DiagnosticTarget(
                "CHECKPOINT", "review", null, null),
            new com.oas.server.workflow.definition.WorkflowDefinitions.DiagnosticTarget(
                "CONFIGURATION", "nodes[1].checkpoint.key", null, null),
            new com.oas.server.workflow.definition.WorkflowDefinitions.DiagnosticTarget(
                "CONFIGURATION", "nodes[3].checkpoint.key", null, null));
  }

  @Test
  void reportsIndependentMissingRoutesInStableOrder() {
    var checkpoints =
        List.of(
            new Checkpoint("first", Type.ENTRY, Set.of(Action.SUBMIT), 0),
            new Checkpoint("second", Type.ENTRY, Set.of(Action.SUBMIT), 0));
    var failure =
        org.junit.jupiter.api.Assertions.assertThrows(
            WorkflowGraph.GraphProblem.class,
            () -> new WorkflowGraph(checkpoints, List.of(), Map.of()));
    assertThat(failure.problems())
        .extracting(problem -> problem.references().get("checkpoint"))
        .containsExactly("first", "second");
    assertThat(failure.problems())
        .extracting(problem -> problem.references().get("field"))
        .containsExactly("primaryRoutes", "primaryRoutes");
  }

  @Test
  void acceptsAWorkflowAtTheCheckpointLimit() {
    var checkpoints = new java.util.ArrayList<Checkpoint>();
    var routes = new java.util.ArrayList<Edge>();
    var primary = new java.util.HashMap<RouteKey, String>();
    checkpoints.add(new Checkpoint("n0", Type.ENTRY, Set.of(Action.SUBMIT), 0));
    for (int i = 1; i < 99; i++)
      checkpoints.add(new Checkpoint("n" + i, Type.HUMAN, Set.of(Action.VERIFY), 0));
    checkpoints.add(new Checkpoint("n99", Type.END, Set.of(), 0));
    for (int i = 0; i < 99; i++) {
      var signal = i == 0 ? Signal.SUBMITTED : Signal.VERIFIED;
      var source = "n" + i;
      var edge = "e" + i;
      routes.add(new Edge(edge, source, "n" + (i + 1), Set.of(signal)));
      primary.put(new RouteKey(source, signal), edge);
    }
    assertThat(
            new WorkflowGraph(checkpoints, routes, primary)
                .transition("n98", Signal.VERIFIED)
                .continuing())
        .isEqualTo(routes.getLast());
  }

  private final RouteKey entry = new RouteKey("entry", Signal.SUBMITTED);
  private final RouteKey review = new RouteKey("review", Signal.APPROVED);
  private final List<Checkpoint> nodes =
      List.of(
          new Checkpoint("entry", Type.ENTRY, Set.of(Action.SUBMIT), 0),
          new Checkpoint("review", Type.HUMAN, Set.of(Action.APPROVE), 0),
          new Checkpoint("end", Type.END, Set.of(), 0),
          new Checkpoint("receipt", Type.PASSIVE_DELIVERY, Set.of(), 3));
  private final List<Edge> edges =
      List.of(
          new Edge("derive", "entry", "review", Set.of(Signal.SUBMITTED)),
          new Edge("deliver", "entry", "receipt", Set.of(Signal.SUBMITTED)),
          new Edge("finish", "entry", "end", Set.of(Signal.SUBMITTED)),
          new Edge("approve", "review", "end", Set.of(Signal.APPROVED)));

  @Test
  void explicitEndCanContinueTheOriginalWhileDerivingAndDelivering() {
    var graph = new WorkflowGraph(nodes, edges, Map.of(entry, "finish", review, "approve"));
    var plan = graph.transition("entry", Signal.SUBMITTED);

    assertThat(plan.continuing()).isEqualTo(edges.get(2));
    assertThat(plan.derivations()).containsExactly(edges.get(0));
    assertThat(plan.deliveries()).containsExactly(edges.get(1));
    assertThat(graph.workload()).isEqualTo(new WorkflowGraph.Workload(2, 3));
  }

  @Test
  void rejectsAnEndWithoutItsOwnContinuingLetter() {
    assertThatThrownBy(
            () -> new WorkflowGraph(nodes, edges, Map.of(entry, "derive", review, "approve")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("SECONDARY_END");
    var failure =
        org.junit.jupiter.api.Assertions.assertThrows(
            WorkflowGraph.GraphProblem.class,
            () -> new WorkflowGraph(nodes, edges, Map.of(entry, "derive")));
    assertThat(failure.problems())
        .extracting(Throwable::getMessage)
        .containsExactly("SECONDARY_END", "SECONDARY_END", "MISSING_PRIMARY");
  }

  @Test
  void rejectsCycleAndUnreachableCheckpoints() {
    var cycleNodes =
        List.of(
            new Checkpoint("entry", Type.ENTRY, Set.of(Action.SUBMIT), 0),
            new Checkpoint("a", Type.HUMAN, Set.of(Action.VERIFY), 0),
            new Checkpoint("b", Type.HUMAN, Set.of(Action.VERIFY), 0));
    var cycleEdges =
        List.of(
            new Edge("start", "entry", "a", Set.of(Signal.SUBMITTED)),
            new Edge("next", "a", "b", Set.of(Signal.VERIFIED)),
            new Edge("back", "b", "a", Set.of(Signal.VERIFIED)));
    var cycle =
        org.junit.jupiter.api.Assertions.assertThrows(
            WorkflowGraph.GraphProblem.class,
            () ->
                new WorkflowGraph(
                    cycleNodes,
                    cycleEdges,
                    Map.of(
                        entry,
                        "start",
                        new RouteKey("a", Signal.VERIFIED),
                        "next",
                        new RouteKey("b", Signal.VERIFIED),
                        "back")));
    assertThat(cycle.getMessage()).isEqualTo("CYCLE");
    assertThat(cycle.references().get("checkpoints")).isEqualTo(List.of("a", "b"));
    var withUnused = new java.util.ArrayList<>(nodes);
    withUnused.add(new Checkpoint("unused", Type.END, Set.of(), 0));
    assertThatThrownBy(
            () -> new WorkflowGraph(withUnused, edges, Map.of(entry, "finish", review, "approve")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("UNREACHABLE_CHECKPOINT");
  }

  @Test
  void rejectsExcessiveNestedDerivationsUsingSaturatedWorkload() {
    var checkpoints = new java.util.ArrayList<Checkpoint>();
    var links = new java.util.ArrayList<Edge>();
    var routes = new java.util.HashMap<RouteKey, String>();
    checkpoints.add(new Checkpoint("entry", Type.ENTRY, Set.of(Action.SUBMIT), 0));
    checkpoints.add(new Checkpoint("end", Type.END, Set.of(), 0));
    links.add(new Edge("start", "entry", "n0", Set.of(Signal.SUBMITTED)));
    routes.put(entry, "start");
    for (int i = 0; i < 8; i++) {
      String node = "n" + i;
      checkpoints.add(new Checkpoint(node, Type.HUMAN, Set.of(Action.VERIFY), 0));
      String primary = "continue" + i;
      links.add(new Edge(primary, node, i == 7 ? "end" : "n" + (i + 1), Set.of(Signal.VERIFIED)));
      routes.put(new RouteKey(node, Signal.VERIFIED), primary);
      if (i < 7) {
        String branch = "branch" + i;
        checkpoints.add(new Checkpoint(branch, Type.HUMAN, Set.of(Action.VERIFY), 0));
        links.add(new Edge("fork" + i, node, branch, Set.of(Signal.VERIFIED)));
        links.add(new Edge("join" + i, branch, "n" + (i + 1), Set.of(Signal.VERIFIED)));
        routes.put(new RouteKey(branch, Signal.VERIFIED), "join" + i);
      }
    }
    assertThatThrownBy(() -> new WorkflowGraph(checkpoints, links, routes))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("INSTANCE_LIMIT");
  }
}
