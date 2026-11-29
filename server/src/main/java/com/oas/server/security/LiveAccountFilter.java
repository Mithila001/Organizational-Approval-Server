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
                "SELECT credential_version,must_change_password FROM users WHERE id=? AND account_status='ACTIVE'",
                (rs, n) -> new Account(rs.getInt(1), rs.getBoolean(2)),
                userId);
        Object claim = jwt.getClaims().get("credential_version");
        if (!(claim instanceof Number version)
            || rows.isEmpty()
            || rows.getFirst().version() != version.intValue()) {
          unauthorized(request, response);
          return;
        }
        String path = request.getRequestURI();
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
      } catch (RuntimeException ex) {
        unauthorized(request, response);
        return;
      }
    }
    chain.doFilter(request, response);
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
