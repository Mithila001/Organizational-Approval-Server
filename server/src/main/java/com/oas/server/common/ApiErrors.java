package com.oas.server.common;

import com.oas.server.security.AuthenticationService;
import com.oas.server.security.LoginThrottle;
import com.oas.server.user.IdentityAdminService;
import com.oas.server.workflow.WorkflowConfigurationService;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiErrors {
  @io.swagger.v3.oas.annotations.media.Schema(description = "RFC 9457 error response")
  public record Problem(
      String type,
      String title,
      int status,
      String detail,
      String instance,
      String code,
      String requestId) {}

  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ApiErrors.class);

  @ExceptionHandler(ContractProblem.class)
  ResponseEntity<ProblemDetail> contract(ContractProblem error, HttpServletRequest request) {
    var result = problem(error.status(), error.code(), error.getMessage(), request);
    error.properties().forEach(result.getBody()::setProperty);
    return result;
  }

  @ExceptionHandler(com.oas.server.media.MediaProblem.class)
  ResponseEntity<ProblemDetail> media(
      com.oas.server.media.MediaProblem error, HttpServletRequest request) {
    return problem(error.status, error.code, error.getMessage(), request);
  }

  @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
  ResponseEntity<ProblemDetail> uploadSize(Exception error, HttpServletRequest request) {
    return problem(
        HttpStatus.CONTENT_TOO_LARGE,
        "FILE_TOO_LARGE",
        "The upload exceeds the permitted size.",
        request);
  }

  @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
  ResponseEntity<ProblemDetail> unsupportedType(Exception error, HttpServletRequest request) {
    return problem(
        HttpStatus.UNSUPPORTED_MEDIA_TYPE,
        "UNSUPPORTED_MEDIA_TYPE",
        "The request media type is not supported.",
        request);
  }

  @ExceptionHandler(org.springframework.web.multipart.MultipartException.class)
  ResponseEntity<ProblemDetail> multipart(Exception error, HttpServletRequest request) {
    return invalid(error, request);
  }

  @ExceptionHandler({
    MethodArgumentNotValidException.class,
    org.springframework.web.method.annotation.HandlerMethodValidationException.class,
    org.springframework.web.bind.MissingServletRequestParameterException.class,
    MethodArgumentTypeMismatchException.class,
    HttpMessageNotReadableException.class
  })
  ResponseEntity<ProblemDetail> invalid(Exception exception, HttpServletRequest request) {
    return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid request.", request);
  }

  @ExceptionHandler({ConcurrencyFailureException.class, DataIntegrityViolationException.class})
  ResponseEntity<ProblemDetail> conflict(Exception exception, HttpServletRequest request) {
    return problem(
        HttpStatus.CONFLICT, "CONFLICT", "The request conflicts with current data.", request);
  }

  @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
  ResponseEntity<ProblemDetail> stale(Exception exception, HttpServletRequest request) {
    return problem(HttpStatus.CONFLICT, "STALE_VERSION", "The resource has changed.", request);
  }

  @ExceptionHandler(LoginThrottle.Throttled.class)
  ResponseEntity<ProblemDetail> throttled(Exception exception, HttpServletRequest request) {
    return problem(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Try again later.", request);
  }

  @ExceptionHandler(AuthenticationService.AuthenticationFailure.class)
  ResponseEntity<ProblemDetail> authFailure(Exception exception, HttpServletRequest request) {
    return problem(HttpStatus.UNAUTHORIZED, "AUTH_REQUIRED", "Authentication failed.", request);
  }

  @ExceptionHandler(SecurityException.class)
  ResponseEntity<ProblemDetail> forbidden(Exception exception, HttpServletRequest request) {
    return problem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied.", request);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<ProblemDetail> badRequest(Exception exception, HttpServletRequest request) {
    return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid request.", request);
  }

  @ExceptionHandler({
    IdentityAdminService.StaleUser.class,
    WorkflowConfigurationService.StaleWorkflow.class
  })
  ResponseEntity<ProblemDetail> staleUser(Exception exception, HttpServletRequest request) {
    return problem(HttpStatus.CONFLICT, "STALE_VERSION", "The resource has changed.", request);
  }

  @ExceptionHandler(WorkflowConfigurationService.InvalidMode.class)
  ResponseEntity<ProblemDetail> invalidMode(Exception exception, HttpServletRequest request) {
    return problem(
        HttpStatus.CONFLICT, "INVALID_STATE", "The workflow state has changed.", request);
  }

  @ExceptionHandler({
    IdentityAdminService.MissingIdentity.class,
    org.springframework.web.servlet.NoHandlerFoundException.class,
    org.springframework.web.servlet.resource.NoResourceFoundException.class
  })
  ResponseEntity<ProblemDetail> missing(Exception exception, HttpServletRequest request) {
    return problem(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found.", request);
  }

  @ExceptionHandler(EmptyResultDataAccessException.class)
  ResponseEntity<ProblemDetail> missingRow(
      EmptyResultDataAccessException exception, HttpServletRequest request) {
    return problem(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found.", request);
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ProblemDetail> unexpected(Exception exception, HttpServletRequest request) {
    // Exception messages can contain SQL parameters or private Letter content.
    var trace = new StringBuilder();
    Throwable cause = exception;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
      trace.append('\n').append(cause.getClass().getName());
      if (cause instanceof java.sql.SQLException sql) trace.append(" SQLSTATE=").append(sql.getSQLState());
      for (var frame : cause.getStackTrace()) trace.append("\n  at ").append(frame);
    }
    LOG.error("Unhandled request failure [requestId={}]{}", request.getAttribute("requestId"), trace);
    return problem(
        HttpStatus.INTERNAL_SERVER_ERROR,
        "INTERNAL_ERROR",
        "An unexpected error occurred.",
        request);
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String code, String detail, HttpServletRequest request) {
    ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
    body.setInstance(URI.create(request.getRequestURI()));
    body.setProperty("code", code);
    body.setProperty("requestId", request.getAttribute("requestId"));
    return ResponseEntity.status(status).body(body);
  }
}
