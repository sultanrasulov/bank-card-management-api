package com.example.bankcards.config;

import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.exception.ErrorCatalog;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The parts of the OpenAPI specification that no controller states. */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

  private static final String BEARER = "bearerAuth";
  private static final String PROBLEM = "Problem";
  private static final String EXTENSIBLE_ENUM = "x-extensible-enum";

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
        // In the order of who may call them: anyone, a cardholder, a bank employee.
        .tags(
            List.of(
                new Tag().name("auth").description("Logging in"),
                new Tag()
                    .name("me")
                    .description("The caller's own cards, transfers, block requests and password"),
                new Tag()
                    .name("admin")
                    .description("Users, cards and block requests, managed by a bank employee")))
        .components(components())
        .addSecurityItem(new SecurityRequirement().addList(BEARER));
  }

  private static Components components() {
    Components components =
        new Components()
            .addSecuritySchemes(
                BEARER,
                new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT"));
    ErrorResponses.describe(components);
    return components;
  }

  @Bean
  OperationCustomizer errorResponses() {
    return new ErrorResponses();
  }

  // springdoc writes a Java enum as a closed enum; a third status is foreseen, and a generated
  // client must accept it when it comes.
  @Bean
  OpenApiCustomizer userStatusIsExtensible() {
    return openApi -> {
      if (openApi.getComponents().getSchemas() != null) {
        for (Schema<?> schema : openApi.getComponents().getSchemas().values()) {
          openUserStatus(schema);
        }
      }
      if (openApi.getPaths() != null) {
        for (PathItem path : openApi.getPaths().values()) {
          for (Operation operation : path.readOperations()) {
            if (operation.getParameters() != null) {
              for (Parameter parameter : operation.getParameters()) {
                if (parameter.getSchema() != null) {
                  openUserStatus(parameter.getSchema());
                }
              }
            }
          }
        }
      }
    };
  }

  // A parameter is given or absent; springdoc reads @Nullable as a null value, which a query
  // string cannot carry, so a generated client would offer to send one.
  @Bean
  OpenApiCustomizer parametersAreNeverNull() {
    return openApi -> {
      if (openApi.getPaths() == null) {
        return;
      }
      for (PathItem path : openApi.getPaths().values()) {
        for (Operation operation : path.readOperations()) {
          if (operation.getParameters() != null) {
            for (Parameter parameter : operation.getParameters()) {
              Schema<?> schema = parameter.getSchema();
              if (schema != null && schema.getTypes() != null) {
                Set<String> types = new LinkedHashSet<>(schema.getTypes());
                types.remove("null");
                schema.setTypes(types);
              }
            }
          }
        }
      }
    };
  }

  // The service writes every property of a response, null included, so a generated client reads
  // each one as present.
  @Bean
  OpenApiCustomizer responsePropertiesAreRequired() {
    return openApi -> {
      if (openApi.getComponents().getSchemas() == null) {
        return;
      }
      for (String name : openApi.getComponents().getSchemas().keySet()) {
        Schema<?> schema = openApi.getComponents().getSchemas().get(name);
        if (name.endsWith("Response") && schema != null && schema.getProperties() != null) {
          schema.setRequired(new ArrayList<>(schema.getProperties().keySet()));
        }
      }
    };
  }

  // A status is found by its names, at any depth: a property, an item of a list, a parameter.
  private static void openUserStatus(Schema<?> schema) {
    List<String> names = Arrays.stream(UserStatus.values()).map(UserStatus::name).toList();
    List<?> values = schema.getEnum();
    if (values != null && values.stream().map(String::valueOf).toList().equals(names)) {
      schema.setEnum(null);
      schema.addExtension(EXTENSIBLE_ENUM, names);
    }
    if (schema.getProperties() != null) {
      for (Schema<?> property : schema.getProperties().values()) {
        openUserStatus(property);
      }
    }
    if (schema.getItems() != null) {
      openUserStatus(schema.getItems());
    }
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
    StringSchema code = text("The code of the broken rule");
    code.addExtension(EXTENSIBLE_ENUM, ErrorCatalog.fieldCodes());
    error.addProperty("code", code);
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
    code.addExtension(EXTENSIBLE_ENUM, ErrorCatalog.problemCodes());
    return code;
  }

  private static StringSchema text(String description) {
    StringSchema text = new StringSchema();
    text.setDescription(description);
    return text;
  }
}
