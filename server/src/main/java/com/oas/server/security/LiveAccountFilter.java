package com.oas.server.security;

import com.oas.server.common.ProblemResponses;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

@Component
public class LiveAccountFilter extends OncePerRequestFilter {
  private record Account(
      int version, boolean mustChange, boolean protectedPrincipal, String state) {}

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
      var jwt = jwtAuth.getToken();
      UUID userId;
      try {
        userId = UUID.fromString(jwt.getSubject());
      } catch (IllegalArgumentException | NullPointerException ex) {
        unauthorized(request, response);
        return;
      }
      Object claim = jwt.getClaims().get("credential_version");
      Integer version = LiveClaimsValidator.credentialVersion(claim);
      if (version == null) {
        unauthorized(request, response);
        return;
      }
      try {
        var rows =
            jdbc.query(
                """
                SELECT a.credential_version,a.must_change_password,u.principal_kind='SUPER_USER',s.setup_state
                FROM live_accounts a JOIN users u ON u.id=a.id
                CROSS JOIN organization_settings s WHERE a.id=? AND s.id=1
                """,
                (rs, n) ->
                    new Account(rs.getInt(1), rs.getBoolean(2), rs.getBoolean(3), rs.getString(4)),
                userId);
        if (rows.isEmpty()
            && !Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM organization_settings WHERE id=1)",
                    Boolean.class))) {
          SecurityContextHolder.clearContext();
          logger.error("Organization settings are unavailable, requestId=" + requestId(request));
          ProblemResponses.write(
              json,
              request,
              response,
              HttpStatus.INTERNAL_SERVER_ERROR,
              "INTERNAL_ERROR",
              "Authentication is temporarily unavailable.");
          return;
        }
        if (rows.isEmpty() || rows.getFirst().version() != version) {
          unauthorized(request, response);
          return;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (rows.getFirst().mustChange()
            && !path.equals("/api/v1/auth/change-password")
            && !path.equals("/api/v1/auth/me")) {
          ProblemResponses.write(
              json,
              request,
              response,
              HttpStatus.FORBIDDEN,
              "PASSWORD_CHANGE_REQUIRED",
              "Change the temporary password before continuing.");
          return;
        }
        if (java.util.Set.of("RESETTING", "RESET_FAILED").contains(rows.getFirst().state())
            && (!rows.getFirst().protectedPrincipal()
                || !recoveryRoute(path, request.getMethod()))) {
          ProblemResponses.write(
              json,
              request,
              response,
              HttpStatus.SERVICE_UNAVAILABLE,
              "MAINTENANCE_MODE",
              "Organization reset is in progress; only protected recovery operations are available.");
          return;
        }
      } catch (org.springframework.dao.DataAccessException ex) {
        SecurityContextHolder.clearContext();
        logger.error(
            "Live account check failed, requestId="
                + requestId(request)
                + ", cause="
                + ex.getClass().getName());
        if (!response.isCommitted()) {
          boolean unavailable = ProblemResponses.connectionUnavailable(ex);
          ProblemResponses.write(
              json,
              request,
              response,
              unavailable ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.INTERNAL_SERVER_ERROR,
              unavailable ? "SERVICE_UNAVAILABLE" : "INTERNAL_ERROR",
              "Authentication is temporarily unavailable.");
        }
        return;
      }
    }
    chain.doFilter(request, response);
  }

  private static boolean recoveryRoute(String path, String method) {
    return switch (method) {
      case "GET" ->
          java.util.Set.of(
                  "/api/v1/health",
                  "/api/v1/auth/csrf",
                  "/api/v1/auth/me",
                  "/api/v1/system/factory-reset/status")
              .contains(path);
      case "POST" ->
          java.util.Set.of(
                  "/api/v1/auth/login",
                  "/api/v1/auth/refresh",
                  "/api/v1/auth/logout",
                  "/api/v1/auth/change-password",
                  "/api/v1/system/factory-reset/resume-prepare",
                  "/api/v1/system/factory-reset/resume")
              .contains(path);
      default -> false;
    };
  }

  private void unauthorized(HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    SecurityContextHolder.clearContext();
    response.setHeader("WWW-Authenticate", "Bearer");
    ProblemResponses.write(
        json,
        request,
        response,
        HttpStatus.UNAUTHORIZED,
        "AUTH_REQUIRED",
        "Authentication is required.");
  }

  private static String requestId(HttpServletRequest request) {
    return java.util.Objects.toString(request.getAttribute("requestId"), "");
  }
}
