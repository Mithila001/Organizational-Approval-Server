package com.oas.server.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("oas")
public record FoundationProperties(
    @Valid @NotNull Scanner scanner,
    @Valid @NotNull Storage storage,
    @Valid @NotNull Limits limits,
    @Valid @NotNull Jwt jwt,
    @NotNull List<String> allowedOrigins) {
  public record Scanner(
      boolean enabled,
      @NotBlank String host,
      @Min(1) @Max(65535) int port,
      @NotNull Duration timeout,
      @NotNull Duration scanTimeout) {

    @jakarta.validation.constraints.AssertTrue(
        message = "scanner timeout must be between 1ms and 30s")
    public boolean isTimeoutValid() {
      return timeout != null
          && timeout.toMillis() >= 1
          && timeout.toMillis() <= 30000
          && scanTimeout != null
          && scanTimeout.toMillis() >= 1
          && scanTimeout.toMillis() <= 30000;
    }
  }

  public record Storage(@NotNull Path mediaRoot, @Min(1) long minimumFreeBytes) {}

  public record Limits(
      @Min(1) long imageBytes,
      @Min(1) long pdfBytes,
      @Min(1) int attachments,
      @Min(1) long aggregateBytes) {}

  public record Jwt(
      boolean enabled,
      String issuer,
      String audience,
      Path privateKey,
      Path publicKey,
      @NotNull Duration accessLifetime,
      @NotNull Duration refreshIdle,
      @NotNull Duration refreshAbsolute) {
    @jakarta.validation.constraints.AssertTrue(message = "JWT settings are required when enabled")
    public boolean isValid() {
      return accessLifetime != null
          && !accessLifetime.isNegative()
          && !accessLifetime.isZero()
          && refreshIdle != null
          && !refreshIdle.isNegative()
          && !refreshIdle.isZero()
          && refreshAbsolute != null
          && refreshAbsolute.compareTo(refreshIdle) >= 0
          && (!enabled
              || (issuer != null
                  && !issuer.isBlank()
                  && audience != null
                  && !audience.isBlank()
                  && privateKey != null
                  && publicKey != null));
    }
  }
}
