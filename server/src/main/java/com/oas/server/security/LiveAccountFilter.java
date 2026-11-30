package com.oas.server.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

@Component
public class LiveAccountFilter extends OncePerRequestFilter {
  private record Account(int version, boolean mustChange) {}

  private final JdbcTemplate jdbc;
  private final JsonMapper json;

  public LiveAccountFilter(JdbcTemplate jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth instanceof JwtAuthenticationToken jwtAuth) {
      try {
        var jwt = jwtAuth.getToken();
        UUID userId = UUID.fromString(jwt.getSubject());
        var rows =
            jdbc.query(
                "SELECT credential_version,must_change_password FROM live_accounts WHERE id=?",
                (rs, n) -> new Account(rs.getInt(1), rs.getBoolean(2)),
                userId);
        Object claim = jwt.getClaims().get("credential_version");
        if (!(claim instanceof Number version)
            || rows.isEmpty()
            || rows.getFirst().version() != version.intValue()) {
          unauthorized(request, response);
          return;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (rows.getFirst().mustChange()
            && !path.equals("/api/v1/auth/change-password")
            && !path.equals("/api/v1/auth/me")) {
          response.setStatus(403);
          response.setContentType("application/problem+json");
          json.writeValue(
              response.getOutputStream(),
              java.util.Map.of(
                  "type",
                  "about:blank",
                  "title",
                  "Forbidden",
                  "status",
                  403,
                  "code",
                  "PASSWORD_CHANGE_REQUIRED",
                  "detail",
                  "Change the temporary password before continuing.",
                  "requestId",
                  requestId(request)));
          return;
        }
        if (upgradeUnavailable(path, request.getMethod())) {
          response.setStatus(503);
          response.setContentType("application/problem+json");
          json.writeValue(
              response.getOutputStream(),
              java.util.Map.of(
                  "type",
                  "about:blank",
                  "title",
                  "Service Unavailable",
                  "status",
                  503,
                  "code",
                  "BACKEND_UPGRADE_INCOMPLETE",
                  "detail",
                  "This operation is temporarily unavailable.",
                  "requestId",
                  requestId(request)));
          return;
        }
      } catch (RuntimeException ex) {
        unauthorized(request, response);
        return;
      }
    }
    chain.doFilter(request, response);
  }

  private static boolean upgradeUnavailable(String path, String method) {
    if (!path.startsWith("/api/v1/")) return false;
    if (path.startsWith("/api/v1/auth/")
        || java.util.Set.of(
                "/api/v1/health",
                "/api/v1/system/setup",
                "/api/v1/users",
                "/api/v1/units",
                "/api/v1/roles",
                "/api/v1/roles/choices",
                "/api/v1/permissions")
            .contains(path)) return false;
    if (path.matches("/api/v1/units/[0-9a-fA-F-]{36}")
        || path.matches("/api/v1/roles/[0-9a-fA-F-]{36}(/permissions|/delegation)?")) return false;
    if (method.equals("GET") && path.matches("/api/v1/users/[0-9a-fA-F-]{36}")) return false;

    if (graphRoute(path, method)) return false;
    return !path.matches(
        "/api/v1/users/[0-9a-fA-F-]{36}/"
            + "(disable|enable|emergency-suspend|reset-password|change-role|transfer-unit"
            + "|permission-overrides|delegation|administrative-scope)");
  }

  private static boolean graphRoute(String path, String method) {
    String id = "[0-9a-fA-F-]{36}";
    String workflow = "/api/v1/workflows/" + id;
    String version = workflow + "/versions/" + id;
    String letter = "/api/v1/letters/" + id;
    return switch (method) {
      case "GET" ->
          path.matches(workflow + "/(versions|termination-impact)")
              || path.matches(version + "(/operations|/termination-impact)?")
              || path.matches("/api/v1/me/workspaces/" + id + "/entries")
              || path.matches(
                  letter
                      + "(/history|/revisions(/"
                      + id
                      + "(/attachments/"
                      + id
                      + ")?)?|/attachments/"
                      + id
                      + "|/uploads/"
                      + id
                      + ")?")
              || path.equals("/api/v1/me/delivery-acknowledgements");
      case "POST" ->
          path.equals("/api/v1/workflows")
              || path.equals("/api/v1/letters")
              || path.equals("/api/v1/workflow-staffing/replacements")
              || path.matches(workflow + "/(versions|validate|suspension|terminate)")
              || path.matches(version + "/(publish|suspension|retire|terminate)")
              || path.matches(letter + "/(submit|actions|resubmissions|uploads)")
              || path.matches("/api/v1/delivery-acknowledgements/" + id + "/complete");
      case "PUT" ->
          path.matches(workflow + "/admission")
              || path.matches(
                  version + "/(definition|resubmission-admission|checkpoints/" + id + "/staffing)")
              || path.matches(letter + "/draft");
      case "DELETE" -> path.matches(letter + "(/uploads/" + id + ")?");
      default -> false;
    };
  }

  private void unauthorized(HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    SecurityContextHolder.clearContext();
    response.setStatus(401);
    response.setContentType("application/problem+json");
    json.writeValue(
        response.getOutputStream(),
        java.util.Map.of(
            "type",
            "about:blank",
            "title",
            "Unauthorized",
            "status",
            401,
            "code",
            "AUTH_REQUIRED",
            "detail",
            "Authentication is required.",
            "requestId",
            requestId(request)));
  }

  private static String requestId(HttpServletRequest request) {
    return java.util.Objects.toString(request.getAttribute("requestId"), "");
  }
}
