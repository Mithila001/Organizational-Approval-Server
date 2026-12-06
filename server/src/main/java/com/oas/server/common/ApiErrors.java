package com.oas.server.common;

import com.oas.server.security.AuthenticationService;
import com.oas.server.security.LoginThrottle;
import com.oas.server.user.IdentityAdminService;
import com.oas.server.workflow.WorkflowConfigurationService;
import jakarta.servlet.http.HttpServletRequest;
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
  public record Issue(String field, String code, String detail) {}

  @io.swagger.v3.oas.annotations.media.Schema(description = "RFC 9457 error response")
  public record Problem(
      String type,
      String title,
      int status,
      String detail,
      String instance,
      String code,
      String requestId,
      java.util.List<Issue> errors) {}

  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ApiErrors.class);

  @ExceptionHandler(ContractProblem.class)
  ResponseEntity<ProblemDetail> contract(ContractProblem error, HttpServletRequest request) {
    var result = problem(error.status(), error.code(), error.getMessage(), request);
    error
        .properties()
        .forEach(
            (key, value) -> {
              if (java.util.Set.of(
                      "mode",
                      "policyRevision",
                      "issues",
                      "version",
                      "fieldIds",
                      "checkpoint",
                      "checkpoints",
                      "edge",
                      "signal",
                      "occupantId",
                      "field",
                      "diagnostics",
                      "errors")
                  .contains(key)) result.getBody().setProperty(key, value);
            });
    return result;
  }

  @ExceptionHandler(com.oas.server.media.MediaProblem.class)
  ResponseEntity<ProblemDetail> media(
      com.oas.server.media.MediaProblem error, HttpServletRequest request) {
    if (error.getCause() != null)
      LOG.warn(
          "Media operation failed [requestId={}, code={}, cause={}]",
          request.getAttribute("requestId"),
          error.code,
          error.getCause().getClass().getName());
    for (var suppressed : error.getSuppressed())
      LOG.warn(
          "Media reconciliation failed [requestId={}, code={}, cause={}]",
          request.getAttribute("requestId"),
          error.code,
          suppressed.getClass().getName());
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
  ResponseEntity<ProblemDetail> unsupportedType(
      org.springframework.web.HttpMediaTypeNotSupportedException error,
      HttpServletRequest request) {
    var result =
        problem(
            HttpStatus.UNSUPPORTED_MEDIA_TYPE,
            "UNSUPPORTED_MEDIA_TYPE",
            "The request media type is not supported.",
            request);
    return ResponseEntity.status(result.getStatusCode())
        .headers(error.getHeaders())
        .body(result.getBody());
  }

  @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ProblemDetail> unsupportedMethod(
      org.springframework.web.HttpRequestMethodNotSupportedException error,
      HttpServletRequest request) {
    var result =
        problem(
            HttpStatus.METHOD_NOT_ALLOWED,
            "METHOD_NOT_ALLOWED",
            "The request method is not supported.",
            request);
    return ResponseEntity.status(result.getStatusCode())
        .headers(error.getHeaders())
        .body(result.getBody());
  }

  @ExceptionHandler(org.springframework.web.HttpMediaTypeNotAcceptableException.class)
  ResponseEntity<ProblemDetail> notAcceptable(
      org.springframework.web.HttpMediaTypeNotAcceptableException error,
      HttpServletRequest request) {
    var result =
        problem(
            HttpStatus.NOT_ACCEPTABLE,
            "NOT_ACCEPTABLE",
            "The requested response type is not available.",
            request);
    return ResponseEntity.status(result.getStatusCode())
        .headers(error.getHeaders())
        .body(result.getBody());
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
    if (exception
            instanceof
            org.springframework.web.method.annotation.HandlerMethodValidationException validation
        && validation.isForReturnValue()) return unexpected(exception, request);
    var result = problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid request.", request);
    if (exception instanceof MethodArgumentNotValidException validation) {
      var issues = new java.util.ArrayList<java.util.Map<String, String>>();
      for (var error : validation.getBindingResult().getFieldErrors())
        issues.add(
            java.util.Map.of(
                "field",
                error.getField(),
                "code",
                "INVALID_VALUE",
                "detail",
                validationDetail(error.getCode())));
      for (var error : validation.getBindingResult().getGlobalErrors())
        issues.add(java.util.Map.of("code", "INVALID_VALUE", "detail", "Invalid value."));
      if (!issues.isEmpty()) result.getBody().setProperty("errors", issues);
    } else if (exception
        instanceof org.springframework.web.bind.MissingServletRequestParameterException missing) {
      result
          .getBody()
          .setProperty(
              "errors",
              java.util.List.of(
                  java.util.Map.of(
                      "field",
                      missing.getParameterName(),
                      "code",
                      "REQUIRED",
                      "detail",
                      "A value is required.")));
    } else if (exception instanceof MethodArgumentTypeMismatchException mismatch) {
      result
          .getBody()
          .setProperty(
              "errors",
              java.util.List.of(
                  java.util.Map.of(
                      "field",
                      mismatch.getName(),
                      "code",
                      "INVALID_VALUE",
                      "detail",
                      "The value has an invalid format.")));
    } else if (exception
        instanceof
        org.springframework.web.method.annotation.HandlerMethodValidationException validation) {
      var issues = new java.util.ArrayList<java.util.Map<String, String>>();
      for (var parameter : validation.getParameterValidationResults()) {
        if (parameter instanceof org.springframework.validation.method.ParameterErrors nested) {
          for (var error : nested.getFieldErrors())
            issues.add(
                java.util.Map.of(
                    "field",
                    error.getField(),
                    "code",
                    "INVALID_VALUE",
                    "detail",
                    validationDetail(error.getCode())));
          for (var ignored : nested.getGlobalErrors())
            issues.add(java.util.Map.of("code", "INVALID_VALUE", "detail", "Invalid value."));
          continue;
        }
        String name = parameter.getMethodParameter().getParameterName();
        for (var ignored : parameter.getResolvableErrors()) {
          if (name == null)
            issues.add(java.util.Map.of("code", "INVALID_VALUE", "detail", "Invalid value."));
          else
            issues.add(
                java.util.Map.of(
                    "field", name, "code", "INVALID_VALUE", "detail", "Invalid value."));
        }
      }
      for (var ignored : validation.getCrossParameterValidationResults())
        issues.add(java.util.Map.of("code", "INVALID_VALUE", "detail", "Invalid value."));
      if (!issues.isEmpty()) result.getBody().setProperty("errors", issues);
    }
    return result;
  }

  private static String validationDetail(String constraint) {
    if (constraint == null) return "Invalid value.";
    return switch (constraint) {
      case "NotNull", "NotBlank", "NotEmpty" -> "A value is required.";
      case "Size" -> "The value has an invalid length.";
      case "Min", "Max", "DecimalMin", "DecimalMax", "Positive", "PositiveOrZero" ->
          "The value is outside the permitted range.";
      case "Pattern", "Email" -> "The value has an invalid format.";
      default -> "Invalid value.";
    };
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<ProblemDetail> integrity(
      DataIntegrityViolationException exception, HttpServletRequest request) {
    if (knownUniqueConflict(exception, request))
      return problem(
          HttpStatus.CONFLICT, "CONFLICT", "The request conflicts with current data.", request);
    return unexpected(exception, request);
  }

  @ExceptionHandler(org.springframework.transaction.TransactionSystemException.class)
  ResponseEntity<ProblemDetail> transaction(
      org.springframework.transaction.TransactionSystemException exception,
      HttpServletRequest request) {
    if (knownUniqueConflict(exception, request))
      return problem(
          HttpStatus.CONFLICT, "CONFLICT", "The request conflicts with current data.", request);
    return unexpected(exception, request);
  }

  private static boolean knownUniqueConflict(Throwable exception, HttpServletRequest request) {
    Object selected =
        request.getAttribute(
            org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
    if (!(selected instanceof org.springframework.web.method.HandlerMethod handler)) return false;
    String operation = handler.getBeanType().getName() + "#" + handler.getMethod().getName();
    Throwable cause = exception;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
      if (cause instanceof org.postgresql.util.PSQLException sql
          && "23505".equals(sql.getSQLState())
          && sql.getServerErrorMessage() != null
          && sql.getServerErrorMessage().getConstraint() != null) {
        String constraint = sql.getServerErrorMessage().getConstraint();
        return switch (constraint) {
          case "users_username" ->
              operation.equals("com.oas.server.user.AccountLifecycleController#create");
          case "units_name" ->
              operation.equals("com.oas.server.user.IdentityAdminController#createUnit")
                  || operation.equals("com.oas.server.user.IdentityAdminController#updateUnit");
          case "roles_role_key_key" ->
              operation.equals("com.oas.server.user.IdentityAdminController#createRole");
          case "profile_field_definitions_field_key_key" ->
              operation.equals("com.oas.server.profile.ProfileFieldController#create")
                  || operation.equals("com.oas.server.profile.ProfileFieldController#update");
          default -> false;
        };
      }
    }
    return false;
  }

  @ExceptionHandler(ConcurrencyFailureException.class)
  ResponseEntity<ProblemDetail> conflict(
      ConcurrencyFailureException exception, HttpServletRequest request) {
    var state = concurrencyState(exception);
    if (state == null && !pessimisticLockFailure(exception)) return unexpected(exception, request);
    LOG.warn(
        "Database contention [requestId={}, cause={}, SQLSTATE={}]",
        request.getAttribute("requestId"),
        exception.getClass().getName(),
        state);
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "CONCURRENCY_UNAVAILABLE",
        "The operation is temporarily unavailable. Review the current state before retrying.",
        request);
  }

  private static boolean pessimisticLockFailure(Throwable exception) {
    Throwable cause = exception;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause())
      if (cause instanceof org.springframework.dao.PessimisticLockingFailureException) return true;
    return false;
  }

  private static String concurrencyState(Throwable exception) {
    Throwable cause = exception;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
      if (cause instanceof java.sql.SQLException sql) {
        var state = sql.getSQLState();
        if (state != null && java.util.Set.of("40001", "40P01", "55P03").contains(state))
          return state;
      }
    }
    return null;
  }

  @ExceptionHandler(org.springframework.dao.DataAccessResourceFailureException.class)
  ResponseEntity<ProblemDetail> dependency(
      org.springframework.dao.DataAccessResourceFailureException exception,
      HttpServletRequest request) {
    if (!ProblemResponses.connectionUnavailable(exception)) return unexpected(exception, request);
    LOG.warn(
        "Database unavailable [requestId={}, cause={}]",
        request.getAttribute("requestId"),
        exception.getClass().getName());
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "SERVICE_UNAVAILABLE",
        "A required service is temporarily unavailable.",
        request);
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

  @ExceptionHandler(ForbiddenOperation.class)
  ResponseEntity<ProblemDetail> forbidden(
      ForbiddenOperation exception, HttpServletRequest request) {
    return problem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied.", request);
  }

  @ExceptionHandler(InvalidInput.class)
  ResponseEntity<ProblemDetail> badRequest(InvalidInput exception, HttpServletRequest request) {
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
      if (cause instanceof java.sql.SQLException sql)
        trace.append(" SQLSTATE=").append(sql.getSQLState());
      var frames = cause.getStackTrace();
      for (int frame = 0; frame < Math.min(frames.length, 12); frame++)
        trace.append("\n  at ").append(frames[frame]);
      var suppressed = cause.getSuppressed();
      for (int index = 0; index < Math.min(suppressed.length, 4); index++)
        trace.append("\n  suppressed: ").append(suppressed[index].getClass().getName());
    }
    LOG.error(
        "Unhandled request failure [requestId={}]{}", request.getAttribute("requestId"), trace);
    return problem(
        HttpStatus.INTERNAL_SERVER_ERROR,
        "INTERNAL_ERROR",
        "An unexpected error occurred.",
        request);
  }

  private ResponseEntity<ProblemDetail> problem(
      HttpStatus status, String code, String detail, HttpServletRequest request) {
    ProblemDetail body = ProblemResponses.create(status, code, detail, request);
    return ResponseEntity.status(status).body(body);
  }
}
