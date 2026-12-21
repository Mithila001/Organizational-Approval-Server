package com.oas.server.common;

import com.oas.server.security.LiveAccountFilter;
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
  org.springframework.boot.web.servlet.FilterRegistrationBean<LiveAccountFilter>
      liveAccountRegistration(LiveAccountFilter filter) {
    var registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(filter);
    registration.setEnabled(false);
    return registration;
  }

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
  SecurityFilterChain security(
      HttpSecurity http,
      LiveAccountFilter liveAccountFilter,
      tools.jackson.databind.json.JsonMapper json,
      org.springframework.core.env.Environment environment)
      throws Exception {
    var bearer =
        new org.springframework.security.oauth2.server.resource.web
            .BearerTokenAuthenticationEntryPoint();
    org.springframework.security.web.AuthenticationEntryPoint unauthorized =
        (request, response, exception) -> {
          bearer.commence(request, response, exception);
          ProblemResponses.write(
              json,
              request,
              response,
              org.springframework.http.HttpStatus.valueOf(response.getStatus()),
              "AUTH_REQUIRED",
              "Authentication is required.");
        };
    var csrfCookies = CookieCsrfTokenRepository.withHttpOnlyFalse();
    if (environment.matchesProfiles("prod"))
      csrfCookies.setCookieCustomizer(cookie -> cookie.secure(true).sameSite("Lax"));
    return http.cors(org.springframework.security.config.Customizer.withDefaults())
        .csrf(
            csrf ->
                csrf.csrfTokenRepository(csrfCookies)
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
                            ProblemResponses.write(
                                json,
                                request,
                                response,
                                org.springframework.http.HttpStatus.FORBIDDEN,
                                "FORBIDDEN",
                                "Access denied.")))
        .build();
  }
}
