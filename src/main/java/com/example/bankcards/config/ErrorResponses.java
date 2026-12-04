package com.example.bankcards.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Parameter;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;

/**
 * The error responses of every operation, by one rule over its path, its method and its body, so no
 * controller repeats them and an endpoint added later is described the day it appears.
 */
final class ErrorResponses implements OperationCustomizer {

  private static final String API = "/api/v1/";
  private static final String LOGIN = API + "auth/login";
  private static final String OWN_PASSWORD = API + "me/password";
  private static final Set<String> GUARDED_AREAS = Set.of("me", "admin");
  private static final Set<RequestMethod> WRITES =
      Set.of(RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE);
  private static final String REQUEST_ID = "X-Request-Id";
  private static final String RETRY_AFTER = "Retry-After";
  private static final String CHALLENGE = "WWW-Authenticate";
  private static final String PROBLEM_JSON = "application/problem+json";

  /** A shared error response, named after its status. */
  private enum Problem {
    BAD_REQUEST(400, "BadRequest", "The request could not be read, or a value breaks its rule"),
    UNAUTHORIZED(401, "Unauthorized", "No valid access token, or a login with wrong credentials"),
    FORBIDDEN(403, "Forbidden", "The caller's role has no access to the path"),
    NOT_FOUND(404, "NotFound", "A resource the request names does not exist for the caller"),
    CONFLICT(409, "Conflict", "The request conflicts with the state of a resource"),
    CONTENT_TOO_LARGE(413, "ContentTooLarge", "The request body is larger than 16 KB"),
    TOO_MANY_REQUESTS(
        429, "TooManyRequests", "Too many attempts; Retry-After gives the seconds to wait"),
    INTERNAL(500, "InternalServerError", "A defect; the requestId leads to its log lines");

    private final String status;
    private final String name;
    private final String description;

    Problem(int status, String name, String description) {
      this.status = String.valueOf(status);
      this.name = name;
      this.description = description;
    }
  }

  /** Adds the shared error responses and their headers to the components. */
  static void describe(Components components) {
    StringSchema requestId = new StringSchema();
    requestId.setFormat("uuid");
    components.addHeaders(
        REQUEST_ID,
        new Header()
            .description("Identifies the request in the service's log; set on every response")
            .schema(requestId));
    IntegerSchema seconds = new IntegerSchema();
    seconds.setMinimum(BigDecimal.ONE);
    components.addHeaders(
        RETRY_AFTER,
        new Header().description("The seconds to wait before the next attempt").schema(seconds));
    StringSchema challenge = new StringSchema();
    challenge.setExample("Bearer");
    components.addHeaders(
        CHALLENGE,
        new Header()
            .description("The challenge of every 401; a refused token adds error=\"invalid_token\"")
            .schema(challenge));
    for (Problem problem : Problem.values()) {
      Schema<?> schema = new Schema<>();
      schema.set$ref("#/components/schemas/Problem");
      ApiResponse response =
          new ApiResponse()
              .description(problem.description)
              .content(new Content().addMediaType(PROBLEM_JSON, new MediaType().schema(schema)))
              .addHeaderObject(REQUEST_ID, header(REQUEST_ID));
      if (problem == Problem.UNAUTHORIZED) {
        response.addHeaderObject(CHALLENGE, header(CHALLENGE));
      }
      if (problem == Problem.TOO_MANY_REQUESTS) {
        response.addHeaderObject(RETRY_AFTER, header(RETRY_AFTER));
      }
      components.addResponses(problem.name, response);
    }
  }

  @Override
  public Operation customize(Operation operation, HandlerMethod handler) {
    String path = path(handler);
    if (!path.startsWith(API)) {
      throw new IllegalStateException("An operation outside the API: " + path);
    }
    String area = path.substring(API.length()).split("/", 2)[0];
    RequestMethod method = method(handler);
    boolean body = body(handler) != null;

    operation.setTags(List.of(area));
    ApiResponses responses = operation.getResponses();
    responses.values().forEach(success -> success.addHeaderObject(REQUEST_ID, header(REQUEST_ID)));
    add(responses, Problem.BAD_REQUEST);
    add(responses, Problem.UNAUTHORIZED);
    if (GUARDED_AREAS.contains(area) && !path.equals(OWN_PASSWORD)) {
      add(responses, Problem.FORBIDDEN);
    }
    if (namesAnId(handler)) {
      add(responses, Problem.NOT_FOUND);
    }
    // Login writes only to the throttle's memory, which no other request changes first.
    if (WRITES.contains(method) && !path.equals(LOGIN)) {
      add(responses, Problem.CONFLICT);
    }
    if (body) {
      add(responses, Problem.CONTENT_TOO_LARGE);
    }
    if (path.equals(LOGIN) || path.equals(OWN_PASSWORD)) {
      add(responses, Problem.TOO_MANY_REQUESTS);
    }
    add(responses, Problem.INTERNAL);
    return operation;
  }

  private static void add(ApiResponses responses, Problem problem) {
    responses.addApiResponse(
        problem.status, new ApiResponse().$ref("#/components/responses/" + problem.name));
  }

  private static Header header(String name) {
    return new Header().$ref("#/components/headers/" + name);
  }

  // An id in the path, or a property of the body named as one, such as a transfer's cards.
  private static boolean namesAnId(HandlerMethod handler) {
    boolean inPath =
        Arrays.stream(handler.getMethod().getParameters())
            .anyMatch(parameter -> parameter.isAnnotationPresent(PathVariable.class));
    Class<?> body = body(handler);
    boolean inBody =
        body != null
            && body.isRecord()
            && Arrays.stream(body.getRecordComponents())
                .map(RecordComponent::getName)
                .anyMatch(name -> name.endsWith("Id"));
    return inPath || inBody;
  }

  private static @Nullable Class<?> body(HandlerMethod handler) {
    return Arrays.stream(handler.getMethod().getParameters())
        .filter(parameter -> parameter.isAnnotationPresent(RequestBody.class))
        .map(Parameter::getType)
        .findFirst()
        .orElse(null);
  }

  private static String path(HandlerMethod handler) {
    return first(mapping(handler.getBeanType())) + first(mapping(handler.getMethod()));
  }

  private static RequestMethod method(HandlerMethod handler) {
    RequestMapping mapping = mapping(handler.getMethod());
    if (mapping == null || mapping.method().length != 1) {
      throw new IllegalStateException("An operation without one method: " + handler);
    }
    return mapping.method()[0];
  }

  private static @Nullable RequestMapping mapping(AnnotatedElement element) {
    return AnnotatedElementUtils.findMergedAnnotation(element, RequestMapping.class);
  }

  private static String first(@Nullable RequestMapping mapping) {
    return mapping == null || mapping.path().length == 0 ? "" : mapping.path()[0];
  }
}
