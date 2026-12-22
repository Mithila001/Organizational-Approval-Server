package com.oas.server.security;

import java.math.BigDecimal;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;

final class LiveClaimsValidator implements OAuth2TokenValidator<Jwt> {
  private final OAuth2TokenValidator<Jwt> standard;
  private final String audience;

  LiveClaimsValidator(String issuer, String audience) {
    this.standard = JwtValidators.createDefaultWithIssuer(issuer);
    this.audience = audience;
  }

  @Override
  public OAuth2TokenValidatorResult validate(Jwt jwt) {
    var result = standard.validate(jwt);
    if (result.hasErrors()) return result;
    if (jwt.getAudience() == null
        || !jwt.getAudience().contains(audience)
        || jwt.getExpiresAt() == null
        || jwt.getIssuedAt() == null
        || jwt.getSubject() == null
        || jwt.getId() == null
        || credentialVersion(jwt.getClaim("credential_version")) == null)
      return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
    try {
      java.util.UUID.fromString(jwt.getSubject());
    } catch (IllegalArgumentException invalid) {
      return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
    }
    return OAuth2TokenValidatorResult.success();
  }

  static Integer credentialVersion(Object claim) {
    if (!(claim instanceof Number number)) return null;
    try {
      int version = new BigDecimal(number.toString()).intValueExact();
      return version < 0 ? null : version;
    } catch (NumberFormatException | ArithmeticException invalid) {
      return null;
    }
  }
}
