package com.oas.server.workflow.definition;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class WorkflowGraph {
  public static final int MAX_CHECKPOINTS = 100;
  public static final int MAX_EDGES = 400;
  public static final int MAX_ACTIONABLE_DESTINATIONS = 8;
  public static final int MAX_INSTANCES = 100;
  public static final int MAX_RECIPIENT_RECORDS = 1_000;
  public static final int MAX_SELECTOR_ACCOUNTS = 100;

  public enum Type {
    ENTRY,
    HUMAN,
    PASSIVE_DELIVERY,
    WORKFLOW_NOTIFICATION,
    END
  }

  public enum Signal {
    SUBMITTED,
    VERIFIED,
    APPROVED,
    REJECTED
  }

  public enum Action {
    SUBMIT(Signal.SUBMITTED),
    VERIFY(Signal.VERIFIED),
    APPROVE(Signal.APPROVED),
    REJECT(Signal.REJECTED);

    public final Signal signal;

    Action(Signal signal) {
      this.signal = signal;
    }
  }

  public record Checkpoint(String key, Type type, Set<Action> actions, int recipientLimit) {
    public Checkpoint {
      actions = Set.copyOf(actions);
    }
  }

  public record Edge(String key, String source, String destination, Set<Signal> signals) {
    public Edge {
      signals = Set.copyOf(signals);
    }
  }

  public record RouteKey(String checkpoint, Signal signal) {}

  public record Transition(Edge continuing, List<Edge> derivations, List<Edge> deliveries) {
    public Transition {
      derivations = List.copyOf(derivations);
      deliveries = List.copyOf(deliveries);
    }
  }

  public record Workload(int instances, int recipientRecords) {}

  private final Map<RouteKey, Transition> transitions;
  private final Workload workload;

  public WorkflowGraph(
      List<Checkpoint> checkpoints, List<Edge> edges, Map<RouteKey, String> primaryRoutes) {
    require(!checkpoints.isEmpty() && checkpoints.size() <= MAX_CHECKPOINTS, "CHECKPOINT_COUNT");
    require(edges.size() <= MAX_EDGES, "EDGE_COUNT");
    require(primaryRoutes.size() <= MAX_CHECKPOINTS * Action.values().length, "PRIMARY_COUNT");

    Map<String, Checkpoint> byKey = new HashMap<>();
    for (Checkpoint node : checkpoints) {
      require(node.type() != null && validKey(node.key()), "INVALID_CHECKPOINT");
      require(byKey.putIfAbsent(node.key(), node) == null, "DUPLICATE_CHECKPOINT");
      switch (node.type()) {
        case ENTRY -> require(node.actions().equals(Set.of(Action.SUBMIT)), "ENTRY_ACTIONS");
        case HUMAN -> {
          if (node.actions().isEmpty())
            throw new GraphProblem("HUMAN_ACTIONS", Map.of("checkpoint", node.key()));
        }
        default -> require(node.actions().isEmpty(), "AUTOMATIC_ACTIONS");
      }
      require(
          node.recipientLimit() >= 0
              && node.recipientLimit() <= (delivery(node.type()) ? MAX_SELECTOR_ACCOUNTS : 0),
          "RECIPIENT_LIMIT");
    }

    Set<String> edgeKeys = new HashSet<>();
    Map<RouteKey, List<Edge>> outgoing = new HashMap<>();
    for (Edge edge : edges) {
      require(validKey(edge.key()) && edgeKeys.add(edge.key()), "INVALID_EDGE_KEY");
      Checkpoint source = byKey.get(edge.source());
      Checkpoint destination = byKey.get(edge.destination());
      require(
          source != null
              && destination != null
              && !source.key().equals(destination.key())
              && destination.type() != Type.ENTRY
              && !edge.signals().isEmpty(),
          "INVALID_EDGE");
      for (Signal signal : edge.signals()) {
        require(
            source.actions().stream().anyMatch(action -> action.signal == signal),
            "UNSUPPORTED_SIGNAL");
        List<Edge> matches =
            outgoing.computeIfAbsent(new RouteKey(source.key(), signal), key -> new ArrayList<>());
        require(
            matches.stream().noneMatch(match -> match.destination().equals(edge.destination())),
            "DUPLICATE_DESTINATION");
        matches.add(edge);
      }
    }

    Map<RouteKey, Transition> planned = new HashMap<>();
    for (Checkpoint node : checkpoints) {
      for (Action action : node.actions()) {
        RouteKey route = new RouteKey(node.key(), action.signal);
        Edge continuing = null;
        List<Edge> derivations = new ArrayList<>();
        List<Edge> deliveries = new ArrayList<>();
        for (Edge edge : outgoing.getOrDefault(route, List.of())) {
          Type type = byKey.get(edge.destination()).type();
          if (edge.key().equals(primaryRoutes.get(route))) {
            require(type == Type.HUMAN || type == Type.END, "INVALID_PRIMARY");
            continuing = edge;
          } else if (type == Type.HUMAN) {
            derivations.add(edge);
          } else {
            if (!delivery(type))
              throw new GraphProblem(
                  "SECONDARY_END",
                  Map.of("checkpoint", node.key(), "edge", edge.key(), "signal", action.signal.name()));
            deliveries.add(edge);
          }
        }
        if (continuing == null)
          throw new GraphProblem("MISSING_PRIMARY", Map.of("checkpoint", node.key(), "signal", action.signal.name()));
        if (derivations.size() >= MAX_ACTIONABLE_DESTINATIONS)
          throw new GraphProblem(
              "FAN_OUT_LIMIT", Map.of("checkpoint", node.key(), "signal", action.signal.name()));
        planned.put(route, new Transition(continuing, derivations, deliveries));
      }
    }
    require(planned.keySet().equals(primaryRoutes.keySet()), "INVALID_PRIMARY");
    transitions = Map.copyOf(planned);

    Map<String, Workload> completed = new HashMap<>();
    Set<String> visiting = new HashSet<>();
    Workload maximum = new Workload(0, 0);
    boolean hasEntry = false;
    for (Checkpoint node : checkpoints) {
      if (node.type() == Type.ENTRY) {
        hasEntry = true;
        Workload downstream = measure(node, byKey, completed, visiting);
        maximum =
            max(maximum, new Workload(downstream.instances() + 1, downstream.recipientRecords()));
      }
    }
    require(hasEntry, "MISSING_ENTRY");
    if (completed.size() != checkpoints.size())
      throw new GraphProblem(
          "UNREACHABLE_CHECKPOINT",
          Map.of("checkpoints", checkpoints.stream().map(Checkpoint::key)
              .filter(key -> !completed.containsKey(key)).toList()));
    require(maximum.instances() <= MAX_INSTANCES, "INSTANCE_LIMIT");
    require(maximum.recipientRecords() <= MAX_RECIPIENT_RECORDS, "DELIVERY_LIMIT");
    workload = maximum;
  }

  public Transition transition(String checkpoint, Signal signal) {
    Transition result = transitions.get(new RouteKey(checkpoint, signal));
    require(result != null, "UNSUPPORTED_SIGNAL");
    return result;
  }

  public Workload workload() {
    return workload;
  }

  private Workload measure(
      Checkpoint node,
      Map<String, Checkpoint> nodes,
      Map<String, Workload> completed,
      Set<String> visiting) {
    Workload cached = completed.get(node.key());
    if (cached != null) return cached;
    if (!visiting.add(node.key()))
      throw new GraphProblem("CYCLE", Map.of("checkpoint", node.key()));
    Workload maximum = new Workload(0, node.recipientLimit());
    for (Action action : node.actions()) {
      Transition transition = transition(node.key(), action.signal);
      Workload result =
          measure(nodes.get(transition.continuing().destination()), nodes, completed, visiting);
      for (Edge edge : transition.derivations()) {
        Workload branch = measure(nodes.get(edge.destination()), nodes, completed, visiting);
        result = add(result, new Workload(branch.instances() + 1, branch.recipientRecords()));
      }
      for (Edge edge : transition.deliveries()) {
        result = add(result, measure(nodes.get(edge.destination()), nodes, completed, visiting));
      }
      maximum = max(maximum, result);
    }
    visiting.remove(node.key());
    completed.put(node.key(), maximum);
    return maximum;
  }

  private static Workload add(Workload left, Workload right) {
    return new Workload(
        Math.min(MAX_INSTANCES, left.instances() + right.instances()),
        Math.min(MAX_RECIPIENT_RECORDS + 1, left.recipientRecords() + right.recipientRecords()));
  }

  private static Workload max(Workload left, Workload right) {
    return new Workload(
        Math.max(left.instances(), right.instances()),
        Math.max(left.recipientRecords(), right.recipientRecords()));
  }

  private static boolean delivery(Type type) {
    return type == Type.PASSIVE_DELIVERY || type == Type.WORKFLOW_NOTIFICATION;
  }

  private static boolean validKey(String key) {
    return key != null && !key.isBlank();
  }

  public static final class GraphProblem extends IllegalArgumentException {
    private final Map<String, Object> references;

    GraphProblem(String code, Map<String, Object> references) {
      super(code);
      this.references = Map.copyOf(references);
    }

    public Map<String, Object> references() {
      return references;
    }
  }

  private static void require(boolean condition, String code) {
    if (!condition) throw new IllegalArgumentException(code);
  }
}
