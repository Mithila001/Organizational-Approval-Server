package com.oas.server.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ApiMetricsFilterTest {
  @Test
  void countsApiStatusWithoutRecordingPaths() throws Exception {
    var registry = new SimpleMeterRegistry();
    var filter = new ApiMetricsFilter(registry);
    var request = new MockHttpServletRequest("GET", "/api/v1/letters/private-id");
    var response = new MockHttpServletResponse();
    response.setStatus(404);
    filter.doFilter(request, response, new MockFilterChain());
    assertEquals(1, registry.get("oas.api.requests").tag("status", "4xx").timer().count());
    assertEquals(1, registry.getMeters().size());
    var nonApi = new MockHttpServletRequest("GET", "/other");
    filter.doFilter(nonApi, new MockHttpServletResponse(), new MockFilterChain());
    assertEquals(1, registry.get("oas.api.requests").tag("status", "4xx").timer().count());
  }

  @Test
  void recordsUnhandledFailuresWithoutChangingTheResponse() {
    var registry = new SimpleMeterRegistry();
    var filter = new ApiMetricsFilter(registry);
    var request = new MockHttpServletRequest("POST", "/api/v1/letters");
    var response = new MockHttpServletResponse();
    assertThrows(
        ServletException.class,
        () ->
            filter.doFilter(
                request,
                response,
                (ignoredRequest, ignoredResponse) -> {
                  throw new ServletException("failure");
                }));
    assertEquals(200, response.getStatus());
    assertEquals(1, registry.get("oas.api.requests").tag("status", "5xx").timer().count());
  }
}
