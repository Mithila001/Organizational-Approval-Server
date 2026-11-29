package com.oas.server.security;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import com.oas.server.common.FoundationProperties;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
public class JwtConfiguration {
  @Bean
  RSAKey signingKey(FoundationProperties properties) throws Exception {
    var settings = properties.jwt();
    if (!settings.enabled()) throw new IllegalStateException("OAS_JWT_ENABLED must be true");
    var factory = KeyFactory.getInstance("RSA");
    var privateKey =
        (RSAPrivateKey)
            factory.generatePrivate(new PKCS8EncodedKeySpec(pem(settings.privateKey())));
    var publicKey =
        (RSAPublicKey) factory.generatePublic(new X509EncodedKeySpec(pem(settings.publicKey())));
    if (publicKey.getModulus().bitLength() < 2048
        || !publicKey.getModulus().equals(privateKey.getModulus()))
      throw new IllegalStateException("JWT requires a matching RSA key pair of at least 2048 bits");
    return new RSAKey.Builder(publicKey).privateKey(privateKey).keyID("oas-signing-key").build();
  }

  private static byte[] pem(java.nio.file.Path path) throws Exception {
    String value =
        Files.readString(path).replaceAll("-----BEGIN [^-]+-----|-----END [^-]+-----|\\s", "");
    return Base64.getDecoder().decode(value);
  }

  @Bean
  JwtEncoder jwtEncoder(RSAKey key) {
    return new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(key)));
  }

  @Bean
  JwtDecoder jwtDecoder(RSAKey key, FoundationProperties properties) throws Exception {
    var decoder =
        NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey())
            .signatureAlgorithm(SignatureAlgorithm.RS256)
            .build();
    decoder.setJwtValidator(
        new LiveClaimsValidator(properties.jwt().issuer(), properties.jwt().audience()));
    return decoder;
  }
}
