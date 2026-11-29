package com.oas.server.security;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.core.env.Environment;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
  public record Credentials(
      @NotBlank @jakarta.validation.constraints.Size(max = 128) String username,
      @NotBlank @jakarta.validation.constraints.Size(max = 128) String password) {}

  public record PasswordChange(
      @NotBlank @jakarta.validation.constraints.Size(max = 128) String currentPassword,
      @NotBlank @jakarta.validation.constraints.Size(min = 12, max = 128) String newPassword) {}

  private static final String COOKIE = "oas_refresh";
  private final AuthenticationService authentication;
  private final LoginThrottle throttle;
  private final Environment environment;

  public AuthController(
      AuthenticationService authentication, LoginThrottle throttle, Environment environment) {
    this.authentication = authentication;
    this.throttle = throttle;
    this.environment = environment;
  }

  public record CsrfResponse(String token) {}

  @GetMapping("/csrf")
  ResponseEntity<CsrfResponse> csrf(@Parameter(hidden = true) CsrfToken token) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(new CsrfResponse(token.getToken()));
  }

  @PostMapping("/login")
  ResponseEntity<AuthenticationService.AccessToken> login(
      @Valid @RequestBody Credentials credentials,
      HttpServletRequest request,
      HttpServletResponse response) {
    String key =
        request.getRemoteAddr()
            + ":"
            + credentials.username().trim().toLowerCase(java.util.Locale.ROOT);
    throttle.check(key);
    AuthenticationService.LoginResult result;
    try {
      result = authentication.login(credentials.username(), credentials.password());
      throttle.succeeded(key);
    } catch (AuthenticationService.AuthenticationFailure failure) {
      throttle.failed(key);
      throw failure;
    }
    setCookie(response, result.refresh(), secure(request));
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result.access());
  }

  @PostMapping("/refresh")
  ResponseEntity<AuthenticationService.AccessToken> refresh(
      HttpServletRequest request, HttpServletResponse response) {
    String key = "refresh:" + request.getRemoteAddr();
    throttle.check(key);
    AuthenticationService.LoginResult result;
    try {
      result = authentication.refresh(cookie(request));
      throttle.succeeded(key);
    } catch (AuthenticationService.AuthenticationFailure failure) {
      throttle.failed(key);
      throw failure;
    }
    setCookie(response, result.refresh(), secure(request));
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result.access());
  }

  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @PostMapping("/logout")
  ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
    authentication.logout(cookie(request));
    clearCookie(response, secure(request));
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  @io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
  @GetMapping("/me")
  ResponseEntity<AuthenticationService.Profile> me(@AuthenticationPrincipal Jwt jwt) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(authentication.profile(java.util.UUID.fromString(jwt.getSubject())));
  }

  @io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
  @io.swagger.v3.oas.annotations.responses.ApiResponse(
      responseCode = "204",
      description = "Completed")
  @PostMapping("/change-password")
  ResponseEntity<Void> changePassword(
      @AuthenticationPrincipal Jwt jwt,
      @Valid @RequestBody PasswordChange request,
      HttpServletResponse response,
      HttpServletRequest servletRequest) {
    authentication.changePassword(
        java.util.UUID.fromString(jwt.getSubject()),
        request.currentPassword(),
        request.newPassword());
    clearCookie(response, secure(servletRequest));
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  private static String cookie(HttpServletRequest request) {
    if (request.getCookies() != null)
      for (Cookie cookie : request.getCookies())
        if (COOKIE.equals(cookie.getName())) return cookie.getValue();
    return null;
  }

  private boolean secure(HttpServletRequest request) {
    return request.isSecure()
        || (!environment.matchesProfiles("dev")
            && !(environment.matchesProfiles("demo")
                && environment.getProperty("OAS_DEMO_LOCAL_HTTP", Boolean.class, false)));
  }

  private static void setCookie(HttpServletResponse response, String value, boolean secure) {
    response.addHeader(
        "Set-Cookie",
        COOKIE
            + "="
            + value
            + "; Path=/api/v1/auth; HttpOnly; SameSite=Lax; Max-Age=604800"
            + (secure ? "; Secure" : ""));
  }

  private static void clearCookie(HttpServletResponse response, boolean secure) {
    response.addHeader(
        "Set-Cookie",
        COOKIE
            + "=; Path=/api/v1/auth; HttpOnly; SameSite=Lax; Max-Age=0"
            + (secure ? "; Secure" : ""));
  }
}
