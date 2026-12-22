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

  @Test
  void integralLongCredentialVersionRemainsValidForLiveAccountCheck() throws Exception {
    var jdbc = mock(JdbcTemplate.class);
    var resultSet = mock(java.sql.ResultSet.class);
    when(resultSet.getInt(1)).thenReturn(7);
    when(resultSet.getBoolean(2)).thenReturn(true);
    when(resultSet.getBoolean(3)).thenReturn(true);
    when(resultSet.getString(4)).thenReturn("ACTIVE");
    when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
        .thenAnswer(
            invocation -> {
              RowMapper<?> mapper = invocation.getArgument(1);
              return java.util.List.of(mapper.mapRow(resultSet, 0));
            });
    var jwt =
        Jwt.withTokenValue("token")
            .header("alg", "RS256")
            .subject(UUID.randomUUID().toString())
            .issuedAt(Instant.now())
            .claim("credential_version", 7L)
            .build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    var request = new MockHttpServletRequest("GET", "/api/v1/users");
    var response = new MockHttpServletResponse();

    new LiveAccountFilter(jdbc, new JsonMapper())
        .doFilter(request, response, new MockFilterChain());

    assertEquals(403, response.getStatus());
    org.junit.jupiter.api.Assertions.assertTrue(
        response.getContentAsString().contains("PASSWORD_CHANGE_REQUIRED"));
  }

  @Test
  void negativeCredentialVersionIsRejected() {
    org.junit.jupiter.api.Assertions.assertNull(LiveClaimsValidator.credentialVersion(-1));
    org.junit.jupiter.api.Assertions.assertEquals(0, LiveClaimsValidator.credentialVersion(0));
  }
}
