package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@ExtendWith(OutputCaptureExtension.class)
class RequestIdFilterTest {

  private static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  private final RequestIdFilter filter = new RequestIdFilter();
  private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/cards");
  private final MockHttpServletResponse response = new MockHttpServletResponse();

  @Test
  void theResponseCarriesANewRequestId() throws Exception {
    filter.doFilter(request, response, (req, res) -> {});

    assertThat(response.getHeader(RequestIdFilter.HEADER)).matches(UUID);
    assertThat(request.getAttribute(RequestIdFilter.ATTRIBUTE))
        .isEqualTo(response.getHeader(RequestIdFilter.HEADER));
  }

  @Test
  void anIncomingRequestIdIsIgnored() throws Exception {
    request.addHeader(RequestIdFilter.HEADER, "chosen-by-the-client");

    filter.doFilter(request, response, (req, res) -> {});

    assertThat(response.getHeader(RequestIdFilter.HEADER))
        .matches(UUID)
        .isNotEqualTo("chosen-by-the-client");
  }

  @Test
  void theContextIsInTheMdcWhileTheRequestRunsAndClearedAfter() throws Exception {
    request.setRemoteAddr("203.0.113.7");
    Map<String, String> seen = new HashMap<>();

    filter.doFilter(request, response, (req, res) -> seen.putAll(MDC.getCopyOfContextMap()));

    assertThat(seen)
        .containsEntry("http.request.id", response.getHeader(RequestIdFilter.HEADER))
        .containsEntry("client.address", "203.0.113.7");
    assertThat(MDC.get("http.request.id")).isNull();
    assertThat(MDC.get("client.address")).isNull();
  }

  @Test
  void theErrorDispatchKeepsTheRequestsId() throws Exception {
    request.setAttribute(RequestIdFilter.ATTRIBUTE, "the-first-pass-id");
    request.setDispatcherType(DispatcherType.ERROR);
    Map<String, String> seen = new HashMap<>();

    filter.doFilter(request, response, (req, res) -> seen.putAll(MDC.getCopyOfContextMap()));

    assertThat(seen).containsEntry("http.request.id", "the-first-pass-id");
    assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo("the-first-pass-id");
  }

  @Test
  void oneLineNamesTheMethodThePathWithoutItsQueryTheStatusAndTheDuration(CapturedOutput output)
      throws Exception {
    request.setQueryString("number=4000001234567899");

    filter.doFilter(request, response, (req, res) -> ((HttpServletResponse) res).setStatus(404));

    assertThat(output.getOut().lines().filter(line -> line.contains("/api/v1/cards")))
        .singleElement()
        .asString()
        .contains("GET /api/v1/cards 404 ")
        .containsPattern("\\d+ ms")
        .doesNotContain("4000001234567899");
  }

  @Test
  void theErrorDispatchWritesNoSecondLine(CapturedOutput output) throws Exception {
    request.setAttribute(RequestIdFilter.ATTRIBUTE, "the-first-pass-id");
    request.setDispatcherType(DispatcherType.ERROR);

    filter.doFilter(request, response, (req, res) -> {});

    assertThat(output.getOut()).doesNotContain("/api/v1/cards");
  }

  @Test
  void anEncodedLineBreakInThePathStaysOnOneLine(CapturedOutput output) throws Exception {
    MockHttpServletRequest broken = new MockHttpServletRequest("GET", "/api/v1/a%0aforged");

    filter.doFilter(broken, response, (req, res) -> {});

    assertThat(output.getOut().lines().filter(line -> line.contains("forged")))
        .singleElement()
        .asString()
        .contains("/api/v1/a%0aforged");
  }

  @Test
  void aRequestThatFailsIsLoggedAsAServerError(CapturedOutput output) {
    FilterChain failing =
        (req, res) -> {
          throw new IllegalStateException("broken");
        };

    assertThatIllegalStateException().isThrownBy(() -> filter.doFilter(request, response, failing));

    assertThat(output.getOut()).contains("GET /api/v1/cards 500 ");
    assertThat(MDC.get("http.request.id")).isNull();
  }

  @Test
  void aHealthCheckIsNotLoggedAtInfo(CapturedOutput output) throws Exception {
    MockHttpServletRequest health = new MockHttpServletRequest("GET", "/actuator/health");

    filter.doFilter(health, response, (req, res) -> {});

    assertThat(output.getOut().lines().filter(line -> line.contains("/actuator/health")))
        .noneMatch(line -> line.contains("INFO"));
  }
}
