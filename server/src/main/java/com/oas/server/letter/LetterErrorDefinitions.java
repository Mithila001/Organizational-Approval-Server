package com.oas.server.letter;

import com.oas.server.common.ErrorDefinition;
import org.springframework.http.HttpStatus;

/** Safe, reusable errors for Letter state, content, and workflow actions. */
public final class LetterErrorDefinitions {
  public static final ErrorDefinition LETTER_NOT_READY =
      invalid("LETTER_NOT_READY", "A title and body are required");
  public static final ErrorDefinition ALREADY_SUBMITTED =
      conflict("ALREADY_SUBMITTED", "The Letter was already submitted");
  public static final ErrorDefinition ALREADY_SUBMITTED_CONCURRENT =
      conflict("ALREADY_SUBMITTED", "The Letter was submitted concurrently");
  public static final ErrorDefinition STALE_REVISION =
      conflict("STALE_REVISION", "The Letter revision has changed");
  public static final ErrorDefinition STALE_REVISION_CONTEXT =
      conflict("STALE_REVISION", "The editor context has changed");
  public static final ErrorDefinition STALE_VERSION =
      conflict("STALE_VERSION", "The draft has changed");
  public static final ErrorDefinition STALE_VERSION_CONTEXT =
      conflict("STALE_VERSION", "The editor context has changed");
  public static final ErrorDefinition INVALID_ATTACHMENT =
      invalid("INVALID_ATTACHMENT", "An attachment is unavailable for this Letter");
  public static final ErrorDefinition ATTACHMENT_LIMIT =
      invalid("ATTACHMENT_LIMIT", "Attachment count or total size exceeds the limit");
  public static final ErrorDefinition WORKFLOW_NOT_OPEN =
      conflict("WORKFLOW_NOT_OPEN", "The workflow is not open for submissions");
  public static final ErrorDefinition ROUTE_UNAVAILABLE =
      conflict("ROUTE_UNAVAILABLE", "A required workflow stage is unavailable");
  public static final ErrorDefinition REMAINING_ROUTE_UNAVAILABLE =
      conflict("ROUTE_UNAVAILABLE", "A remaining workflow stage is unavailable");
  public static final ErrorDefinition DRAFT_NOT_SUBMITTED =
      conflict("INVALID_STATE", "The Letter is still a draft");
  public static final ErrorDefinition DECISION_UNAVAILABLE =
      conflict("INVALID_STATE", "The decision is unavailable at this review step");
  public static final ErrorDefinition ACKNOWLEDGEMENT_UNAVAILABLE =
      conflict("INVALID_STATE", "The acknowledgement is no longer outstanding");
  public static final ErrorDefinition WORKFLOW_CLOSED =
      conflict("INVALID_STATE", "The workflow is closed");
  public static final ErrorDefinition STALE_STEP =
      conflict("STALE_STEP", "The current review step has changed");
  public static final ErrorDefinition STALE_STEP_CONTEXT =
      conflict("STALE_STEP", "The editor context has changed");
  public static final ErrorDefinition WORKFLOW_PAUSED =
      conflict("WORKFLOW_PAUSED", "The workflow is paused");
  public static final ErrorDefinition INVALID_CONTENT =
      badRequest("INVALID_LETTER_CONTENT", "Invalid Letter content");
  public static final ErrorDefinition INVALID_QUEUE_FILTER =
      badRequest("INVALID_WORK_QUEUE_FILTER", "Invalid work queue filter");
  public static final ErrorDefinition INVALID_PAGINATION =
      badRequest("INVALID_PAGINATION", "Invalid pagination or search");
  public static final ErrorDefinition INVALID_PAGE =
      badRequest("INVALID_PAGINATION", "Invalid pagination");
  public static final ErrorDefinition REASON_REQUIRED =
      badRequest("REASON_REQUIRED", "A reason of up to 1000 characters is required");

  private LetterErrorDefinitions() {}

  private static ErrorDefinition conflict(String code, String detail) {
    return new ErrorDefinition(
        code, HttpStatus.CONFLICT, ErrorDefinition.FailureKind.EXPECTED, detail);
  }

  private static ErrorDefinition invalid(String code, String detail) {
    return new ErrorDefinition(
        code, HttpStatus.UNPROCESSABLE_CONTENT, ErrorDefinition.FailureKind.EXPECTED, detail);
  }

  private static ErrorDefinition badRequest(String code, String detail) {
    return new ErrorDefinition(
        code, HttpStatus.BAD_REQUEST, ErrorDefinition.FailureKind.EXPECTED, detail);
  }
}
