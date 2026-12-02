package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.Writer;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ContentTooLargeException;

class RequestSizeFilterTest {

  private static final int LIMIT = 16 * 1024;

  private final RequestSizeFilter filter = new RequestSizeFilter();
  private final MockHttpServletResponse response = new MockHttpServletResponse();
  private final MockFilterChain chain = new MockFilterChain();

  @Test
  void aDeclaredLengthAboveTheLimitIsRefusedBeforeTheBodyIsRead() throws Exception {
    filter.doFilter(declared(LIMIT + 1), response, chain);

    assertThat(response.getStatus()).isEqualTo(413);
    assertThat(chain.getRequest()).isNull();
  }

  @Test
  void aDeclaredLengthOfExactlyTheLimitPasses() throws Exception {
    filter.doFilter(declared(LIMIT), response, chain);

    assertThat(passed().getInputStream().readAllBytes()).hasSize(LIMIT);
  }

  @Test
  void aChunkedBodyFailsAtTheByteThatCrossesTheLimit() throws Exception {
    filter.doFilter(chunked(LIMIT + 1), response, chain);

    InputStream body = passed().getInputStream();
    assertThat(body.readNBytes(LIMIT)).hasSize(LIMIT);
    assertThatThrownBy(body::read).isInstanceOf(ContentTooLargeException.class);
  }

  @Test
  void aChunkedBodyReadInBulkIsCutAtTheLimit() throws Exception {
    filter.doFilter(chunked(LIMIT + 1), response, chain);

    InputStream body = passed().getInputStream();
    assertThatThrownBy(body::readAllBytes).isInstanceOf(ContentTooLargeException.class);
  }

  @Test
  void aChunkedBodyOfExactlyTheLimitIsReadWhole() throws Exception {
    filter.doFilter(chunked(LIMIT), response, chain);

    InputStream body = passed().getInputStream();
    assertThat(body.readAllBytes()).hasSize(LIMIT);
    assertThat(body.read()).isEqualTo(-1);
  }

  @Test
  void aChunkedBodyReadAsCharactersIsCutAtTheLimit() throws Exception {
    filter.doFilter(chunked(LIMIT + 1), response, chain);

    BufferedReader body = passed().getReader();
    assertThatThrownBy(() -> body.transferTo(Writer.nullWriter()))
        .isInstanceOf(ContentTooLargeException.class);
  }

  private ServletRequest passed() {
    return Objects.requireNonNull(chain.getRequest(), "the request did not pass");
  }

  private static MockHttpServletRequest declared(int length) {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/anything");
    request.setContent(new byte[length]);
    return request;
  }

  // A chunked body declares no length; the mock would derive one from its content.
  private static HttpServletRequest chunked(int length) {
    return new HttpServletRequestWrapper(declared(length)) {
      @Override
      public int getContentLength() {
        return -1;
      }

      @Override
      public long getContentLengthLong() {
        return -1;
      }
    };
  }
}
