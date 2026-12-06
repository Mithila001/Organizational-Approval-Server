package com.oas.server.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.HttpRequestMethodNotSupportedException;

class ApiErrorsTest {
  @Test
  void intentionalAndUnexpectedFailuresStayDistinct() {
    var handler = new ApiErrors();
    var request = new MockHttpServletRequest();
    assertEquals(
        HttpStatus.BAD_REQUEST,
        handler.badRequest(new InvalidInput("private"), request).getStatusCode());
    assertEquals(
        HttpStatus.FORBIDDEN,
        handler.forbidden(new ForbiddenOperation("private"), request).getStatusCode());
    assertEquals(
        HttpStatus.INTERNAL_SERVER_ERROR,
        handler.unexpected(new IllegalArgumentException("private"), request).getStatusCode());
    assertEquals(
        HttpStatus.INTERNAL_SERVER_ERROR,
        handler.unexpected(new SecurityException("private"), request).getStatusCode());
  }

  @Test
  void onlyKnownUniqueConstraintsBecomeConflicts() {
    var known =
        new org.postgresql.util.PSQLException(
            new org.postgresql.util.ServerErrorMessage(
                "SERROR\u0000C23505\u0000Mduplicate\u0000nusers_username\u0000\u0000"));
    var unknown =
        new org.postgresql.util.PSQLException(
            new org.postgresql.util.ServerErrorMessage(
                "SERROR\u0000C23505\u0000Mduplicate\u0000nother_key\u0000\u0000"));
    var handler = new ApiErrors();
    var request = new MockHttpServletRequest();
    var controller = org.mockito.Mockito.mock(com.oas.server.user.AccountLifecycleController.class);
    var method =
        java.util.Arrays.stream(
                com.oas.server.user.AccountLifecycleController.class.getDeclaredMethods())
            .filter(candidate -> candidate.getName().equals("create"))
            .findFirst()
            .orElseThrow();
    request.setAttribute(
        org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE,
        new org.springframework.web.method.HandlerMethod(controller, method));
    assertEquals(
        HttpStatus.CONFLICT,
        handler
            .integrity(
                new org.springframework.dao.DataIntegrityViolationException("private", known),
                request)
            .getStatusCode());
    assertEquals(
        HttpStatus.INTERNAL_SERVER_ERROR,
        handler
            .integrity(
                new org.springframework.dao.DataIntegrityViolationException("private", unknown),
                request)
            .getStatusCode());
    request.removeAttribute(
        org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
    assertEquals(
        HttpStatus.INTERNAL_SERVER_ERROR,
        handler
            .integrity(
                new org.springframework.dao.DataIntegrityViolationException("private", known),
                request)
            .getStatusCode());
  }

  @Test
  void listValidationReportsTheFieldWithoutEchoingInput() {
    var error =
        org.junit.jupiter.api.Assertions.assertThrows(
            ContractProblem.class, () -> new ListQuery(0, 101, null, null));
    assertEquals("INVALID_REQUEST", error.code());
    assertEquals(
        "size",
        ((Map<?, ?>) ((java.util.List<?>) error.properties().get("errors")).getFirst())
            .get("field"));
  }

  @Test
  void protectsReservedPropertiesAndUsesCorrelationInstance() {
    var request = new MockHttpServletRequest("GET", "/private");
    request.setAttribute("requestId", "a3a7a952-99ee-4c97-b76c-d40e05f11111");
    var error =
        new ContractProblem(
            HttpStatus.BAD_REQUEST,
            "EXPECTED",
            "Safe detail",
            Map.of("code", "OVERRIDE", "requestId", "other", "mode", "REQUIRED"));
    var body = new ApiErrors().contract(error, request).getBody();
    assertEquals("EXPECTED", body.getProperties().get("code"));
    assertEquals("a3a7a952-99ee-4c97-b76c-d40e05f11111", body.getProperties().get("requestId"));
    assertEquals("REQUIRED", body.getProperties().get("mode"));
    assertEquals("urn:uuid:a3a7a952-99ee-4c97-b76c-d40e05f11111", body.getInstance().toString());
  }

  @Test
  void preservesAllowHeader() {
    var error = new HttpRequestMethodNotSupportedException("POST", java.util.Set.of("GET"));
    var response = new ApiErrors().unsupportedMethod(error, new MockHttpServletRequest());
    assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
    assertEquals(java.util.Set.of(HttpMethod.GET), response.getHeaders().getAllow());
  }
}
