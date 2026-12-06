package com.oas.server.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import tools.jackson.databind.json.JsonMapper;

public final class ProblemResponses {
  private ProblemResponses() {}

  public static boolean connectionUnavailable(Throwable failure) {
    Throwable cause = failure;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
      if (cause instanceof java.sql.SQLTransientConnectionException) return true;
      if (cause instanceof java.sql.SQLException sql
          && sql.getSQLState() != null
          && sql.getSQLState().startsWith("08")) return true;
    }
    return false;
  }

  public static ProblemDetail create(
      HttpStatus status, String code, String detail, HttpServletRequest request) {
    var body = ProblemDetail.forStatusAndDetail(status, detail);
    var requestId = java.util.Objects.toString(request.getAttribute("requestId"), "");
    if (!requestId.isEmpty()) body.setInstance(URI.create("urn:uuid:" + requestId));
    body.setProperty("code", code);
    body.setProperty("requestId", requestId);
    return body;
  }

  public static void write(
      JsonMapper json,
      HttpServletRequest request,
      HttpServletResponse response,
      HttpStatus status,
      String code,
      String detail)
      throws IOException {
    if (response.isCommitted()) return;
    response.setStatus(status.value());
    response.setContentType("application/problem+json");
    response.setCharacterEncoding("UTF-8");
    json.writeValue(response.getOutputStream(), create(status, code, detail, request));
  }
}
