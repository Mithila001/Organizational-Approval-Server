package com.oas.server.common;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Counts API responses without recording routes, identities or request content. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ApiMetricsFilter extends OncePerRequestFilter {
  private final MeterRegistry meters;

  public ApiMetricsFilter(MeterRegistry meters) {
    this.meters = meters;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI().substring(request.getContextPath().length());
    return !path.equals("/api/v1") && !path.startsWith("/api/v1/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    var sample = Timer.start(meters);
    boolean failed = false;
    try {
      chain.doFilter(request, response);
    } catch (IOException | ServletException | RuntimeException failure) {
      failed = true;
      throw failure;
    } finally {
      int status = failed ? 500 : response.getStatus();
      String category = status >= 100 && status <= 599 ? status / 100 + "xx" : "other";
      sample.stop(meters.timer("oas.api.requests", "status", category));
    }
  }
}
