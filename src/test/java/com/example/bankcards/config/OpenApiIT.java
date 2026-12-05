package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.example.bankcards.IntegrationTest;
import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.exception.ErrorCatalog;
import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The served specification and the committed docs/openapi.yaml are one document. */
@IntegrationTest
@Tag("R19")
class OpenApiIT {

  private static final Path COMMITTED = Path.of("docs/openapi.yaml");
  private static final Path GENERATED = Path.of("target/openapi.yaml");
  // Set by make openapi, which replaces the committed file instead of comparing with it.
  private static final boolean WRITE = Boolean.getBoolean("openapi.write");

  private final HttpClient client =
      HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
  private final JsonMapper json = JsonMapper.builder().build();

  @LocalServerPort private int port;

  @Test
  void theCommittedSpecificationIsTheServedOne() throws Exception {
    HttpResponse<String> response = get("/v3/api-docs.yaml");
    // Neither compared nor written when it is not the specification.
    assertThat(response.statusCode()).isEqualTo(200);
    String served = lf(response.body());

    if (WRITE) {
      Files.writeString(COMMITTED, served, StandardCharsets.UTF_8);
      return;
    }
    String committed =
        Files.exists(COMMITTED) ? lf(Files.readString(COMMITTED, StandardCharsets.UTF_8)) : "";
    if (!served.equals(committed)) {
      Files.createDirectories(GENERATED.getParent());
      Files.writeString(GENERATED, served, StandardCharsets.UTF_8);
      fail(
          "docs/openapi.yaml differs from the served specification, written to %s;"
              + " run make openapi to update it",
          GENERATED);
    }
  }

  @Test
  void theSpecificationIsOpenApi31ServedFromItsOwnOrigin() throws Exception {
    JsonNode spec = specification();

    assertThat(spec.get("openapi").asString()).startsWith("3.1.");
    assertThat(spec.get("servers")).hasSize(1);
    assertThat(spec.get("servers").get(0).get("url").asString()).isEqualTo("/");
  }

  // The error page renders failures of other requests; it is no operation of the API.
  @Test
  void theErrorPageIsNotAnOperation() throws Exception {
    assertThat(specification().path("paths").has("/error")).isFalse();
  }

  @Test
  void everyOperationNeedsABearerTokenByDefault() throws Exception {
    JsonNode spec = specification();

    JsonNode scheme = spec.at("/components/securitySchemes/bearerAuth");
    assertThat(scheme.get("type").asString()).isEqualTo("http");
    assertThat(scheme.get("scheme").asString()).isEqualTo("bearer");
    assertThat(scheme.get("bearerFormat").asString()).isEqualTo("JWT");
    assertThat(spec.get("security")).hasSize(1);
    assertThat(spec.get("security").get(0).has("bearerAuth")).isTrue();
  }

  @Test
  void theProblemSchemaDescribesTheErrorDocument() throws Exception {
    JsonNode problem = specification().at("/components/schemas/Problem");

    assertThat(problem.get("properties").propertyNames())
        .containsExactlyInAnyOrder(
            "type", "title", "status", "detail", "instance", "code", "requestId", "errors");
    assertThat(problem.get("required").valueStream().map(JsonNode::asString))
        .containsExactlyInAnyOrder("type", "title", "status", "detail", "code");
    assertThat(problem.at("/properties/errors/items/properties").propertyNames())
        .containsExactlyInAnyOrder("field", "code", "detail");
  }

  // A closed enum would make a generated client fail on a code added later.
  @Test
  void aProblemListsItsOwnCodesAndItsErrorsTheFieldCodesAsExtensibleEnums() throws Exception {
    JsonNode problem = specification().at("/components/schemas/Problem/properties");
    JsonNode code = problem.get("code");
    JsonNode fieldCode = problem.at("/errors/items/properties/code");

    assertThat(code.has("enum")).isFalse();
    assertThat(code.get("x-extensible-enum").valueStream().map(JsonNode::asString))
        .containsExactlyElementsOf(ErrorCatalog.problemCodes());
    assertThat(fieldCode.has("enum")).isFalse();
    assertThat(fieldCode.get("x-extensible-enum").valueStream().map(JsonNode::asString))
        .containsExactlyElementsOf(ErrorCatalog.fieldCodes());
  }

  @Test
  void loginIsPublicAndListsTheErrorsItAnswers() throws Exception {
    JsonNode spec = specification();
    JsonNode login = spec.at("/paths/~1api~1v1~1auth~1login/post");

    assertThat(login.get("security").isArray()).isTrue();
    assertThat(login.get("security")).isEmpty();
    assertThat(login.get("responses").propertyNames())
        .containsExactly("200", "400", "401", "413", "429", "500");
    JsonNode success = login.at("/responses/200");
    assertThat(success.get("content").propertyNames()).containsExactly("application/json");
    assertThat(success.at("/headers/X-Request-Id/$ref").asString())
        .isEqualTo("#/components/headers/X-Request-Id");
    assertThat(login.at("/responses/429/$ref").asString())
        .isEqualTo("#/components/responses/TooManyRequests");
    assertThat(spec.at("/components/responses/TooManyRequests/headers").propertyNames())
        .containsExactlyInAnyOrder("Retry-After", "X-Request-Id");
    assertThat(spec.at("/components/schemas/LoginRequest/properties/password/example").asString())
        .isNotBlank();
    assertThat(spec.at("/components/schemas/TokenResponse/properties/expiresIn/example").asLong())
        .isEqualTo(1800);
  }

