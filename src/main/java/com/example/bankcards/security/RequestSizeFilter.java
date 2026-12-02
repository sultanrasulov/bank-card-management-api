package com.example.bankcards.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ContentTooLargeException;

/**
 * Bounds every request body at 16 KB, many times the largest request the API defines. A declared
 * length above the limit is answered 413 before anything reads the body; a body of unknown length,
 * such as a chunked one, is read through a stream that fails at the byte crossing the limit, so no
 * body is ever read whole.
 */
public final class RequestSizeFilter extends OncePerRequestFilter {

  static final int LIMIT = 16 * 1024;

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (request.getContentLengthLong() > LIMIT) {
      // The container's error page answers it, as it answers every status sent this way.
      response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
      return;
    }
    try {
      chain.doFilter(new BoundedRequest(request), response);
    } catch (ContentTooLargeException tooLarge) {
      // Inside Spring MVC the advice answers it; a filter that reads the body, such as Spring's
      // FormContentFilter for a form sent by PUT, lets it reach this point instead.
      if (response.isCommitted()) {
        throw tooLarge;
      }
      response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
    }
  }

  private static final class BoundedRequest extends HttpServletRequestWrapper {

    private @Nullable BoundedInputStream body;

    BoundedRequest(HttpServletRequest request) {
      super(request);
    }

    @Override
    public ServletInputStream getInputStream() throws IOException {
      BoundedInputStream bounded = body;
      if (bounded == null) {
        bounded = new BoundedInputStream(super.getInputStream());
        body = bounded;
      }
      return bounded;
    }

    // The container's own reader would bypass the bounded stream.
    @Override
    public BufferedReader getReader() throws IOException {
      String encoding = getCharacterEncoding();
      Charset charset = encoding == null ? StandardCharsets.ISO_8859_1 : Charset.forName(encoding);
      return new BufferedReader(new InputStreamReader(getInputStream(), charset));
    }
  }

  private static final class BoundedInputStream extends ServletInputStream {

    private final ServletInputStream in;
    private long remaining = LIMIT;

    BoundedInputStream(ServletInputStream in) {
      this.in = in;
    }

    @Override
    public int read() throws IOException {
      refusePastTheLimit();
      int read = in.read();
      if (read != -1) {
        count(1);
      }
      return read;
    }

    // Asks for at most one byte past the limit, so a body is never read further than that byte.
    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
      refusePastTheLimit();
      int read = in.read(buffer, offset, (int) Math.min(length, remaining + 1));
      if (read > 0) {
        count(read);
      }
      return read;
    }

    @Override
    public boolean isFinished() {
      return in.isFinished();
    }

    @Override
    public boolean isReady() {
      return in.isReady();
    }

    @Override
    public void setReadListener(ReadListener listener) {
      in.setReadListener(listener);
    }

    @Override
    public void close() throws IOException {
      in.close();
    }

    private void count(int read) {
      remaining -= read;
      refusePastTheLimit();
    }

    private void refusePastTheLimit() {
      if (remaining < 0) {
        throw new ContentTooLargeException(null);
      }
    }
  }
}
