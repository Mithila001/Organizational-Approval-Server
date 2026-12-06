package com.oas.server.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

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
        handler
            .badRequest(
                new InvalidInput(
                    new ErrorDefinition(
                        "INVALID_REQUEST",
                        HttpStatus.BAD_REQUEST,
                        ErrorDefinition.FailureKind.EXPECTED,
                        "Invalid request.")),
                request)
            .getStatusCode());
    assertEquals(
        HttpStatus.FORBIDDEN, handler.forbidden(new ForbiddenOperation(), request).getStatusCode());
    assertEquals(
        HttpStatus.INTERNAL_SERVER_ERROR,
        handler.unexpected(new IllegalArgumentException("private"), request).getStatusCode());
    assertEquals(
        HttpStatus.INTERNAL_SERVER_ERROR,
        handler.unexpected(new SecurityException("private"), request).getStatusCode());
  }

  @Test
  void invalidInputUsesItsTypedDefinition() {
    var definition =
        new ErrorDefinition(
            "INVALID_SCOPE",
            HttpStatus.BAD_REQUEST,
            ErrorDefinition.FailureKind.EXPECTED,
            "Selected IDs do not match scope mode.");
    var response =
        new ApiErrors().badRequest(new InvalidInput(definition), new MockHttpServletRequest());

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    assertEquals("INVALID_SCOPE", response.getBody().getProperties().get("code"));
    assertEquals("Selected IDs do not match scope mode.", response.getBody().getDetail());
  }

  @Test
  void unclassifiedMissingRowsAreTechnical() {
    var handler = new ApiErrors();
    var request = new MockHttpServletRequest();
    assertEquals(
        HttpStatus.INTERNAL_SERVER_ERROR,
        handler
            .missingRow(new org.springframework.dao.EmptyResultDataAccessException(1), request)
            .getStatusCode());
  }

  @Test
  void integrityFailuresWithoutOperationContextRemainTechnical() {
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
    assertEquals(
        HttpStatus.INTERNAL_SERVER_ERROR,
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
    assertEquals(
        HttpStatus.INTERNAL_SERVER_ERROR,
        handler
            .integrity(
                new org.springframework.dao.DataIntegrityViolationException("private", known),
                request)
            .getStatusCode());
  }

  @Test
  void owningWriteCanTranslateItsKnownConstraintWithSafeFieldIssue() {
    var failure =
        new org.postgresql.util.PSQLException(
            new org.postgresql.util.ServerErrorMessage(
                "SERROR\u0000C23505\u0000Mduplicate\u0000nusers_username\u0000\u0000"));
    var translated = UniqueConstraintErrors.translate(failure, "users_username");
    assertEquals("DUPLICATE_USERNAME", translated.code());
    assertEquals(HttpStatus.CONFLICT, translated.status());
    assertEquals(failure, translated.getCause());
    assertEquals(
        "username",
        ((Map<?, ?>) ((java.util.List<?>) translated.properties().get("errors")).getFirst())
            .get("field"));
    assertEquals(null, UniqueConstraintErrors.translate(failure, "other_key"));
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
            new ErrorDefinition(
                "EXPECTED",
                HttpStatus.BAD_REQUEST,
                ErrorDefinition.FailureKind.EXPECTED,
                "Safe detail"),
            Map.of("code", "OVERRIDE", "requestId", "other", "mode", "REQUIRED"),
            null);
    var body = new ApiErrors().contract(error, request).getBody();
    assertEquals("EXPECTED", body.getProperties().get("code"));
    assertEquals("a3a7a952-99ee-4c97-b76c-d40e05f11111", body.getProperties().get("requestId"));
    assertEquals("REQUIRED", body.getProperties().get("mode"));
    assertEquals("urn:uuid:a3a7a952-99ee-4c97-b76c-d40e05f11111", body.getInstance().toString());
  }

  @Test
  void rejectsMalformedOptionalExtensionValues() {
    var request = new MockHttpServletRequest("GET", "/private");
    var error =
        new ContractProblem(
            new ErrorDefinition(
                "EXPECTED",
                HttpStatus.BAD_REQUEST,
                ErrorDefinition.FailureKind.EXPECTED,
                "Safe detail"),
            Map.of(
                "mode", "unexpected",
                "version", "1",
                "field", Map.of("secret", "value")),
            null);

    var body = new ApiErrors().contract(error, request).getBody();

    assertFalse(body.getProperties().containsKey("mode"));
    assertFalse(body.getProperties().containsKey("version"));
    assertFalse(body.getProperties().containsKey("field"));
  }

  @Test
  void createsOneServerCorrelationIdWhenTheFilterAttributeIsMissing() {
    var response =
        new ApiErrors()
            .badRequest(
                new InvalidInput(
                    new ErrorDefinition(
                        "INVALID_REQUEST",
                        HttpStatus.BAD_REQUEST,
                        ErrorDefinition.FailureKind.EXPECTED,
                        "Safe input detail")),
                new MockHttpServletRequest());
    String id = response.getHeaders().getFirst("X-Request-Id");
    assertEquals(id, response.getBody().getProperties().get("requestId"));
    assertEquals("urn:uuid:" + id, response.getBody().getInstance().toString());
    org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> java.util.UUID.fromString(id));
  }

  @Test
  void missingMultipartPartReportsTheSubmittedPartName() {
    var error =
        new org.springframework.web.multipart.support.MissingServletRequestPartException("file");
    var response = new ApiErrors().invalid(error, new MockHttpServletRequest());
    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    assertEquals(
        "file",
        ((Map<?, ?>)
                ((java.util.List<?>) response.getBody().getProperties().get("errors")).getFirst())
            .get("field"));
  }

  @Test
  void typedKnownInputPreservesItsDefinitionAndFieldIssue() {
    var definition =
        new ErrorDefinition(
            "INVALID_REQUEST",
            HttpStatus.BAD_REQUEST,
            ErrorDefinition.FailureKind.EXPECTED,
            "The delegation target is invalid.");
    var error = new InvalidInput(definition, "targets");
    var response = new ApiErrors().badRequest(error, new MockHttpServletRequest());
    assertEquals("The delegation target is invalid.", response.getBody().getDetail());
    assertEquals(
        "targets",
        ((ApiErrors.Issue)
                ((java.util.List<?>) response.getBody().getProperties().get("errors")).getFirst())
            .field());
  }

  @Test
  void preservesAllowHeader() {
    var error = new HttpRequestMethodNotSupportedException("POST", java.util.Set.of("GET"));
    var response = new ApiErrors().unsupportedMethod(error, new MockHttpServletRequest());
    assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
    assertEquals(java.util.Set.of(HttpMethod.GET), response.getHeaders().getAllow());
  }
}
