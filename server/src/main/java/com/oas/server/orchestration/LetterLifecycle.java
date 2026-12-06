package com.oas.server.orchestration;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.letter.LetterService;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.letter.LetterService.Content;
import com.oas.server.media.MediaProblem;
import com.oas.server.workflow.WorkflowMembershipReader;
import com.oas.server.workflow.WorkflowQueries;
import com.oas.server.workflow.execution.WorkflowExecution;
import com.oas.server.workflow.execution.WorkflowExecution.Decision;
import com.oas.server.workflow.execution.WorkflowExecution.Policy;
import com.oas.server.workflow.execution.WorkflowExecutionReader;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LetterLifecycle {
  private final AuthorizationGuard guard;
  private final LetterService letters;
  private final WorkflowQueries workflows;
  private final WorkflowMembershipReader memberships;
  private final WorkflowExecution execution;
  private final WorkflowExecutionReader reader;
  private final AuditWriter audit;

  public LetterLifecycle(
      AuthorizationGuard guard,
      LetterService letters,
      WorkflowQueries workflows,
      WorkflowMembershipReader memberships,
      WorkflowExecution execution,
      WorkflowExecutionReader reader,
      AuditWriter audit) {
    this.guard = guard;
    this.letters = letters;
    this.workflows = workflows;
    this.memberships = memberships;
    this.execution = execution;
    this.reader = reader;
    this.audit = audit;
  }

  @Transactional
  public LetterService.Detail submit(
      Actor actor, UUID letter, UUID workflowId, long expectedVersion) {
    guard.acquire(false);
    var access = letters.access(actor);
    if (!access.canCreate() || !access.canSubmit())
      throw new com.oas.server.common.ForbiddenOperation("Submission requires capability");
    var workflow = workflows.lockForExecution(workflowId);
    var membership =
        memberships.activeMemberships(actor.id()).stream()
            .filter(row -> workflowId.equals(row.workflowId()))
            .findFirst()
            .orElseThrow(MediaProblem::missing);
    var route = memberships.routeToRoot(workflow.versionId(), membership.nodeId());
    if (route.isEmpty() || !actor.id().equals(route.getFirst().occupantUserId()))
      throw MediaProblem.missing();
    if (!workflow.mode().equals("OPEN"))
      throw conflict("WORKFLOW_NOT_OPEN", "The workflow is not open for submissions.");
    requireUnpaused(workflow);
    if (route.stream().anyMatch(node -> !workflows.occupantAvailable(node.versionNodeId())))
      throw conflict("ROUTE_UNAVAILABLE", "A required workflow stage is unavailable.");
    Instant time = execution.now();
    var revision = letters.snapshotInitial(actor, letter, expectedVersion, time);
    UUID instance = execution.start(letter, workflow.versionId(), route, time);
    UUID origin = execution.origin(instance);
    record(
        actor,
        letter,
        instance,
        origin,
        revision.id(),
        null,
        "SUBMIT",
        null,
        revision.actorSnapshot(),
        time);
    if (route.size() == 1) {
      record(
          actor,
          letter,
          instance,
          origin,
          revision.id(),
          revision.id(),
          "AUTO_APPROVE",
          null,
          revision.actorSnapshot(),
          time);
      execution.finish(instance, true, time);
    } else execution.notifyReview(instance);
    letters.removeDraft(letter);
    return letters.get(actor, letter);
  }

  public record DecisionResult(
      UUID letterId, UUID stepId, UUID revisionId, String decision, String state) {}

  @Transactional
  public DecisionResult decide(
      Actor actor,
      UUID letter,
      Decision decision,
      UUID expectedStep,
      UUID expectedRevision,
      Content changes,
      String reason) {
    guard.acquire(false);
    var access = letters.access(actor);
    letters.requireReadable(actor, letter);
    var context = lockContext(actor, letter, true);
    letters.requireReadable(actor, letter);
    if (context == null) throw conflict("INVALID_STATE", "The Letter is still a draft.");
    var instance = execution.lockInstance(letter);
    var step = execution.lockCurrent(instance);
    if (step == null || !step.id().equals(expectedStep))
      throw conflict("STALE_STEP", "The current review step has changed.");
    requireReviewer(actor, step);
    requireActionable(context, instance);
    if ((decision == Decision.APPROVE && !step.root())
        || (decision == Decision.VERIFY && step.root()))
      throw conflict("INVALID_STATE", "The decision is unavailable at this review step.");
    var revision = letters.latest(letter);
    if (!revision.id().equals(expectedRevision))
      throw conflict("STALE_REVISION", "The Letter revision has changed.");
    Instant time = execution.outcomeTime(instance);
    if (decision == Decision.REJECT) {
      reason = requireReason(reason);
    } else if (changes != null) {
      if (!access.canEditReview())
        throw new com.oas.server.common.ForbiddenOperation("Review editing requires capability");
      revision = letters.snapshotNext(actor, letter, expectedRevision, changes, time);
    }
    record(
        actor,
        letter,
        instance,
        step.id(),
        revision.id(),
        expectedRevision,
        decision.name(),
        reason,
        audit.actorSnapshot(actor.id()),
        time);
    if (decision != Decision.VERIFY) execution.finish(instance, decision == Decision.APPROVE, time);
    else execution.notifyReview(instance);
    // The receipt remains valid if forwarding ends the reviewer's reading access.
    return new DecisionResult(
        letter,
        step.id(),
        revision.id(),
        decision.name(),
        switch (decision) {
          case VERIFY -> "UNDER_APPROVAL";
          case APPROVE -> "APPROVED";
          case REJECT -> "REJECTED";
        });
  }

  private void record(
      Actor actor,
      UUID letter,
      UUID instance,
      UUID step,
      UUID revision,
      UUID previousRevision,
      String kind,
      String reason,
      String snapshot,
      Instant time) {
    execution.action(instance, step, letter, revision, actor.id(), kind, reason, snapshot, time);
    audit.letterEvent(
        actor.id(),
        "letter." + kind.toLowerCase(java.util.Locale.ROOT),
        "letter",
        letter,
        reason,
        snapshot,
        """
        {"instanceId":"%s","stepId":"%s","revisionId":"%s","previousRevisionId":%s}
        """
            .formatted(
                instance,
                step,
                revision,
                previousRevision == null ? "null" : "\"" + previousRevision + "\""),
        letter);
  }

  public record Editor(Long draftVersion, UUID stepId, UUID revisionId) {}

  // Upload staging invokes this in its own short transactions, including immediately before
  // promotion.
  public Editor lockEditor(Actor actor, UUID letter) {
    guard.acquire(false);
    var access = letters.access(actor);
    letters.requireReadable(actor, letter);
    var workflow = lockContext(actor, letter, true);
    if (workflow == null)
      return new Editor(letters.lockEditableDraft(actor, letter).version(), null, null);
    letters.requireReadable(actor, letter);
    var instance = execution.lockInstance(letter);
    var step = execution.lockCurrent(instance);
    if (step == null) throw conflict("STALE_STEP", "The current review step has changed.");
    requireReviewer(actor, step);
    requireActionable(workflow, instance);
    if (!access.canEditReview())
      throw new com.oas.server.common.ForbiddenOperation("Review editing requires capability");
    return new Editor(null, step.id(), letters.latest(letter).id());
  }

  @Transactional
  public LetterService.Detail copy(Actor actor, UUID source, boolean correction) {
    guard.acquire(false);
    letters.requireReadable(actor, source);
    lockContext(actor, source, false);
    var draft = letters.copy(actor, source, correction);
    if (correction)
      audit.letterEvent(
          actor.id(),
          "letter.correct",
          "letter",
          draft.id(),
          null,
          audit.actorSnapshot(actor.id()),
          """
          {"rejectedSourceId":"%s"}
          """
              .formatted(source),
          source);
    return draft;
  }

  @Transactional
  public WorkflowExecution.History history(Actor actor, UUID letter) {
    guard.acquire(false);
    letters.requireReadable(actor, letter);
    letters.lockLetter(letter, false);
    letters.requireReadable(actor, letter);
    return execution.history(letter);
  }

  @Transactional
  public WorkflowExecution.AcknowledgementPage acknowledgements(
      Actor actor, boolean completed, int page, int size) {
    guard.acquire(false);
    letters.access(actor);
    return execution.acknowledgements(actor.id(), completed, page, size);
  }

  @Transactional
  public WorkflowExecution.Acknowledgement complete(Actor actor, UUID task) {
    guard.acquire(false);
    letters.access(actor);
    UUID letter = execution.letterForOwnedTask(task, actor.id());
    lockContext(actor, letter, true);
    execution.lockInstance(letter);
    if (!execution.lockOwnedTask(task, actor.id()).equals("OUTSTANDING"))
      throw conflict("INVALID_STATE", "The acknowledgement is no longer outstanding.");
    String snapshot = audit.actorSnapshot(actor.id());
    var result = execution.complete(task, actor.id(), snapshot);
    audit.letterEvent(
        actor.id(),
        "letter.acknowledge",
        "outcome_acknowledgement",
        task,
        null,
        snapshot,
        """
        {"letterId":"%s"}
        """
            .formatted(letter),
        letter);
    return result;
  }

  @Transactional
  public Policy policy(Actor actor) {
    guard.acquire(false);
    requireSuperUser(actor);
    return execution.policy();
  }

  @Transactional
  public Policy setPolicy(Actor actor, Policy policy, String reason) {
    guard.acquire(true);
    requireSuperUser(actor);
    reason = requireReason(reason);
    var before = execution.policy();
    execution.setPolicy(policy);
    audit.append(
        UUID.randomUUID(),
        actor.id(),
        false,
        "acknowledgement_policy.update",
        "acknowledgement_policy",
        null,
        reason,
        audit.actorSnapshot(actor.id()),
        """
        {"before":{"requireRejectionAck":%b,"requireApprovalAck":%b},
         "after":{"requireRejectionAck":%b,"requireApprovalAck":%b}}
        """
            .formatted(
                before.requireRejectionAck(),
                before.requireApprovalAck(),
                policy.requireRejectionAck(),
                policy.requireApprovalAck()),
        java.util.List.of());
    return policy;
  }

  private void requireSuperUser(Actor actor) {
    if (!letters.access(actor).superUser())
      throw new com.oas.server.common.ForbiddenOperation("Super User required");
  }

  private static String requireReason(String reason) {
    if (reason == null || reason.isBlank() || reason.length() > 1000 || reason.indexOf(0) >= 0)
      throw new com.oas.server.common.InvalidInput("A reason of up to 1000 characters is required");
    return reason.strip();
  }

  private WorkflowQueries.LockedWorkflow lockContext(Actor actor, UUID letter, boolean write) {
    UUID id = execution.workflowForLetter(letter);
    var workflow = id == null ? null : workflows.lockForExecution(id);
    letters.lockLetter(letter, write);
    if (id == null && execution.workflowForLetter(letter) != null) {
      letters.requireReadable(actor, letter);
      throw conflict("ALREADY_SUBMITTED", "The Letter was submitted concurrently.");
    }
    return workflow;
  }

  private void requireReviewer(Actor actor, WorkflowExecution.Step step) {
    if (!Objects.equals(actor.id(), workflows.eligibleOccupant(step.versionNodeId())))
      throw new com.oas.server.common.ForbiddenOperation("Current review assignment required");
  }

  private void requireActionable(WorkflowQueries.LockedWorkflow workflow, UUID instance) {
    if (workflow.mode().equals("CLOSED"))
      throw conflict("INVALID_STATE", "The workflow is closed.");
    requireUnpaused(workflow);
    if (reader.remainingVersionNodes(instance).stream()
        .anyMatch(node -> !workflows.occupantAvailable(node)))
      throw conflict("ROUTE_UNAVAILABLE", "A remaining workflow stage is unavailable.");
  }

  private static void requireUnpaused(WorkflowQueries.LockedWorkflow workflow) {
    if (workflow.paused()) throw conflict("WORKFLOW_PAUSED", "The workflow is paused.");
  }

  public static MediaProblem conflict(String code, String message) {
    return new MediaProblem(HttpStatus.CONFLICT, code, message);
  }
}
