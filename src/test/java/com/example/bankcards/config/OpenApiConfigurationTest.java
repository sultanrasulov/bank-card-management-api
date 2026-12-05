package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The rules the specification follows beyond what springdoc writes by itself. */
@Tag("R19")
class OpenApiConfigurationTest {

  // springdoc reads @Nullable on a parameter as a null value, which a query string cannot carry.
  @Test
  void aParameterIsAbsentOrGivenButNeverNull() {
    StringSchema role = new StringSchema();
    role.setTypes(new LinkedHashSet<>(List.of("string", "null")));
    ArraySchema sort = new ArraySchema();
    sort.setTypes(new LinkedHashSet<>(List.of("array", "null")));
    OpenAPI openApi =
        new OpenAPI()
            .paths(
                new Paths()
                    .addPathItem(
                        "/api/v1/admin/users",
                        new PathItem()
                            .get(
                                new Operation()
                                    .addParametersItem(
                                        new QueryParameter().name("role").schema(role))
                                    .addParametersItem(
                                        new QueryParameter().name("sort").schema(sort)))));

    new OpenApiConfiguration().parametersAreNeverNull().customise(openApi);

    assertThat(role.getTypes()).containsExactly("string");
    assertThat(sort.getTypes()).containsExactly("array");
  }

  @Test
  void theStatusOfAUserIsAnExtensibleEnumAsAPropertyAndAsAParameter() {
    StringSchema status = closed("ACTIVE", "SUSPENDED");
    StringSchema role = closed("ADMIN", "USER");
    ObjectSchema user = new ObjectSchema();
    user.addProperty("status", status);
    user.addProperty("role", role);
    StringSchema filter = closed("ACTIVE", "SUSPENDED");
    OpenAPI openApi =
        new OpenAPI()
            .components(new Components().addSchemas("UserResponse", user))
            .paths(
                new Paths()
                    .addPathItem(
                        "/api/v1/admin/users",
                        new PathItem()
                            .get(
                                new Operation()
                                    .addParametersItem(
                                        new QueryParameter().name("status").schema(filter)))));

    new OpenApiConfiguration().userStatusIsExtensible().customise(openApi);

    for (StringSchema open : List.of(status, filter)) {
      assertThat(open.getEnum()).isNull();
      assertThat(open.getExtensions())
          .containsEntry("x-extensible-enum", List.of("ACTIVE", "SUSPENDED"));
    }
    assertThat(role.getEnum()).containsExactly("ADMIN", "USER");
    assertThat(role.getExtensions()).isNull();
  }

  @Test
  void theStatusIsFoundInsideAnArrayAndANestedObject() {
    StringSchema listed = closed("ACTIVE", "SUSPENDED");
    ArraySchema statuses = new ArraySchema();
    statuses.setItems(listed);
    StringSchema nested = closed("ACTIVE", "SUSPENDED");
    ObjectSchema inner = new ObjectSchema();
    inner.addProperty("status", nested);
    ObjectSchema outer = new ObjectSchema();
    outer.addProperty("statuses", statuses);
    outer.addProperty("owner", inner);
    OpenAPI openApi = new OpenAPI().components(new Components().addSchemas("Report", outer));

    new OpenApiConfiguration().userStatusIsExtensible().customise(openApi);

    assertThat(listed.getEnum()).isNull();
    assertThat(nested.getEnum()).isNull();
  }

  // The service writes every property of a response, null included, so each one is present.
  @Test
  void everyPropertyOfAResponseIsRequired() {
    ObjectSchema response = new ObjectSchema();
    response.addProperty("accessToken", new StringSchema());
    response.addProperty("expiresIn", new StringSchema());
    ObjectSchema request = new ObjectSchema();
    request.addProperty("note", new StringSchema());
    OpenAPI openApi =
        new OpenAPI()
            .components(
                new Components()
                    .addSchemas("TokenResponse", response)
                    .addSchemas("NoteRequest", request));

    new OpenApiConfiguration().responsePropertiesAreRequired().customise(openApi);

    assertThat(response.getRequired()).containsExactly("accessToken", "expiresIn");
    assertThat(request.getRequired()).isNull();
  }

  private static StringSchema closed(String... names) {
    StringSchema schema = new StringSchema();
    schema.setEnum(List.of(names));
    return schema;
  }
}
