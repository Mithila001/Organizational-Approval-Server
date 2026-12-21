package com.oas.server;

import com.oas.server.user.InitializationRequestGuard;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@io.swagger.v3.oas.annotations.OpenAPIDefinition(
    info =
        @io.swagger.v3.oas.annotations.info.Info(
            title = "OpenAPI definition",
            version = "0.1.0-alpha.1"))
@io.swagger.v3.oas.annotations.security.SecurityScheme(
    name = "bearerAuth",
    type = io.swagger.v3.oas.annotations.enums.SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT")
@SpringBootApplication
@ConfigurationPropertiesScan
public class ServerApplication {

  @Configuration(proxyBeanMethods = false)
  @EnableScheduling
  @ConditionalOnProperty(
      name = "oas.scheduling.enabled",
      havingValue = "true",
      matchIfMissing = true)
  static class BackgroundJobs {}

  @org.springframework.context.annotation.Bean
  @ConditionalOnProperty(name = "OAS_ONESHOT", havingValue = "restore-validate")
  org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy stagedRestoreMigration(
      org.springframework.core.env.Environment environment) {
    String role = InitializationRequestGuard.runtimeRole(environment);
    String stage = InitializationRequestGuard.stagingDatabase(environment, role);
    return flyway -> {
      try (var connection = flyway.getConfiguration().getDataSource().getConnection();
          var statement = connection.createStatement();
          var identity = statement.executeQuery("SELECT current_database(),current_user")) {
        if (!identity.next()
            || !stage.equals(identity.getString(1))
            || !role.equals(identity.getString(2)))
          throw new IllegalStateException(
              "Refusing migrations outside the requested staging database");
      } catch (java.sql.SQLException failure) {
        throw new IllegalStateException(
            "Cannot verify the staging database before migration", failure);
      }
      flyway.migrate();
    };
  }

  @org.springframework.context.annotation.Bean
  org.springdoc.core.customizers.OpenApiCustomizer problemResponses() {
    return api -> {
      api.getComponents()
          .addSecuritySchemes(
              "csrfHeader",
              new io.swagger.v3.oas.models.security.SecurityScheme()
                  .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY)
                  .in(io.swagger.v3.oas.models.security.SecurityScheme.In.HEADER)
                  .name("X-XSRF-TOKEN")
                  .description(
                      "Token returned by GET /auth/csrf. Send its matching XSRF-TOKEN cookie."))
          .addSecuritySchemes(
              "refreshCookie",
              new io.swagger.v3.oas.models.security.SecurityScheme()
                  .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY)
                  .in(io.swagger.v3.oas.models.security.SecurityScheme.In.COOKIE)
                  .name("oas_refresh"));
      api.getComponents()
          .getSchemas()
          .putAll(
              io.swagger.v3.core.converter.ModelConverters.getInstance()
                  .read(com.oas.server.common.ApiErrors.Problem.class));
      api.getPaths()
          .forEach(
              (path, item) ->
                  item.readOperationsMap()
                      .forEach(
                          (method, operation) -> {
                            var responses = operation.getResponses();
                            if (operation.getParameters() != null)
                              for (var parameter : operation.getParameters()) {
                                if ("page".equals(parameter.getName()))
                                  parameter.getSchema().setMinimum(java.math.BigDecimal.ZERO);
                                if ("size".equals(parameter.getName())) {
                                  parameter.getSchema().setMinimum(java.math.BigDecimal.ONE);
                                  parameter
                                      .getSchema()
                                      .setMaximum(java.math.BigDecimal.valueOf(100));
                                }
                              }
                            if (path.contains("{")
                                || java.util.Set.of(
                                            "/api/v1/users",
                                            "/api/v1/workflows",
                                            "/api/v1/workflow-occupant-swaps")
                                        .contains(path)
                                    && method == io.swagger.v3.oas.models.PathItem.HttpMethod.POST)
                              responses.putIfAbsent(
                                  "404", problem("Resource not found or not visible"));
                            if (method != io.swagger.v3.oas.models.PathItem.HttpMethod.GET)
                              responses.putIfAbsent(
                                  "409",
                                  problem(
                                      "Resource state changed or operation conflicts with current data"));
                            if (operation.getRequestBody() != null)
                              responses.putIfAbsent(
                                  "415", problem("Unsupported request media type"));
                            if (path.contains("/attachments/")
                                || (path.endsWith("/uploads/{fileId}")
                                    && method == io.swagger.v3.oas.models.PathItem.HttpMethod.GET))
                              responses.putIfAbsent("503", problem("Media storage unavailable"));
                            responses.forEach(
                                (status, response) -> {
                                  var content = response.getContent();
                                  if ((status.startsWith("2") || path.equals("/api/v1/health"))
                                      && content != null
                                      && content.containsKey("*/*"))
                                    content.addMediaType("application/json", content.remove("*/*"));
                                });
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
                            if (java.util.Set.of(
                                    "/api/v1/auth/login",
                                    "/api/v1/auth/refresh",
                                    "/api/v1/auth/logout")
                                .contains(path)) {
                              var requirement =
                                  new io.swagger.v3.oas.models.security.SecurityRequirement()
                                      .addList("csrfHeader");
                              if (path.endsWith("/refresh")) requirement.addList("refreshCookie");
                              operation.addSecurityItem(requirement);
                              responses.putIfAbsent("403", problem("CSRF validation failed"));
                            }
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
    var application = new SpringApplication(ServerApplication.class);
    application.addInitializers(
        context -> {
          if (!context.getEnvironment().getProperty("OAS_ONESHOT", "").isBlank())
            context
                .getEnvironment()
                .getPropertySources()
                .addFirst(
                    new org.springframework.core.env.MapPropertySource(
                        "isolatedOneShot",
                        java.util.Map.of(
                            "server.port",
                            "0",
                            "server.address",
                            "127.0.0.1",
                            "oas.scheduling.enabled",
                            "false")));
        });
    var context = application.run(args);
    String mode = context.getEnvironment().getProperty("OAS_ONESHOT", "");
    if (!mode.isBlank()) {
      try {
        var jdbc = context.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
        if (!mode.equals("restore-validate")) InitializationRequestGuard.requireCore(jdbc);
        if (mode.equals("reset-application-data"))
          context.getBean(com.oas.server.system.FactoryResetService.class).resetForOperator();
        if (mode.equals("populate")) {
          boolean full =
              InitializationRequestGuard.FULL.equals(
                  context.getEnvironment().getProperty("OAS_POPULATION_SCENARIO"));
          var stages =
              jdbc.queryForList(
                  "SELECT fixture_stage FROM development_initializations WHERE id=1",
                  Integer.class);
          if (stages.isEmpty() || (full && stages.getFirst() < 3))
            throw new IllegalStateException("Requested population did not complete");
        }
      } finally {
        SpringApplication.exit(context);
      }
    }
  }
}
