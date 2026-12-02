package com.example.bankcards.config;

import com.example.bankcards.exception.ErrorCode;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.Arrays;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The parts of the OpenAPI specification that no controller states. */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

  private static final String BEARER = "bearerAuth";
  private static final String PROBLEM = "Problem";

  // One server, the service's own origin, instead of the host and port of the request, so every
  // run on every machine writes the same specification.
  @Bean
  OpenAPI openApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("Bank Card Management API")
                .version("v1")
                .description(
                    "Bank cards, transfers between a cardholder's own cards, and requests to"
                        + " block a card. Errors are RFC 9457 problem+json documents."))
        .servers(List.of(new Server().url("/")))
        .components(
            new Components()
                .addSecuritySchemes(
                    BEARER,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
        .addSecurityItem(new SecurityRequirement().addList(BEARER));
  }

  @Bean
  OpenApiCustomizer problemSchema() {
    return openApi -> openApi.getComponents().addSchemas(PROBLEM, problem());
  }

  // The models' fluent setters return raw types, which the build refuses; plain setters keep the
  // types.
  private static Schema<?> problem() {
    ObjectSchema problem = new ObjectSchema();
    problem.setDescription("An error, as RFC 9457 defines it");
    problem.addProperty(
        "type", text("Always about:blank: the status and the code identify the error"));
    problem.addProperty("title", text("The reason phrase of the status"));
    IntegerSchema status = new IntegerSchema();
    status.setDescription("The HTTP status");
    problem.addProperty("status", status);
    problem.addProperty("detail", text("For people; it may change"));
    problem.addProperty("instance", text("The request path"));
    problem.addProperty("code", code());
    StringSchema requestId = text("The response's X-Request-Id");
    requestId.setFormat("uuid");
    problem.addProperty("requestId", requestId);
    problem.addProperty("errors", errors());
    problem.setRequired(List.of("type", "title", "status", "detail", "code"));
    return problem;
  }

  private static Schema<?> errors() {
    ObjectSchema error = new ObjectSchema();
    error.addProperty("field", text("The field, parameter or header"));
    error.addProperty("code", text("The code of the broken rule"));
    error.addProperty("detail", text("For people; it may change"));
    ArraySchema errors = new ArraySchema();
    errors.setDescription("Only with request.invalid: one entry per broken field");
    errors.setItems(error);
    return errors;
  }

  // The list grows with the API: as an extensible enum, a generated client accepts a code it does
  // not know yet, where a closed enum would fail on it.
  private static Schema<?> code() {
    StringSchema code = text("The stable, machine-readable code of the error");
    code.addExtension(
        "x-extensible-enum",
        Arrays.stream(ErrorCode.values()).map(ErrorCode::code).sorted().toList());
    return code;
  }

  private static StringSchema text(String description) {
    StringSchema text = new StringSchema();
    text.setDescription(description);
    return text;
  }
}
