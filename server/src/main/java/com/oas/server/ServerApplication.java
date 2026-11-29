package com.oas.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@io.swagger.v3.oas.annotations.security.SecurityScheme(
    name = "bearerAuth",
    type = io.swagger.v3.oas.annotations.enums.SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT")
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class ServerApplication {

  @org.springframework.context.annotation.Bean
  org.springdoc.core.customizers.OpenApiCustomizer problemResponses() {
    return api -> {
      api.getComponents()
          .getSchemas()
          .putAll(
              io.swagger.v3.core.converter.ModelConverters.getInstance()
                  .read(com.oas.server.common.ApiErrors.Problem.class));
      api.getPaths()
          .forEach(
              (path, item) ->
                  item.readOperations()
                      .forEach(
                          operation -> {
                            if (operation.getRequestBody() != null
                                || (operation.getParameters() != null
                                    && !operation.getParameters().isEmpty()))
                              operation
                                  .getResponses()
                                  .putIfAbsent("400", problem("Invalid request"));
                            if (!path.equals("/api/v1/health"))
                              operation
                                  .getResponses()
                                  .putIfAbsent("500", problem("Unexpected error"));
                            if (operation.getSecurity() != null
                                && !operation.getSecurity().isEmpty()) {
                              operation
                                  .getResponses()
                                  .putIfAbsent(
                                      "401", problem("Authentication required or invalid"));
                              operation
                                  .getResponses()
                                  .putIfAbsent(
                                      "403", problem("Access denied or password change required"));
                            }
                            if (path.equals("/api/v1/auth/login")
                                || path.equals("/api/v1/auth/refresh")) {
                              operation
                                  .getResponses()
                                  .putIfAbsent("401", problem("Authentication failed"));
                              operation
                                  .getResponses()
                                  .putIfAbsent("429", problem("Rate limit exceeded"));
                            }
                            if (path.equals("/api/v1/auth/login")
                                || path.equals("/api/v1/auth/refresh")
                                || path.equals("/api/v1/auth/logout"))
                              operation
                                  .getResponses()
                                  .putIfAbsent("403", problem("CSRF validation failed"));
                            if (!path.equals("/api/v1/health"))
                              operation
                                  .getResponses()
                                  .forEach(
                                      (status, response) -> {
                                        if (status.startsWith("4") || status.startsWith("5"))
                                          response.setContent(problem("Error").getContent());
                                      });
                          }));
    };
  }

  private static io.swagger.v3.oas.models.responses.ApiResponse problem(String description) {
    return new io.swagger.v3.oas.models.responses.ApiResponse()
        .description(description)
        .content(
            new io.swagger.v3.oas.models.media.Content()
                .addMediaType(
                    "application/problem+json",
                    new io.swagger.v3.oas.models.media.MediaType()
                        .schema(
                            new io.swagger.v3.oas.models.media.Schema<>()
                                .$ref("#/components/schemas/Problem"))));
  }

  public static void main(String[] args) {
    SpringApplication.run(ServerApplication.class, args);
  }
}
