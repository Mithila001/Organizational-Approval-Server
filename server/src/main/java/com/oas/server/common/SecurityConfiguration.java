package com.oas.server.common;

import com.oas.server.security.LiveAccountFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfiguration {
  @Bean
  CorsConfigurationSource cors(FoundationProperties properties) {
    var origins = properties.allowedOrigins().stream().filter(origin -> !origin.isBlank()).toList();
    if (origins.stream().anyMatch(origin -> origin.equals("*")))
      throw new IllegalStateException("OAS_ALLOWED_ORIGINS must contain exact origins, never '*'");
    var cors = new CorsConfiguration();
    cors.setAllowedOrigins(origins);
    cors.setAllowCredentials(true);
    cors.setAllowedMethods(java.util.List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    cors.setAllowedHeaders(java.util.List.of("Authorization", "Content-Type", "X-XSRF-TOKEN"));
    cors.setMaxAge(600L);
    var source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/api/**", cors);
    return source;
  }

  @Bean
  SecurityFilterChain security(HttpSecurity http, LiveAccountFilter liveAccountFilter)
      throws Exception {
    var bearer =
        new org.springframework.security.oauth2.server.resource.web
            .BearerTokenAuthenticationEntryPoint();
    org.springframework.security.web.AuthenticationEntryPoint unauthorized =
        (request, response, exception) -> {
          bearer.commence(request, response, exception);
          writeError(response, 401, "AUTH_REQUIRED", (String) request.getAttribute("requestId"));
        };
    return http.cors(org.springframework.security.config.Customizer.withDefaults())
        .csrf(
            csrf ->
                csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                    .requireCsrfProtectionMatcher(
                        request ->
                            "POST".equals(request.getMethod())
                                && java.util.Set.of(
                                        "/api/v1/auth/login",
                                        "/api/v1/auth/refresh",
                                        "/api/v1/auth/logout")
                                    .contains(request.getRequestURI())))
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(HttpMethod.GET, "/api/v1/health", "/api/v1/auth/csrf")
                    .permitAll()
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/v1/auth/login",
                        "/api/v1/auth/refresh",
                        "/api/v1/auth/logout")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .oauth2ResourceServer(
            resource ->
                resource
                    .authenticationEntryPoint(unauthorized)
                    .jwt(org.springframework.security.config.Customizer.withDefaults()))
        .addFilterAfter(
            liveAccountFilter,
            org.springframework.security.oauth2.server.resource.web.authentication
                .BearerTokenAuthenticationFilter.class)
        .exceptionHandling(
            errors ->
                errors
                    .authenticationEntryPoint(unauthorized)
                    .accessDeniedHandler(
                        (request, response, exception) ->
                            writeError(
                                response,
                                403,
                                "FORBIDDEN",
                                (String) request.getAttribute("requestId"))))
        .build();
  }

  private static void writeError(
      HttpServletResponse response, int status, String code, String requestId) throws IOException {
    response.setStatus(status);
    response.setContentType("application/problem+json");
    response.setCharacterEncoding("UTF-8");
    response
        .getWriter()
        .write(
            "{\"type\":\"about:blank\",\"title\":\""
                + (status == 401 ? "Unauthorized" : "Forbidden")
                + "\",\"status\":"
                + status
                + ",\"code\":\""
                + code
                + "\",\"detail\":\"Access denied.\",\"requestId\":\""
                + requestId
                + "\"}");
  }
}
