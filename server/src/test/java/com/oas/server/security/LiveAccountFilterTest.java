package com.oas.server.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import tools.jackson.databind.json.JsonMapper;

class LiveAccountFilterTest {
  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void databaseFailureDoesNotLookLikeInvalidCredentials() throws Exception {
    var jdbc = mock(JdbcTemplate.class);
    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
        .thenThrow(
            new DataAccessResourceFailureException(
                "private database detail",
                new java.sql.SQLTransientConnectionException("private connection detail")));
    var jwt =
        Jwt.withTokenValue("token")
            .header("alg", "RS256")
            .subject(UUID.randomUUID().toString())
            .issuedAt(Instant.now())
            .claim("credential_version", 1)
            .build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    var request = new MockHttpServletRequest("GET", "/api/v1/users");
    request.setAttribute("requestId", "test-id");
    var response = new MockHttpServletResponse();

    new LiveAccountFilter(jdbc, new JsonMapper())
        .doFilter(request, response, new MockFilterChain());

    assertEquals(503, response.getStatus());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
    org.junit.jupiter.api.Assertions.assertFalse(
        response.getContentAsString().contains("private database detail"));
  }

  @Test
  void malformedIdentityClaimsAreRejectedBeforeDatabaseLookup() throws Exception {
    var jdbc = mock(JdbcTemplate.class);
    var filter = new LiveAccountFilter(jdbc, new JsonMapper());
    var response = new MockHttpServletResponse();
    var request = new MockHttpServletRequest("GET", "/api/v1/users");
    var missingSubject =
        Jwt.withTokenValue("token")
            .header("alg", "RS256")
            .issuedAt(Instant.now())
            .claim("credential_version", 1)
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(new JwtAuthenticationToken(missingSubject));
    filter.doFilter(request, response, new MockFilterChain());
    assertEquals(401, response.getStatus());
    org.mockito.Mockito.verifyNoInteractions(jdbc);

    SecurityContextHolder.clearContext();
    response = new MockHttpServletResponse();
    var fractionalVersion =
        Jwt.withTokenValue("token")
            .header("alg", "RS256")
            .subject(UUID.randomUUID().toString())
            .issuedAt(Instant.now())
            .claim("credential_version", 1.5)
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(new JwtAuthenticationToken(fractionalVersion));
    filter.doFilter(request, response, new MockFilterChain());
    assertEquals(401, response.getStatus());
    org.mockito.Mockito.verifyNoInteractions(jdbc);
  }
}