  @Test
  void everyPropertyOfAResponseIsRequired() throws Exception {
    JsonNode schemas = specification().at("/components/schemas");

    List<String> responses =
        schemas.propertyNames().stream().filter(name -> name.endsWith("Response")).toList();
    assertThat(responses).isNotEmpty();
    for (String name : responses) {
      JsonNode schema = schemas.get(name);
      assertThat(schema.path("required").valueStream().map(JsonNode::asString))
          .as(name)
          .containsExactlyInAnyOrderElementsOf(schema.get("properties").propertyNames());
    }
  }

  // A component the service may write as null lists "null" among its types; any other does not.
  @Test
  void aResponsePropertyListsNullExactlyWhenItMayBeNull() throws Exception {
    JsonNode schemas = specification().at("/components/schemas");
    List<String> names =
        schemas.propertyNames().stream().filter(name -> name.endsWith("Response")).toList();

    assertThat(names).isNotEmpty();
    for (String name : names) {
      // springdoc names a generic schema by its record and then its type argument:
      // PageResponseUserResponse is a PageResponse of UserResponse.
      String record = name.substring(0, name.indexOf("Response") + "Response".length());
      Class<?> response = Class.forName("com.example.bankcards.dto." + record);
      for (RecordComponent component : response.getRecordComponents()) {
        JsonNode type = schemas.at("/" + name + "/properties/" + component.getName() + "/type");
        boolean listsNull =
            type.isArray() && type.valueStream().anyMatch(each -> each.asString().equals("null"));
        assertThat(listsNull)
            .as("%s.%s", name, component.getName())
            .isEqualTo(component.getAnnotatedType().isAnnotationPresent(Nullable.class));
      }
    }
  }

  @Test
  void noParameterListsNull() throws Exception {
    List<String> nullable =
        specification()
            .at("/paths")
            .valueStream()
            .flatMap(JsonNode::valueStream)
            .flatMap(operation -> operation.path("parameters").valueStream())
            .filter(parameter ->
                parameter
                    .at("/schema/type")
                    .valueStream()
                    .anyMatch(type -> type.asString().equals("null")))
            .map(parameter -> parameter.get("name").asString())
            .toList();

    assertThat(nullable).isEmpty();
  }

  @Test
  void a401DocumentsItsChallenge() throws Exception {
    JsonNode spec = specification();

    assertThat(
            spec.at("/components/responses/Unauthorized/headers/WWW-Authenticate/$ref").asString())
        .isEqualTo("#/components/headers/WWW-Authenticate");
    assertThat(spec.at("/components/headers/WWW-Authenticate/schema/type").asString())
        .isEqualTo("string");
  }

  // Wherever springdoc writes a user's status, the rule must have opened it; a place the rule
  // does not walk fails here.
  @Test
  void noClosedEnumListsTheStatusesOfAUser() throws Exception {
    List<String> statuses = Arrays.stream(UserStatus.values()).map(UserStatus::name).toList();
    List<JsonNode> closed = new ArrayList<>();
    collectEnums(specification(), closed);

    assertThat(closed)
        .noneSatisfy(values ->
            assertThat(values.valueStream().map(JsonNode::asString).toList()).isEqualTo(statuses));
  }

  @Test
  void theAreasAreListedInTheOrderOfTheirRoles() throws Exception {
    JsonNode tags = specification().get("tags");

    assertThat(tags.valueStream().map(tag -> tag.get("name").asString()))
        .containsExactly("auth", "me", "admin");
    assertThat(tags.valueStream().map(tag -> tag.path("description").asString()))
        .allSatisfy(description -> assertThat(description).isNotBlank());
  }

  private static void collectEnums(JsonNode node, List<JsonNode> enums) {
    if (node.isObject()) {
      for (String name : node.propertyNames()) {
        JsonNode child = node.get(name);
        if (name.equals("enum") && child.isArray()) {
          enums.add(child);
        }
        collectEnums(child, enums);
      }
    } else if (node.isArray()) {
      node.valueStream().forEach(child -> collectEnums(child, enums));
    }
  }

  // A reader goes from an endpoint to its requirement; an operation added later without them
  // fails here.
  @Test
  void everyOperationHasTheTagOfItsAreaASummaryAndItsRequirements() throws Exception {
    JsonNode paths = specification().get("paths");

    assertThat(paths.propertyNames()).isNotEmpty();
    for (String path : paths.propertyNames()) {
      String area = path.substring("/api/v1/".length()).split("/", 2)[0];
      for (String method : paths.get(path).propertyNames()) {
        JsonNode operation = paths.get(path).get(method);
        assertThat(operation.get("tags").valueStream().map(JsonNode::asString))
            .as("%s %s", method, path)
            .containsExactly(area);
        assertThat(operation.path("summary").asString()).as("%s %s", method, path).isNotBlank();
        assertThat(operation.path("description").asString())
            .as("%s %s", method, path)
            .containsPattern("Requirements: R\\d+(, R\\d+)*\\.$");
      }
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/swagger-ui.html",
        "/swagger-ui/index.html",
        "/v3/api-docs",
        "/v3/api-docs/swagger-config",
        "/v3/api-docs.yaml"
      })
  void everyDocumentationPathAnswersWithoutAToken(String path) throws Exception {
    assertThat(get(path).statusCode()).isEqualTo(200);
  }

  @Test
  void swaggerUiOpensWithoutAToken() throws Exception {
    HttpResponse<String> response = get("/swagger-ui.html");

    assertThat(response.uri().getPath()).isEqualTo("/swagger-ui/index.html");
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValueSatisfying(type -> assertThat(type).startsWith("text/html"));
    assertThat(response.body()).contains("Swagger UI");
  }

  private JsonNode specification() throws IOException, InterruptedException {
    HttpResponse<String> response = get("/v3/api-docs");
    assertThat(response.statusCode()).isEqualTo(200);
    return json.readTree(response.body());
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static String lf(String text) {
    return text.replace("\r\n", "\n");
  }
}
