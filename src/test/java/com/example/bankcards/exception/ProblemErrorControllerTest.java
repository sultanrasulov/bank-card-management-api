package com.example.bankcards.exception;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.MDC;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class ProblemErrorControllerTest {

  private final ProblemErrorController controller = new ProblemErrorController();

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  @ParameterizedTest
  @CsvSource({
    "400, request.malformed",
    "401, auth.unauthenticated",
    "403, auth.forbidden",
    "404, request.not_found",
    "405, request.method_not_allowed",
    "406, request.not_acceptable",
    "413, request.too_large",
    "415, request.unsupported_media_type",
    "429, auth.too_many_attempts",
    "500, internal",
    "503, internal",
    "418, internal"
  })
  void theCodeFollowsTheStatusAndTheStatusIsKept(int status, String code) {
    ResponseEntity<Object> response = controller.error(errorRequest(status));

    assertThat(response.getStatusCode().value()).isEqualTo(status);
    assertThat(response.getBody())
        .isInstanceOfSatisfying(
            ProblemDetail.class,
            problem -> {
              assertThat(problem.getStatus()).isEqualTo(status);
              assertThat(problem.getProperties()).containsEntry("code", code);
            });
  }

  @ParameterizedTest
  @CsvSource({"400", "500"})
  void theDocumentNamesThePathAndTheRequestId(int status) {
    MDC.put("http.request.id", "the-request-id");

    assertThat(controller.error(errorRequest(status)).getBody())
        .isInstanceOfSatisfying(
            ProblemDetail.class,
            problem -> {
              assertThat(problem.getType()).hasToString("about:blank");
              assertThat(problem.getInstance()).hasToString("/api/v1/cards");
              assertThat(problem.getProperties()).containsEntry("requestId", "the-request-id");
            });
  }

  private static MockHttpServletRequest errorRequest(int status) {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
    request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, status);
    request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/api/v1/cards");
    return request;
  }
}
